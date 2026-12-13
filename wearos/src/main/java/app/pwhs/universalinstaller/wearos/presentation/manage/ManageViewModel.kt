package app.pwhs.universalinstaller.wearos.presentation.manage

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.domain.InstalledApp
import app.pwhs.core.install.ApkExtractor
import app.pwhs.core.network.apkmirror.ApkMirrorPackager
import app.pwhs.core.network.apkmirror.ApkMirrorService
import app.pwhs.core.network.apkmirror.ApkMirrorSubmitCoordinator
import app.pwhs.core.network.apkmirror.ApkMirrorSubmitState
import app.pwhs.core.network.apkmirror.ApkMirrorTarget
import app.pwhs.universalinstaller.wearos.BuildConfig
import app.pwhs.universalinstaller.wearos.data.WearInstalledAppsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface WearExtractState {
    data object Idle : WearExtractState
    data class Running(val appName: String, val progressPct: Int) : WearExtractState
    data class Done(val appName: String) : WearExtractState
    data class Error(val appName: String, val message: String) : WearExtractState
}

class ManageViewModel(
    private val repository: WearInstalledAppsRepository,
    application: Application,
) : AndroidViewModel(application) {

    val apps: StateFlow<List<InstalledApp>> = repository.apps
    val isLoading: StateFlow<Boolean> = repository.isLoading

    private val _includeSystem = MutableStateFlow(false)
    val includeSystem: StateFlow<Boolean> = _includeSystem.asStateFlow()

    private val apkMirrorService = ApkMirrorService(
        username = BuildConfig.APKMIRROR_API_USER,
        password = BuildConfig.APKMIRROR_API_PASS,
        appVersionName = BuildConfig.VERSION_NAME,
    )
    val isApkMirrorConfigured: Boolean = apkMirrorService.isConfigured()

    private val _apkMirrorState = MutableStateFlow<ApkMirrorSubmitState>(ApkMirrorSubmitState.Idle)
    val apkMirrorState: StateFlow<ApkMirrorSubmitState> = _apkMirrorState.asStateFlow()

    private val _apkMirrorFullName = MutableStateFlow("")
    val apkMirrorFullName: StateFlow<String> = _apkMirrorFullName.asStateFlow()

    private val _apkMirrorEmail = MutableStateFlow("")
    val apkMirrorEmail: StateFlow<String> = _apkMirrorEmail.asStateFlow()

    private val _extractState = MutableStateFlow<WearExtractState>(WearExtractState.Idle)
    val extractState: StateFlow<WearExtractState> = _extractState.asStateFlow()

    private var apkMirrorJob: Job? = null
    private var extractJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { repository.refresh(_includeSystem.value) }
    }

    fun toggleSystemApps() {
        _includeSystem.value = !_includeSystem.value
        refresh()
    }

    fun sourceDirOf(packageName: String): String? = repository.sourceDirOf(packageName)

    /**
     * Tapping a row must not destroy anything — that is what the swipe is for. Wear's Settings
     * does honour the per-app details intent, contrary to what resolve-activity suggests: it
     * answers with its main activity but routes on the package URI.
     */
    fun openAppInfo(packageName: String) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "package:$packageName".toUri(),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    /** Wear ships the standard uninstaller, so the system dialog does the asking and the work. */
    fun uninstall(packageName: String) {
        val intent = Intent(Intent.ACTION_DELETE, "package:$packageName".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
    }

    fun submitToApkMirror(app: InstalledApp) {
        if (!isApkMirrorConfigured) return
        if (_apkMirrorState.value is ApkMirrorSubmitState.Preparing ||
            _apkMirrorState.value is ApkMirrorSubmitState.Checking ||
            _apkMirrorState.value is ApkMirrorSubmitState.Uploading
        ) return

        val appCtx = getApplication<Application>().applicationContext
        apkMirrorJob?.cancel()
        apkMirrorJob = viewModelScope.launch {
            val prefs = runCatching { appCtx.dataStore.data.first() }.getOrNull()
            _apkMirrorFullName.value = prefs?.get(SharedPrefsKeys.APKMIRROR_FULLNAME).orEmpty()
            _apkMirrorEmail.value = prefs?.get(SharedPrefsKeys.APKMIRROR_EMAIL).orEmpty()

            ApkMirrorSubmitCoordinator.prepareAndCheck(
                context = appCtx,
                service = apkMirrorService,
                target = ApkMirrorTarget.InstalledAppTarget(
                    packageName = app.packageName,
                    appName = app.appName,
                    versionName = app.versionName,
                ),
                onState = { _apkMirrorState.value = it },
            )
        }
    }

    fun confirmApkMirrorUpload(fullName: String, email: String, changes: String) {
        val ready = _apkMirrorState.value as? ApkMirrorSubmitState.ReadyToSubmit ?: return
        val trimmedName = fullName.trim()
        val trimmedEmail = email.trim()
        if (trimmedName.isEmpty() || !ApkMirrorService.isValidEmail(trimmedEmail)) return
        val trimmedChanges = changes.trim().ifBlank { null }
        val appCtx = getApplication<Application>().applicationContext

        apkMirrorJob?.cancel()
        // Run in application-lifetime background scope so leaving the screen doesn't cancel the upload
        apkMirrorJob = ApkMirrorSubmitCoordinator.backgroundUploadScope.launch {
            runCatching {
                appCtx.dataStore.edit { prefs ->
                    prefs[SharedPrefsKeys.APKMIRROR_FULLNAME] = trimmedName
                    prefs[SharedPrefsKeys.APKMIRROR_EMAIL] = trimmedEmail
                }
            }
            _apkMirrorFullName.value = trimmedName
            _apkMirrorEmail.value = trimmedEmail

            ApkMirrorSubmitCoordinator.uploadPrepared(
                service = apkMirrorService,
                ready = ready,
                fullName = trimmedName,
                email = trimmedEmail,
                changes = trimmedChanges,
                onState = { _apkMirrorState.value = it },
                context = appCtx,
            )
        }
    }

    fun cancelApkMirrorSubmit() {
        apkMirrorJob?.cancel()
        apkMirrorJob = null
        val current = _apkMirrorState.value
        if (current is ApkMirrorSubmitState.ReadyToSubmit) {
            ApkMirrorPackager.cleanup(current.tempDir)
        }
        _apkMirrorState.value = ApkMirrorSubmitState.Idle
    }

    fun dismissApkMirrorSubmit() {
        val current = _apkMirrorState.value
        if (current is ApkMirrorSubmitState.ReadyToSubmit) {
            ApkMirrorPackager.cleanup(current.tempDir)
        }
        _apkMirrorState.value = ApkMirrorSubmitState.Idle
    }

    fun extractApk(app: InstalledApp) {
        if (_extractState.value is WearExtractState.Running) return
        extractJob?.cancel()
        _extractState.value = WearExtractState.Running(app.appName, 0)
        extractJob = viewModelScope.launch {
            val result = ApkExtractor.extract(
                context = getApplication<Application>().applicationContext,
                packageName = app.packageName,
                outputDir = null,
                filenameTemplate = "{name}-{version}",
            ) { bytes, total ->
                val pct = if (total > 0L) ((bytes * 100L) / total).toInt().coerceIn(0, 100) else 0
                _extractState.value = WearExtractState.Running(app.appName, pct)
            }
            _extractState.value = when (result) {
                is ApkExtractor.Result.Success -> WearExtractState.Done(app.appName)
                is ApkExtractor.Result.Failure -> WearExtractState.Error(app.appName, result.message)
            }
        }
    }

    fun dismissExtract() {
        _extractState.value = WearExtractState.Idle
    }
}
