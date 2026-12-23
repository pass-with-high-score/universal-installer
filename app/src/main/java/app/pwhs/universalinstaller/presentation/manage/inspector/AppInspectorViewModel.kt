package app.pwhs.universalinstaller.presentation.manage.inspector

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.domain.model.VtStatus
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.VirusTotalNotifier
import app.pwhs.universalinstaller.domain.provider.PrivilegedExecutor
import app.pwhs.universalinstaller.domain.provider.PrivilegedProvider
import app.pwhs.universalinstaller.presentation.install.controller.ShizukuShellExecutor
import app.pwhs.universalinstaller.presentation.install.util.InstallVirusTotalHelper
import app.pwhs.universalinstaller.presentation.manage.ExtractMode
import app.pwhs.universalinstaller.presentation.manage.ExtractState
import app.pwhs.universalinstaller.presentation.manage.util.ManageExtractHelper
import app.pwhs.universalinstaller.presentation.manage.util.ManageScanHelper
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppInspectorViewModel(
    private val application: Application,
    private val privilegedProvider: PrivilegedProvider,
    private val scannerOrchestrator: SecurityScannerOrchestrator,
    private val virusTotalNotifier: VirusTotalNotifier,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppInspectorUiState())
    val uiState: StateFlow<AppInspectorUiState> = _uiState.asStateFlow()

    private var currentPackageName: String = ""
    private var loadJob: Job? = null
    private var manifestJob: Job? = null
    private var vtScanJob: Job? = null
    private var tempCacheDir: File? = null

    fun load(packageName: String) {
        currentPackageName = packageName
        loadJob?.cancel()
        manifestJob?.cancel()
        vtScanJob?.cancel()
        clearTempCache()
        loadJob = viewModelScope.launch {
            _uiState.update {
                AppInspectorUiState(
                    isLoading = true,
                    loadProgress = 0.12f,
                    loadStageRes = R.string.inspector_loading_package,
                )
            }
            val loaded = AppInspectorLoader.load(application, packageName)
            val privilegedReady = privilegedProvider.isPrivilegedAvailable()
            finalizeUnifiedLoad(loaded, privilegedReady)
        }
    }

    fun loadExternalUri(uri: Uri) {
        loadJob?.cancel()
        manifestJob?.cancel()
        vtScanJob?.cancel()
        clearTempCache()
        loadJob = viewModelScope.launch {
            _uiState.update {
                AppInspectorUiState(
                    isLoading = true,
                    loadProgress = 0.12f,
                    loadStageRes = R.string.inspector_loading_package,
                )
            }
            val result = ApkFileInspectorLoader.load(application, uri)
            tempCacheDir = result.tempDir
            currentPackageName = result.uiState.overview?.packageName.orEmpty()
            finalizeUnifiedLoad(result.uiState, privilegedReady = false)
        }
    }

    private suspend fun finalizeUnifiedLoad(loaded: AppInspectorUiState, privilegedReady: Boolean) {
        val overview = loaded.overview
        if (overview == null) {
            _uiState.value = loaded.copy(isLoading = false, privilegedReady = privilegedReady)
            return
        }
        val vtDisabled = runCatching { InstallVirusTotalHelper.isDisabled(application, scannerOrchestrator) }.getOrDefault(false)
        val activeScannerId = runCatching { scannerOrchestrator.getActivePrimaryScanner(application) }
            .getOrDefault(app.pwhs.core.domain.scanner.ScannerProviderId.VIRUSDETEC)
        _uiState.update {
            it.copy(
                isLoading = true,
                loadProgress = 0.34f,
                loadStageRes = R.string.inspector_loading_checksums,
            )
        }
        val analysis = AppInspectorSecurityAnalyzer.analyze(
            context = application,
            splits = loaded.splits,
            baseApkPath = overview.sourceDir,
            abis = overview.abis,
            is32BitOnly = overview.is32BitOnly,
            extractNativeLibs = loaded.manifestFlags?.extractNativeLibs ?: true,
            onProgress = { progress, stageRes ->
                _uiState.update { it.copy(loadProgress = progress, loadStageRes = stageRes) }
            },
        )
        _uiState.value = loaded.copy(
            isLoading = false,
            isSecurityLoading = false,
            loadProgress = 1f,
            privilegedReady = privilegedReady,
            securityAnalysis = analysis,
            vtDisabled = vtDisabled,
            activeScannerId = activeScannerId,
            vtSha256 = analysis.apkSha256,
        )
    }

    fun scanVirusTotal(context: Context) {
        val state = _uiState.value
        val overview = state.overview ?: return
        val certSha = state.certificates.firstOrNull()?.sha256?.replace(":", "")?.lowercase().orEmpty()
        val precomputed = state.securityAnalysis?.apkSha256.orEmpty()
        _uiState.update {
            it.copy(
                showVtSheet = true,
                vtResult = VtResult(status = VtStatus.SCANNING),
                vtSha256 = precomputed,
            )
        }
        vtScanJob?.cancel()
        vtScanJob = viewModelScope.launch {
            val activeScannerId = runCatching { scannerOrchestrator.getActivePrimaryScanner(application) }
                .getOrDefault(app.pwhs.core.domain.scanner.ScannerProviderId.VIRUSDETEC)
            _uiState.update { it.copy(activeScannerId = activeScannerId) }
            ManageScanHelper.scanApkOverview(
                context = context,
                baseApkPath = overview.sourceDir,
                packageName = overview.packageName,
                appName = overview.appName,
                versionName = overview.versionName,
                versionCode = overview.versionCode,
                minSdk = overview.minSdk,
                targetSdk = overview.targetSdk,
                precomputedSha256 = precomputed,
                certSha256 = certSha,
                installerPackage = overview.installerPackage,
                scannerOrchestrator = scannerOrchestrator,
                notifier = virusTotalNotifier,
                onUpdateSha256 = { sha -> _uiState.update { it.copy(vtSha256 = sha) } },
                onProgress = { res -> _uiState.update { it.copy(vtResult = res) } },
            )
        }
    }

    fun openVtSheet() { _uiState.update { it.copy(showVtSheet = true) } }
    fun dismissVtSheet() { _uiState.update { it.copy(showVtSheet = false) } }

    fun refreshPrivilegedReady() {
        viewModelScope.launch {
            val ready = privilegedProvider.isPrivilegedAvailable()
            _uiState.update { it.copy(privilegedReady = ready) }
        }
    }

    fun refreshSecurityConfig() {
        viewModelScope.launch {
            val vtDisabled = runCatching { InstallVirusTotalHelper.isDisabled(application, scannerOrchestrator) }.getOrDefault(false)
            val activeScannerId = runCatching { scannerOrchestrator.getActivePrimaryScanner(application) }
                .getOrDefault(app.pwhs.core.domain.scanner.ScannerProviderId.VIRUSDETEC)
            _uiState.update { it.copy(vtDisabled = vtDisabled, activeScannerId = activeScannerId) }
        }
    }

    fun loadManifestIfNeeded() {
        val state = _uiState.value
        if (state.manifestXml != null || state.isManifestLoading) return
        val overview = state.overview ?: return
        manifestJob?.cancel()
        manifestJob = viewModelScope.launch {
            _uiState.update { it.copy(isManifestLoading = true, manifestError = null) }
            val xml = withContext(Dispatchers.IO) {
                val resResolver: ((Int) -> String?)? = if (!state.isExternalApk) {
                    val pkgRes = runCatching {
                        application.createPackageContext(overview.packageName, 0).resources
                    }.getOrNull()
                    if (pkgRes != null) {
                        { id: Int -> runCatching { pkgRes.getResourceName(id).substringAfter(':') }.getOrNull() }
                    } else null
                } else null
                BinaryXmlDecoder.extractFromApk(File(overview.sourceDir), resResolver)
            }
            _uiState.update {
                it.copy(
                    isManifestLoading = false,
                    manifestXml = xml,
                    manifestError = if (xml == null) application.getString(R.string.inspector_manifest_empty) else null,
                )
            }
        }
    }

    private fun clearTempCache() {
        val dir = tempCacheDir ?: return
        tempCacheDir = null
        runCatching { dir.deleteRecursively() }
    }

    override fun onCleared() {
        clearTempCache()
        super.onCleared()
    }

    fun buildReportText(): String = InspectorReportFormatter.formatMarkdownReport(_uiState.value)

    fun backupApk() {
        val overview = _uiState.value.overview ?: return
        if (_uiState.value.isBackingUp) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBackingUp = true) }
            val result = ManageExtractHelper.extractApp(
                context = application,
                packageName = overview.packageName,
                appName = overview.appName,
                mode = ExtractMode.Backup,
                outputDir = null,
                onProgress = { _, _ -> },
            )
            val message = when (result) {
                is ExtractState.Done -> application.getString(R.string.inspector_backup_success, overview.appName)
                is ExtractState.Error -> application.getString(R.string.inspector_backup_failed, result.message)
                else -> null
            }
            _uiState.update { it.copy(isBackingUp = false, actionMessage = message) }
        }
    }

    fun launchActivity(component: AppComponentItem) {
        viewModelScope.launch {
            if (component.exported) {
                val directOk = runCatching {
                    val intent = Intent().apply {
                        setComponent(ComponentName(component.packageName, component.className))
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    application.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (directOk) {
                    AnalyticsHelper.logApkInspectorActivityLaunched(exported = true, success = true)
                    return@launch
                }
            }

            val executor = privilegedProvider.resolveExecutor()
            if (executor == null) {
                AnalyticsHelper.logApkInspectorActivityLaunched(exported = component.exported, success = false)
                _uiState.update {
                    it.copy(actionMessage = application.getString(R.string.inspector_launch_requires_privileged))
                }
                return@launch
            }

            val result = when (executor) {
                PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.startActivity(
                    component.packageName,
                    component.className,
                )
                PrivilegedExecutor.Root -> withContext(Dispatchers.IO) {
                    val res = Shell.cmd("am start -n '${component.packageName}/${component.className}'").exec()
                    if (res.isSuccess) Result.success(res.out.joinToString("\n"))
                    else Result.failure(RuntimeException(res.err.joinToString("\n").ifBlank { "am start failed" }))
                }
            }
            AnalyticsHelper.logApkInspectorActivityLaunched(exported = component.exported, success = result.isSuccess)
            if (result.isFailure) {
                _uiState.update {
                    it.copy(
                        actionMessage = application.getString(
                            R.string.inspector_launch_failed,
                            result.exceptionOrNull()?.message ?: "unknown",
                        )
                    )
                }
            }
        }
    }

    fun toggleComponent(component: AppComponentItem, enable: Boolean) {
        if (component.packageName == application.packageName) {
            _uiState.update {
                it.copy(actionMessage = application.getString(R.string.inspector_toggle_self_blocked))
            }
            return
        }
        viewModelScope.launch {
            val executor = privilegedProvider.resolveExecutor()
            if (executor == null) {
                _uiState.update {
                    it.copy(actionMessage = application.getString(R.string.manage_privileged_unavailable))
                }
                return@launch
            }
            val result = when (executor) {
                PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.setComponentEnabled(
                    component.packageName,
                    component.className,
                    enable,
                )
                PrivilegedExecutor.Root -> withContext(Dispatchers.IO) {
                    val target = "'${component.packageName}/${component.className}'"
                    if (enable) {
                        val res = Shell.cmd("pm enable --user 0 $target").exec()
                        if (res.isSuccess) Result.success(res.out.joinToString("\n"))
                        else Result.failure(RuntimeException(res.err.joinToString("\n").ifBlank { res.out.joinToString("\n").ifBlank { "pm failed" } }))
                    } else {
                        val res = Shell.cmd("pm disable --user 0 $target").exec()
                        if (res.isSuccess) {
                            Result.success(res.out.joinToString("\n"))
                        } else {
                            val fallback = Shell.cmd("pm disable-user --user 0 $target").exec()
                            if (fallback.isSuccess) Result.success(fallback.out.joinToString("\n"))
                            else Result.failure(RuntimeException(fallback.err.joinToString("\n").ifBlank { fallback.out.joinToString("\n").ifBlank { "pm failed" } }))
                        }
                    }
                }
            }
            AnalyticsHelper.logApkInspectorComponentToggled(
                componentType = component.type.name.lowercase(),
                enabled = enable,
                isAdsSdk = component.libraryTag?.isTrackerOrAd == true,
                method = executor.name.lowercase(),
                success = result.isSuccess,
            )
            if (result.isSuccess) {
                _uiState.update { state ->
                    state.copy(
                        components = state.components.map { item ->
                            if (item.className == component.className && item.type == component.type) {
                                item.copy(enabled = enable)
                            } else item
                        },
                        actionMessage = application.getString(
                            if (enable) R.string.inspector_component_enabled else R.string.inspector_component_disabled,
                            component.shortName,
                        ),
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        actionMessage = application.getString(
                            R.string.inspector_component_toggle_failed,
                            result.exceptionOrNull()?.message ?: "unknown",
                        )
                    )
                }
            }
        }
    }

    fun toggleComponentsBatch(targets: List<AppComponentItem>, enable: Boolean) {
        if (_uiState.value.bulkToggleState != null) return
        val pending = targets
            .distinctBy { it.className }
            .filter { it.enabled != enable }
        if (pending.isEmpty()) return
        if (pending.any { it.packageName == application.packageName }) {
            _uiState.update {
                it.copy(actionMessage = application.getString(R.string.inspector_toggle_self_blocked))
            }
            return
        }
        val packageName = pending.first().packageName
        viewModelScope.launch {
            val executor = privilegedProvider.resolveExecutor()
            if (executor == null) {
                _uiState.update {
                    it.copy(actionMessage = application.getString(R.string.manage_privileged_unavailable))
                }
                return@launch
            }
            val succeededAll = mutableSetOf<String>()
            val failedAll = mutableSetOf<String>()
            var lastError: Throwable? = null
            var processed = 0
            _uiState.update {
                it.copy(
                    bulkToggleState = BulkToggleProgress(
                        enabling = enable,
                        completed = 0,
                        total = pending.size,
                    )
                )
            }
            try {
                for (chunk in pending.chunked(30)) {
                    val chunkNames = chunk.map { it.className }
                    val chunkResult = when (executor) {
                        PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.setComponentsEnabledBatch(
                            packageName = packageName,
                            componentNames = chunkNames,
                            enabled = enable,
                        )
                        PrivilegedExecutor.Root -> withContext(Dispatchers.IO) {
                            runCatching {
                                val script = ShizukuShellExecutor.buildBatchComponentScript(
                                    packageName = packageName,
                                    componentNames = chunkNames,
                                    enabled = enable,
                                )
                                val res = Shell.cmd(script).exec()
                                ShizukuShellExecutor.parseBatchComponentOutput(
                                    packageName = packageName,
                                    requested = chunkNames,
                                    stdout = res.out.joinToString("\n"),
                                )
                            }
                        }
                    }
                    processed += chunk.size
                    val batch = chunkResult.getOrNull()
                    if (batch != null) {
                        succeededAll.addAll(batch.succeeded)
                        failedAll.addAll(batch.failed)
                        _uiState.update { state ->
                            state.copy(
                                components = state.components.map { item ->
                                    if (item.className in batch.succeeded) item.copy(enabled = enable) else item
                                },
                                bulkToggleState = BulkToggleProgress(
                                    enabling = enable,
                                    completed = processed,
                                    total = pending.size,
                                ),
                            )
                        }
                    } else {
                        lastError = chunkResult.exceptionOrNull()
                        failedAll.addAll(chunkNames)
                        _uiState.update { state ->
                            state.copy(
                                bulkToggleState = BulkToggleProgress(
                                    enabling = enable,
                                    completed = processed,
                                    total = pending.size,
                                ),
                            )
                        }
                    }
                }
                AnalyticsHelper.logApkInspectorComponentToggled(
                    componentType = "batch",
                    enabled = enable,
                    isAdsSdk = pending.all { it.libraryTag?.isTrackerOrAd == true },
                    method = executor.name.lowercase(),
                    success = succeededAll.isNotEmpty(),
                )
                val message = when {
                    succeededAll.isEmpty() && lastError != null -> application.getString(
                        R.string.inspector_component_toggle_failed,
                        lastError.message ?: "unknown",
                    )
                    failedAll.isEmpty() -> application.getString(
                        if (enable) R.string.inspector_bulk_enabled_success else R.string.inspector_bulk_disabled_success,
                        succeededAll.size,
                    )
                    else -> application.getString(
                        if (enable) R.string.inspector_bulk_enabled_partial else R.string.inspector_bulk_disabled_partial,
                        succeededAll.size,
                        pending.size,
                        failedAll.size,
                    )
                }
                _uiState.update { it.copy(actionMessage = message) }
            } finally {
                _uiState.update { it.copy(bulkToggleState = null) }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(actionMessage = null) }
    }
}
