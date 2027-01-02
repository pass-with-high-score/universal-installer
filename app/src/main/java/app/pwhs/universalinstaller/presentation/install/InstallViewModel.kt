package app.pwhs.universalinstaller.presentation.install

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.domain.scanner.ScannerProviderId
import app.pwhs.core.domain.scanner.SecurityScannerOrchestrator
import app.pwhs.core.domain.scanner.impl.VirusDetecScanner
import app.pwhs.core.network.DownloadProgress
import app.pwhs.core.network.VirusDetecService
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.local.DownloadHistoryDao
import app.pwhs.universalinstaller.data.local.InstallHistoryDao
import app.pwhs.universalinstaller.data.remote.PackageDownloadService
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.data.remote.VirusTotalNotifier
import app.pwhs.universalinstaller.domain.manager.InstallBlacklist
import app.pwhs.universalinstaller.domain.model.InstallerProfile
import app.pwhs.universalinstaller.domain.repository.SessionDataRepository
import app.pwhs.universalinstaller.presentation.install.controller.BaseInstallController
import app.pwhs.universalinstaller.presentation.install.controller.InstallerBackendFactory
import app.pwhs.universalinstaller.presentation.install.dialog.StorageWarningInfo
import app.pwhs.universalinstaller.presentation.install.util.AbiOverrideUtil
import app.pwhs.universalinstaller.presentation.install.util.InstallActionDelegate
import app.pwhs.universalinstaller.presentation.install.util.InstallBatchDelegate
import app.pwhs.universalinstaller.presentation.install.util.InstallControllerHolder
import app.pwhs.universalinstaller.presentation.install.util.InstallDialogDelegate
import app.pwhs.universalinstaller.presentation.install.util.InstallObbDelegate
import app.pwhs.universalinstaller.presentation.install.util.InstallParseDelegate
import app.pwhs.universalinstaller.presentation.install.util.InstallScanDelegate
import app.pwhs.universalinstaller.presentation.install.util.InstallViewModelHelper
import app.pwhs.universalinstaller.presentation.install.util.InstallWearDelegate
import app.pwhs.universalinstaller.telemetry.Telemetry
import app.pwhs.universalinstaller.telemetry.TelemetryEvents
import app.pwhs.universalinstaller.util.SignatureCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.solrudev.ackpine.installer.PackageInstaller
import ru.solrudev.ackpine.splits.SplitPackage
import ru.solrudev.ackpine.uninstaller.PackageUninstaller
import timber.log.Timber
import java.io.File
import java.util.UUID

