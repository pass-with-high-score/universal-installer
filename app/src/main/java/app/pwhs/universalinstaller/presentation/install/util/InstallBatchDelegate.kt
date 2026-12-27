package app.pwhs.universalinstaller.presentation.install.util

import android.app.Application
import android.content.Context
import android.net.Uri
import app.pwhs.core.domain.model.VtScanPhase
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.util.StorageUtil
import app.pwhs.universalinstaller.data.remote.VirusTotalNotifier
import app.pwhs.universalinstaller.domain.model.VtResult
import app.pwhs.universalinstaller.domain.model.VtStatus
import app.pwhs.universalinstaller.presentation.install.BatchApkEntry
import app.pwhs.universalinstaller.presentation.install.BatchInstallState
import app.pwhs.universalinstaller.presentation.install.components.ApkDetailSection
import app.pwhs.universalinstaller.presentation.install.controller.BaseInstallController
import app.pwhs.universalinstaller.telemetry.Telemetry
import app.pwhs.universalinstaller.telemetry.TelemetryEvents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class InstallBatchDelegate(
    private val application: Application,
    private val scope: CoroutineScope,
    private val securityScannerOrchestrator: SecurityScannerOrchestrator,
    private val virusTotalNotifier: VirusTotalNotifier,
    private val backendFactory: app.pwhs.universalinstaller.presentation.install.controller.InstallerBackendFactory? = null,
    private val resolveController: suspend (String?) -> BaseInstallController,
    private val onStorageInsufficient: (Long) -> Unit = {},
    private val onSessionTracked: ((UUID, String, String, String?) -> Unit)? = null,
) {
    private val _batchState = MutableStateFlow<BatchInstallState>(BatchInstallState.Idle)
    val batchState: StateFlow<BatchInstallState> = _batchState.asStateFlow()

    private val _batchDetailUri = MutableStateFlow<Uri?>(null)
    val batchDetailUri: StateFlow<Uri?> = _batchDetailUri.asStateFlow()

    private val _batchDetailInitialSection = MutableStateFlow(ApkDetailSection.INFO)
    val batchDetailInitialSection: StateFlow<ApkDetailSection> = _batchDetailInitialSection.asStateFlow()

    private var batchParseJob: Job? = null
    private var batchLookupJob: Job? = null
    private val entryScanJobs = ConcurrentHashMap<Uri, Job>()
    private val deepScanSemaphore = Semaphore(permits = MAX_CONCURRENT_DEEP_SCANS)

    private companion object {
        const val MAX_CONCURRENT_LOOKUPS = 3
        const val MAX_CONCURRENT_DEEP_SCANS = 2
    }

    private fun cancelSecurityJobs() {
        batchLookupJob?.cancel()
        batchLookupJob = null
        entryScanJobs.values.forEach { it.cancel() }
        entryScanJobs.clear()
    }

    private fun updateEntry(uri: Uri, transform: (BatchApkEntry) -> BatchApkEntry) {
        _batchState.update { current ->
            val ready = current as? BatchInstallState.Ready ?: return@update current
            BatchInstallState.Ready(
                ready.entries.map { entry -> if (entry.uri == uri) transform(entry) else entry }
            )
        }
    }

    fun parseBatch(context: Context, uris: List<Uri>, mergeSplits: Boolean) {
        if (uris.size <= 1) return
        cancelSecurityJobs()
        _batchState.value = BatchInstallState.Parsing(
            uris = uris,
            processed = 0,
            total = uris.size,
        )
        batchParseJob?.cancel()
        batchParseJob = scope.launch {
            val entries = BatchInstallHelper.parseBatchUrisWithAckpine(
                context = context,
                uris = uris,
                useMerge = mergeSplits,
                onProgress = { processed, total ->
                    _batchState.value = BatchInstallState.Parsing(uris, processed, total)
                },
            )
            _batchState.value = BatchInstallState.Ready(entries)
            launchBatchLookups(context.applicationContext, entries)
        }
    }

    private fun launchBatchLookups(context: Context, entries: List<BatchApkEntry>) {
        batchLookupJob?.cancel()
        batchLookupJob = scope.launch {
            if (InstallVirusTotalHelper.isDisabled(context, securityScannerOrchestrator)) return@launch
            val eligible = entries.filter { it.parseError == null && it.splitUris.isNotEmpty() }
            if (eligible.isEmpty()) return@launch

            val eligibleUris = eligible.mapTo(mutableSetOf()) { it.uri }
            _batchState.update { current ->
                val ready = current as? BatchInstallState.Ready ?: return@update current
                BatchInstallState.Ready(
                    ready.entries.map { entry ->
                        if (entry.uri in eligibleUris && entry.apkInfo.vtResult == null) {
                            entry.copy(
                                apkInfo = entry.apkInfo.copy(
                                    vtResult = VtResult(
                                        status = VtStatus.SCANNING,
                                        scanPhase = VtScanPhase.HASHING,
                                    )
                                )
                            )
                        } else {
                            entry
                        }
                    }
                )
            }

            val semaphore = Semaphore(permits = MAX_CONCURRENT_LOOKUPS)
            val rateLimited = AtomicBoolean(false)
            val rateLimitMessage = AtomicReference("")

            coroutineScope {
                eligible.map { entry ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            if (entryScanJobs[entry.uri]?.isActive == true) return@withPermit
                            if (rateLimited.get()) {
                                updateEntry(entry.uri) { cur ->
                                    if (entryScanJobs[cur.uri]?.isActive == true) cur
                                    else cur.copy(
                                        apkInfo = cur.apkInfo.copy(
                                            vtResult = VtResult(
                                                status = VtStatus.RATE_LIMITED,
                                                errorMessage = rateLimitMessage.get(),
                                            )
                                        )
                                    )
                                }
                                return@withPermit
                            }
                            try {
                                val (sha256, vtResult) = InstallVirusTotalHelper.launchHashLookupOnly(
                                    context = context,
                                    originalUri = entry.uri,
                                    scannerOrchestrator = securityScannerOrchestrator,
                                    apkInfo = entry.apkInfo,
                                    onAutoLookupStart = {
                                        updateEntry(entry.uri) { cur ->
                                            if (entryScanJobs[cur.uri]?.isActive != true &&
                                                cur.apkInfo.vtResult?.status == VtStatus.SCANNING
                                            ) {
                                                cur.copy(
                                                    apkInfo = cur.apkInfo.copy(
                                                        vtResult = VtResult(
                                                            status = VtStatus.SCANNING,
                                                            scanPhase = VtScanPhase.LOOKUP_CACHE,
                                                        )
                                                    )
                                                )
                                            } else {
                                                cur
                                            }
                                        }
                                    },
                                )
                                if (entryScanJobs[entry.uri]?.isActive == true) return@withPermit
                                if (vtResult?.status == VtStatus.RATE_LIMITED) {
                                    rateLimitMessage.set(vtResult.errorMessage)
                                    rateLimited.set(true)
                                }
                                val md5 = InstallVirusTotalHelper.cachedMd5(sha256)
                                updateEntry(entry.uri) { cur ->
                                    if (entryScanJobs[cur.uri]?.isActive == true) cur
                                    else cur.copy(
                                        selected = if (vtResult?.status == VtStatus.MALICIOUS) false else cur.selected,
                                        apkInfo = cur.apkInfo.copy(
                                            sha256 = sha256.ifBlank { cur.apkInfo.sha256 },
                                            md5 = md5.ifBlank { cur.apkInfo.md5 },
                                            vtResult = vtResult,
                                        ),
                                    )
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (entryScanJobs[entry.uri]?.isActive == true) return@withPermit
                                updateEntry(entry.uri) { cur ->
                                    cur.copy(
                                        apkInfo = cur.apkInfo.copy(
                                            vtResult = VtResult(
                                                status = VtStatus.ERROR,
                                                errorMessage = e.message.orEmpty(),
                                            )
                                        )
                                    )
                                }
                            }
                        }
                    }
                }.awaitAll()
            }
        }
    }

    fun scanBatchEntry(context: Context, uri: Uri) {
        if (entryScanJobs[uri]?.isActive == true) return
        val ready = _batchState.value as? BatchInstallState.Ready ?: return
        val entry = ready.entries.find { it.uri == uri } ?: return
        if (entry.parseError != null) return

        val appCtx = context.applicationContext
        lateinit var job: Job
        job = scope.launch {
            try {
                if (InstallVirusTotalHelper.isDisabled(appCtx, securityScannerOrchestrator)) return@launch
                updateEntry(uri) { cur ->
                    cur.copy(
                        apkInfo = cur.apkInfo.copy(
                            vtResult = VtResult(
                                status = VtStatus.QUEUED,
                                scanPhase = VtScanPhase.QUEUED,
                            )
                        )
                    )
                }
                deepScanSemaphore.withPermit {
                    val latestEntry = (_batchState.value as? BatchInstallState.Ready)
                        ?.entries
                        ?.find { it.uri == uri }
                        ?: return@withPermit
                    Telemetry.feature(TelemetryEvents.FEATURE_VIRUSTOTAL)
                    InstallVirusTotalHelper.scanVirusTotal(
                        context = appCtx,
                        uri = latestEntry.uri,
                        fileName = latestEntry.fileName,
                        current = latestEntry.apkInfo,
                        scannerOrchestrator = securityScannerOrchestrator,
                        virusTotalNotifier = virusTotalNotifier,
                        onUpdateSha256 = { sha256 ->
                            val md5 = InstallVirusTotalHelper.cachedMd5(sha256)
                            updateEntry(uri) { cur ->
                                cur.copy(
                                    apkInfo = cur.apkInfo.copy(
                                        sha256 = sha256,
                                        md5 = md5.ifBlank { cur.apkInfo.md5 },
                                    )
                                )
                            }
                        },
                        onProgress = { vtResult ->
                            updateEntry(uri) { cur ->
                                cur.copy(
                                    selected = if (vtResult.status == VtStatus.MALICIOUS) false else cur.selected,
                                    apkInfo = cur.apkInfo.copy(vtResult = vtResult),
                                )
                            }
                        },
                    )
                }
            } finally {
                entryScanJobs.remove(uri, job)
            }
        }
        entryScanJobs[uri] = job
    }

    fun toggleBatchSelection(uri: Uri) {
        _batchState.value = BatchInstallHelper.toggleBatchSelection(_batchState.value, uri)
    }

    fun setBatchAllSelected(selected: Boolean) {
        _batchState.value = BatchInstallHelper.setBatchAllSelected(_batchState.value, selected)
    }

    fun dismissBatchInstall() {
        batchParseJob?.cancel()
        batchParseJob = null
        cancelSecurityJobs()
        _batchDetailUri.value = null
        _batchDetailInitialSection.value = ApkDetailSection.INFO
        _batchState.value = BatchInstallState.Idle
    }

    fun openBatchDetail(uri: Uri, initialSection: ApkDetailSection = ApkDetailSection.INFO) {
        _batchDetailInitialSection.value = initialSection
        _batchDetailUri.value = uri
    }

    fun closeBatchDetail() {
        _batchDetailUri.value = null
        _batchDetailInitialSection.value = ApkDetailSection.INFO
    }

    fun saveBatchDetail(uri: Uri, newSplitUris: List<Uri>) {
        _batchState.value = BatchInstallHelper.saveBatchDetail(_batchState.value, uri, newSplitUris)
        _batchDetailUri.value = null
        _batchDetailInitialSection.value = ApkDetailSection.INFO
    }

    fun confirmBatchInstall(selectedProfileId: String?) {
        val ready = _batchState.value as? BatchInstallState.Ready ?: return
        val picked = ready.entries.filter { it.selected && it.splitUris.isNotEmpty() }
        cancelSecurityJobs()
        _batchDetailUri.value = null
        _batchDetailInitialSection.value = ApkDetailSection.INFO
        _batchState.value = BatchInstallState.Idle
        if (picked.isEmpty()) return

        if (!StorageUtil.hasSufficientStorage(context = application)) {
            onStorageInsufficient(0L)
            return
        }

        scope.launch {
            InstallExecutionCoordinator.executeBatchInstall(
                application = application,
                scope = scope,
                picked = picked,
                currentProfileId = selectedProfileId,
                backendFactory = backendFactory,
                resolveActiveController = resolveController,
                onSessionTracked = onSessionTracked,
            )
        }
    }

    fun skipBatchParseAndInstall() {
        val parsing = _batchState.value as? BatchInstallState.Parsing ?: return
        val uris = parsing.uris
        batchParseJob?.cancel()
        batchParseJob = null
        cancelSecurityJobs()
        _batchState.value = BatchInstallState.Idle

        if (!StorageUtil.hasSufficientStorage(context = application)) {
            onStorageInsufficient(0L)
            return
        }

        scope.launch {
            InstallExecutionCoordinator.executeSkipBatch(
                application = application,
                scope = scope,
                uris = uris,
                resolveActiveController = { resolveController(null) },
            )
        }
    }
}