class InstallViewModel(
    private val application: Application,
    packageInstaller: PackageInstaller,
    private val sessionDataRepository: SessionDataRepository,
    securityScannerOrchestrator: SecurityScannerOrchestrator,
    virusTotalNotifier: VirusTotalNotifier,
    packageDownloadService: PackageDownloadService,
    private val historyDao: InstallHistoryDao,
    downloadHistoryDao: DownloadHistoryDao,
    backendFactory: InstallerBackendFactory,
    packageUninstaller: PackageUninstaller,
    private val appScope: CoroutineScope,
    private val installNotifier: InstallProgressNotifier,
) : ViewModel() {

    constructor(
        application: Application,
        packageInstaller: PackageInstaller,
        sessionDataRepository: SessionDataRepository,
        virusDetecService: VirusDetecService,
        virusTotalNotifier: VirusTotalNotifier,
        packageDownloadService: PackageDownloadService,
        historyDao: InstallHistoryDao,
        downloadHistoryDao: DownloadHistoryDao,
        backendFactory: InstallerBackendFactory,
        packageUninstaller: PackageUninstaller,
        appScope: CoroutineScope,
        installNotifier: InstallProgressNotifier,
    ) : this(
        application = application,
        packageInstaller = packageInstaller,
        sessionDataRepository = sessionDataRepository,
        securityScannerOrchestrator = SecurityScannerOrchestrator(
            mapOf(ScannerProviderId.VIRUSDETEC to VirusDetecScanner(virusDetecService))
        ),
        virusTotalNotifier = virusTotalNotifier,
        packageDownloadService = packageDownloadService,
        historyDao = historyDao,
        downloadHistoryDao = downloadHistoryDao,
        backendFactory = backendFactory,
        packageUninstaller = packageUninstaller,
        appScope = appScope,
        installNotifier = installNotifier,
    )

    private val controllers = InstallControllerHolder(
        application = application,
        packageInstaller = packageInstaller,
        sessionDataRepository = sessionDataRepository,
        historyDao = historyDao,
        backendFactory = backendFactory,
        packageUninstaller = packageUninstaller,
    )

    private val dialogDelegate = InstallDialogDelegate()
    private val obbDelegate = InstallObbDelegate(application, viewModelScope)
    private val batchDelegate = InstallBatchDelegate(
        application = application,
        scope = appScope,
        securityScannerOrchestrator = securityScannerOrchestrator,
        virusTotalNotifier = virusTotalNotifier,
        backendFactory = backendFactory,
        resolveController = { activeController(it) },
        onStorageInsufficient = { showStorageWarning(it) },
        onSessionTracked = { id, pkg, app, icon ->
            installNotifier.track(id, pkg, app, icon)
        },
    )

    private val parseDelegate = InstallParseDelegate(
        application = application,
        scope = viewModelScope,
        securityScannerOrchestrator = securityScannerOrchestrator,
        virusTotalNotifier = virusTotalNotifier,
        obbDelegate = obbDelegate,
        onProfileMatched = { _selectedProfileId.value = it },
        onParseFailed = { dialogDelegate.parseFailed(it) },
    )

    private val scanDelegate = InstallScanDelegate(
        application = application,
        scope = viewModelScope,
        packageDownloadService = packageDownloadService,
        downloadHistoryDao = downloadHistoryDao,
        downloadNotifier = DownloadNotifier(application),
        onApkParsed = { ctx, uri, splitProvider, name, isAa ->
            parseApkInfo(ctx, uri, splitProvider, name, isAa)
        },
        onBatchSelected = { ctx, uris ->
            parseBatch(ctx, uris)
        },
    )

    private val wearDelegate = InstallWearDelegate(application, viewModelScope)

    val dialogTarget: StateFlow<DialogTarget?> = dialogDelegate.dialogTarget
    val dialogRetryCount: StateFlow<Int> = dialogDelegate.retryCount
    val isRetry: StateFlow<Boolean> = dialogDelegate.isRetry

    private var lastInstallTriggerTime = 0L

    private companion object {
        const val INSTALL_TRIGGER_DEBOUNCE_MS = 1000L
    }

    private val _mergeSplits = MutableStateFlow(false)
    private val _selectedProfileId = MutableStateFlow<String?>(null)
    private val _abiOverride = MutableStateFlow<String?>(null)
    private val _installError = MutableStateFlow<String?>(null)
    val installError: StateFlow<String?> = _installError.asStateFlow()

    fun clearInstallError() {
        _installError.value = null
    }

    private val blacklist: StateFlow<Set<String>> = application.dataStore.data
        .map { InstallBlacklist.read(it) }
        .catch { emit(emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val history = historyDao.getAll().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val uiState = InstallViewModelHelper.buildUiStateFlow(
        application = application,
        viewModelScope = viewModelScope,
        sessionDataRepository = sessionDataRepository,
        parseDelegate = parseDelegate,
        scanDelegate = scanDelegate,
        obbDelegate = obbDelegate,
        batchDelegate = batchDelegate,
        dialogDelegate = dialogDelegate,
        wearDelegate = wearDelegate,
        mergeSplits = _mergeSplits,
        selectedProfileId = _selectedProfileId,
        abiOverride = _abiOverride,
        controllers = controllers,
    )

    private suspend fun activeController(profileId: String? = null): BaseInstallController =
        controllers.activeController(profileId)

    fun clearHistory() { viewModelScope.launch { historyDao.clearAll() } }
    fun deleteHistoryEntry(id: Long) { viewModelScope.launch { historyDao.deleteById(id) } }
    fun setAllUsers(enabled: Boolean) { viewModelScope.launch { InstallActionDelegate.setAllUsers(application, enabled) } }
    fun setUserId(id: Int?) { viewModelScope.launch { InstallActionDelegate.setUserId(application, id) } }
    fun setAbiOverride(abi: String?) { _abiOverride.value = AbiOverrideUtil.sanitize(abi) }

    // ── Dialog Delegates ────────────────────────────────────────────────────

    fun dialogStartLoading() = dialogDelegate.startLoading()
    fun dialogShowPrepare() = dialogDelegate.showPrepare()
    fun dialogShowMenu(initialTab: Int = 0) = dialogDelegate.showMenu(initialTab)
    fun dialogBackToPrepare() {
        val target = dialogDelegate.dialogTarget.value
        if (target != null) {
            viewModelScope.launch { controllers.activeController().cancel(target.sessionId, appScope) }
            sessionDataRepository.removeSessionData(target.sessionId)
            dialogDelegate.clearTarget()
            parseDelegate.restoreLastParsedIfEmpty()
        }
        dialogDelegate.backToPrepare()
    }
    fun dialogStartInstalling() = dialogDelegate.startInstalling()
    fun dialogInstallSuccess() = dialogDelegate.installSuccess()
    fun dialogInstallFailed(error: String) = dialogDelegate.installFailed(error)
    fun dialogReadFailed(reason: String) = dialogDelegate.readFailed(reason)
    fun dialogParseFailed(reason: String) = dialogDelegate.parseFailed(reason)
    fun dialogPermissionRequired() = dialogDelegate.permissionRequired()
    fun dialogReturnToPrepare() = dialogDelegate.returnToPrepare()

    private val _storageWarningInfo = MutableStateFlow<StorageWarningInfo?>(null)
    val storageWarningInfo: StateFlow<StorageWarningInfo?> = _storageWarningInfo.asStateFlow()

    fun showStorageWarning(requiredBytes: Long = 0L) {
        _storageWarningInfo.value = StorageWarningInfo.create(requiredBytes)
    }

    fun dismissStorageWarning() {
        _storageWarningInfo.value = null
    }

    fun updateDialogDownloadProgress(progress: DownloadProgress?) =
        dialogDelegate.updateDownloadProgress(progress)

    fun dialogClose() = dialogDelegate.close()
    fun cancelDialogDownload() = dialogDelegate.cancelDownload(application)

    fun startDialogNetworkDownload(
        context: Context,
        uri: Uri,
        onFileDownloaded: (File, String) -> Unit,
    ) = dialogDelegate.startNetworkDownload(context, uri, onFileDownloaded)

    fun setMergeSplits(merge: Boolean) {
        _mergeSplits.value = merge
        val state = batchDelegate.batchState.value
        if (state is BatchInstallState.Ready) {
            parseBatch(application, state.entries.map { it.uri })
        }
    }

    fun applyProfile(profile: InstallerProfile) {
        Telemetry.feature(TelemetryEvents.FEATURE_INSTALLER_PROFILE)
        _selectedProfileId.value = profile.id
    }

    fun selectProfile(profileId: String?) {
        _selectedProfileId.value = profileId
    }

    fun clearDialogTarget() {
        dialogDelegate.clearTarget()
        _selectedProfileId.value = null
    }

    fun getAppLaunchIntent(packageName: String) =
        application.packageManager.getLaunchIntentForPackage(packageName)

    fun setAppProfileMapping(packageName: String, profileId: String?) {
        viewModelScope.launch {
            InstallActionDelegate.setAppProfileMapping(application, packageName, profileId)
        }
    }

    // ── Single Package Parsing ──────────────────────────────────────────────

    val pendingOriginalUri: Uri?
        get() = parseDelegate.pendingOriginalUri

    fun setPendingOriginalUri(uri: Uri?) = parseDelegate.setPendingOriginalUri(uri)

    fun parseApkInfo(
        context: Context,
        uri: Uri,
        splitPackage: SplitPackage.Provider,
        fileName: String,
        isAndroidAuto: Boolean? = null,
    ) {
        _abiOverride.value = null
        parseDelegate.parseApkInfo(
            context = context,
            uri = uri,
            splitPackage = splitPackage,
            fileName = fileName,
            isAndroidAuto = isAndroidAuto,
            blacklist = blacklist.value,
            currentProfiles = uiState.value.installerProfiles,
            appProfileMapping = uiState.value.appProfileMapping,
        )
    }

    fun toggleSplit(index: Int) = parseDelegate.toggleSplit(index)

    fun dismissPendingInstall() {
        _installError.value = null
        _abiOverride.value = null
        parseDelegate.dismissPendingInstall()
    }

    suspend fun stashPendingInstall() = parseDelegate.stashPendingInstall()
    fun restorePendingInstall(entry: PendingInstallStore.Entry, resumeBackgroundScans: Boolean = true) =
        parseDelegate.restorePendingInstall(entry, resumeBackgroundScans)
    fun scanVirusTotal(context: Context) = parseDelegate.scanVirusTotal(context)

    fun confirmInstall(trackDialogTarget: Boolean = false, keepApk: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastInstallTriggerTime < INSTALL_TRIGGER_DEBOUNCE_MS) {
            Timber.w("confirmInstall debounced (too rapid)")
            return
        }
        lastInstallTriggerTime = now
        InstallViewModelHelper.executeConfirmInstall(
            application = application,
            appScope = appScope,
            trackDialogTarget = trackDialogTarget,
            keepApk = keepApk,
            parseDelegate = parseDelegate,
            obbDelegate = obbDelegate,
            dialogDelegate = dialogDelegate,
            scanDelegate = scanDelegate,
            controllers = controllers,
            installNotifier = installNotifier,
            blacklist = blacklist.value,
            selectedProfileId = _selectedProfileId.value,
            abiOverride = _abiOverride.value,
            onStorageWarning = { showStorageWarning(it) },
            onDismissPending = { dismissPendingInstall() },
            onError = { _installError.value = it },
            onPreSessionFailureSignal = { sha256, pkg ->
                TrustDoctorServiceProvider.reportInstallOutcomeAsync(application, sha256, pkg, success = false)
            },
        )
    }

    // ── OBB Delegates ───────────────────────────────────────────────────────

    fun onObbTreeGranted(uri: Uri?) = obbDelegate.onObbTreeGranted(uri)
    fun obbTreeHintUri(): Uri? = obbDelegate.obbTreeHintUri()
    fun dismissObbCopy() = obbDelegate.dismissObbCopy()
    fun attachObbFile(context: Context, uri: Uri) = obbDelegate.attachObbFile(context, uri)
    fun removeAttachedObb(uri: Uri) = obbDelegate.removeAttachedObb(uri)

    // ── Batch Delegates ─────────────────────────────────────────────────────

    val batchDetailInitialSection: StateFlow<app.pwhs.universalinstaller.presentation.install.components.ApkDetailSection> =
        batchDelegate.batchDetailInitialSection

    fun parseBatch(context: Context, uris: List<Uri>) {
        batchDelegate.parseBatch(context, uris, _mergeSplits.value)
    }

    fun toggleBatchSelection(uri: Uri) = batchDelegate.toggleBatchSelection(uri)
    fun setBatchAllSelected(selected: Boolean) = batchDelegate.setBatchAllSelected(selected)
    fun dismissBatchInstall() = batchDelegate.dismissBatchInstall()
    fun openBatchDetail(
        uri: Uri,
        initialSection: app.pwhs.universalinstaller.presentation.install.components.ApkDetailSection =
            app.pwhs.universalinstaller.presentation.install.components.ApkDetailSection.INFO,
    ) = batchDelegate.openBatchDetail(uri, initialSection)
    fun closeBatchDetail() = batchDelegate.closeBatchDetail()
    fun saveBatchDetail(uri: Uri, newSplitUris: List<Uri>) = batchDelegate.saveBatchDetail(uri, newSplitUris)
    fun scanBatchEntry(context: Context, uri: Uri) = batchDelegate.scanBatchEntry(context, uri)

    fun confirmBatchInstall() {
        scanDelegate.resetScanState()
        batchDelegate.confirmBatchInstall(_selectedProfileId.value)
    }

    fun skipBatchParseAndInstall() {
        scanDelegate.resetScanState()
        batchDelegate.skipBatchParseAndInstall()
    }

    fun skipParseAndInstallSingle() {
        InstallViewModelHelper.executeSkipParseAndInstallSingle(
            application = application,
            viewModelScope = viewModelScope,
            parseDelegate = parseDelegate,
            dialogDelegate = dialogDelegate,
            scanDelegate = scanDelegate,
            controllers = controllers,
        )
    }

    // ── Download & Device Scan Delegates ────────────────────────────────────

    val activeDownloads: StateFlow<List<ActiveDownloadItem>> = scanDelegate.activeDownloads

    fun downloadFromUrl(context: Context, url: String) = scanDelegate.downloadFromUrl(context, url)
    fun pauseDownload(id: String) = scanDelegate.pauseDownload(id)
    fun resumeDownload(context: Context, id: String) = scanDelegate.resumeDownload(context, id)
    fun cancelDownloadItem(id: String) = scanDelegate.cancelDownload(id)
    fun cancelDownload() = scanDelegate.cancelDownload()
    fun dismissDownloadError() = scanDelegate.dismissDownloadError()
    fun startDeviceScan(context: Context) = scanDelegate.startDeviceScan(context)
    fun dismissDeviceScan() = scanDelegate.dismissDeviceScan()
    fun deleteFoundFiles(context: Context, files: List<FoundPackageFile>) = scanDelegate.deleteFoundFiles(context, files)
    fun pickFromScan(context: Context, found: FoundPackageFile) = scanDelegate.pickFromScan(context, found)
    fun pickManyFromScan(context: Context, found: List<FoundPackageFile>) = scanDelegate.pickManyFromScan(context, found)

    // ── Session Controls ────────────────────────────────────────────────────

    fun cancelSession(id: UUID) { viewModelScope.launch { activeController().cancel(id, viewModelScope) } }
    fun dismissSession(id: UUID) { viewModelScope.launch { activeController().dismiss(id) } }

    fun retrySession(id: UUID) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastInstallTriggerTime < INSTALL_TRIGGER_DEBOUNCE_MS) return
        lastInstallTriggerTime = now
        InstallViewModelHelper.executeRetrySession(
            application = application,
            viewModelScope = viewModelScope,
            id = id,
            sessionDataRepository = sessionDataRepository,
            controllers = controllers,
            onParseApk = { uri, splitProvider, name -> parseApkInfo(application, uri, splitProvider, name) },
        )
    }

    fun retryDialogInstall() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastInstallTriggerTime < INSTALL_TRIGGER_DEBOUNCE_MS) return
        lastInstallTriggerTime = now
        InstallViewModelHelper.executeRetryDialogInstall(
            viewModelScope = viewModelScope,
            appScope = appScope,
            dialogDelegate = dialogDelegate,
            parseDelegate = parseDelegate,
            sessionDataRepository = sessionDataRepository,
            controllers = controllers,
        )
    }

    fun unblockPackage(packageName: String) {
        if (packageName.isBlank()) return
        viewModelScope.launch {
            InstallActionDelegate.unblockPackage(application, packageName)
            parseDelegate.updatePendingApkInfo { it.copy(isBlocked = false) }
        }
    }

    suspend fun uninstallConflictingApp(packageName: String): Boolean {
        val removed = controllers.uninstallConflictingApp(packageName, _selectedProfileId.value)
        if (removed) {
            onConflictingAppUninstalled()
        }
        return removed
    }

    fun onConflictingAppUninstalled() {
        val info = parseDelegate.pendingApkInfo.value ?: return
        if (SignatureCheck.isInstalled(application, info.packageName)) return
        parseDelegate.updatePendingApkInfo {
            it.copy(
                installedVersionName = null,
                installedVersionCode = null,
                installedPermissions = emptyList(),
                signatureMismatch = false,
            )
        }
    }

    // ── Watch (Wear OS) ──────────────────────────────────────────────────────

    val watchName: StateFlow<String?> = wearDelegate.watchName
    val isLookingUpWatch: StateFlow<Boolean> = wearDelegate.isLookingUpWatch
    val watchApkScanState: StateFlow<ScanState> = wearDelegate.apkScanState

    fun refreshWatch() = wearDelegate.refreshWatch()
    fun scanApksForWatch(force: Boolean = false) = wearDelegate.scanForApks(force)

    fun sendToWatch(apkUri: Uri? = null, fileName: String? = null) =
        InstallViewModelHelper.sendToWatch(application, apkUri, fileName, parseDelegate, wearDelegate)

    fun confirmSendToWatch() = wearDelegate.confirmSendToWatch()

    fun sendFoundFileToWatch(context: Context, found: FoundPackageFile) =
        InstallViewModelHelper.sendFoundFileToWatch(context, found, wearDelegate)

    fun cancelWatchSend() = wearDelegate.cancelWatchSend()
    fun dismissWatchSend() = wearDelegate.dismissWatchSend()
}
