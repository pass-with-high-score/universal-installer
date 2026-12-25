package app.pwhs.universalinstaller.presentation.install.util

import android.app.Application
import android.content.Context
import android.net.Uri
import android.widget.Toast
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.util.StorageUtil
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.repository.SessionDataRepository
import app.pwhs.universalinstaller.presentation.install.DialogTarget
import app.pwhs.universalinstaller.presentation.install.FoundPackageFile
import app.pwhs.universalinstaller.presentation.install.InstallProgressNotifier
import app.pwhs.universalinstaller.presentation.install.InstallUiState
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import app.pwhs.universalinstaller.presentation.sync.SyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.solrudev.ackpine.splits.SplitPackage
import java.io.File
import java.util.UUID

internal object InstallViewModelHelper {

    fun buildUiStateFlow(
        application: Application,
        viewModelScope: CoroutineScope,
        sessionDataRepository: SessionDataRepository,
        parseDelegate: InstallParseDelegate,
        scanDelegate: InstallScanDelegate,
        obbDelegate: InstallObbDelegate,
        batchDelegate: InstallBatchDelegate,
        dialogDelegate: InstallDialogDelegate,
        wearDelegate: InstallWearDelegate,
        mergeSplits: Flow<Boolean>,
        selectedProfileId: Flow<String?>,
        abiOverride: Flow<String?>,
        controllers: InstallControllerHolder,
    ): StateFlow<InstallUiState> = combine(
        listOf(
            sessionDataRepository.sessions,
            sessionDataRepository.sessionsProgress,
            parseDelegate.isLoading,
            parseDelegate.pendingApkInfo,
            scanDelegate.downloadState,
            scanDelegate.scanState,
            obbDelegate.obbCopyState,
            obbDelegate.attachedObbFiles,
            batchDelegate.batchState,
            dialogDelegate.dialogStage,
            mergeSplits,
            application.dataStore.data.map { it[PreferencesKeys.INSTALLER_PROFILES] },
            application.dataStore.data.map { it[PreferencesKeys.APP_PROFILE_MAPPING] },
            SyncManager.state,
            selectedProfileId,
            application.dataStore.data.map { it[PreferencesKeys.SHIZUKU_ALL_USERS] ?: false },
            application.dataStore.data.map { it[PreferencesKeys.INSTALL_USER_ID] },
            parseDelegate.isApk,
            batchDelegate.batchDetailUri,
            dialogDelegate.downloadProgress,
            wearDelegate.sendState,
            abiOverride,
        )
    ) { flows ->
        InstallUiStateBuilder.build(flows)
    }
        .onStart { controllers.activeController().restoreSessionsFromSavedState(viewModelScope) }
        .stateIn(viewModelScope, SharingStarted.Lazily, InstallUiState())

    fun sendToWatch(
        application: Application,
        apkUri: Uri?,
        fileName: String?,
        parseDelegate: InstallParseDelegate,
        wearDelegate: InstallWearDelegate,
    ) {
        val fallbackName = "${parseDelegate.pendingApkInfo.value?.appName ?: "app"}.apk"
        if (apkUri != null) {
            wearDelegate.sendToWatch(apkUri, fileName ?: fallbackName, null)
            return
        }
        val originalUri = parseDelegate.pendingOriginalUri
        val splitUris = parseDelegate.pendingApkUris.orEmpty()
        val name = fileName ?: parseDelegate.pendingFileName ?: fallbackName
        if (originalUri == null && splitUris.size > 1) {
            wearDelegate.reportUnsupported(application.getString(R.string.watch_send_unsupported_splits))
            return
        }
        val uri = originalUri ?: splitUris.firstOrNull() ?: return
        wearDelegate.sendToWatch(uri, name, parseDelegate.pendingApkInfo.value?.isWearOsSupported)
    }

    fun sendFoundFileToWatch(context: Context, found: FoundPackageFile, wearDelegate: InstallWearDelegate) {
        val file = File(found.path)
        if (!file.exists()) return
        val uri = InstallScanHelper.resolveUriForFile(context, file)
        wearDelegate.sendToWatch(uri, found.name, found.isWearOsSupported)
    }

    fun executeRetryDialogInstall(
        viewModelScope: CoroutineScope,
        appScope: CoroutineScope,
        dialogDelegate: InstallDialogDelegate,
        parseDelegate: InstallParseDelegate,
        sessionDataRepository: SessionDataRepository,
        controllers: InstallControllerHolder,
    ) {
        val target = dialogDelegate.dialogTarget.value
        if (target != null) {
            viewModelScope.launch { controllers.activeController().cancel(target.sessionId, appScope) }
            sessionDataRepository.removeSessionData(target.sessionId)
        }
        dialogDelegate.clearTarget()
        parseDelegate.restoreLastParsedIfEmpty()
        dialogDelegate.markRetry()
        dialogDelegate.showPrepare()
    }

    fun executeConfirmInstall(
        application: Application,
        appScope: CoroutineScope,
        trackDialogTarget: Boolean,
        keepApk: Boolean,
        parseDelegate: InstallParseDelegate,
        obbDelegate: InstallObbDelegate,
        dialogDelegate: InstallDialogDelegate,
        scanDelegate: InstallScanDelegate,
        controllers: InstallControllerHolder,
        installNotifier: InstallProgressNotifier,
        blacklist: Set<String>,
        selectedProfileId: String?,
        abiOverride: String?,
        onStorageWarning: (Long) -> Unit,
        onDismissPending: () -> Unit,
        onError: (String?) -> Unit,
        onPreSessionFailureSignal: ((String, String) -> Unit)? = null,
    ) {
        scanDelegate.resetScanState()
        val apkInfo = parseDelegate.pendingApkInfo.value
        val uris = if (apkInfo != null && apkInfo.splitEntries.isNotEmpty()) {
            apkInfo.splitEntries.filter { it.selected }.map { it.uri }
        } else {
            parseDelegate.pendingApkUris
        }
        if (uris.isNullOrEmpty()) {
            Toast.makeText(
                application,
                application.getString(R.string.install_no_splits_error),
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val blockedPackage = apkInfo?.packageName.orEmpty()
        if (blockedPackage.isNotBlank() && blockedPackage in blacklist) {
            val msg = application.getString(R.string.install_blocked_by_blacklist, blockedPackage)
            Toast.makeText(application, msg, Toast.LENGTH_LONG).show()
            onError(msg)
            return
        }
        val apkSize = apkInfo?.fileSizeBytes ?: 0L
        if (!StorageUtil.hasSufficientStorage(apkSize, application)) {
            onStorageWarning(apkSize)
            return
        }
        val fn = parseDelegate.pendingFileName ?: return
        val originalUri = parseDelegate.pendingOriginalUri
        val obbEntries = obbDelegate.pendingObbEntries
        val attachedObbs = obbDelegate.attachedObbFiles.value
        parseDelegate.stashCurrentParsed()
        dialogDelegate.resetRetry()
        onError(null)

        appScope.launch {
            InstallExecutionCoordinator.executeSingleInstall(
                application = application,
                scope = appScope,
                appScope = appScope,
                trackDialogTarget = trackDialogTarget,
                keepApk = keepApk,
                apkInfo = apkInfo,
                fileName = fn,
                originalUri = originalUri,
                uris = uris,
                obbEntries = obbEntries,
                attachedObbs = attachedObbs,
                currentProfileId = selectedProfileId,
                abiOverride = abiOverride,
                rootController = controllers.rootController,
                backendFactory = controllers.backendFactory,
                manualController = controllers.manualController,
                resolveActiveController = { controllers.activeController(it) },
                onDialogTargetCreated = { dialogDelegate.setTarget(it) },
                onCopyObbs = { src, obbs, attached, pkg, name ->
                    obbDelegate.copyObbFiles(src, obbs, attached, pkg, name)
                },
                onSessionTracked = { id, pkg, app, icon ->
                    installNotifier.track(id, pkg, app, icon)
                },
                onStarted = {
                    if (!trackDialogTarget) {
                        onDismissPending()
                    }
                },
                onAbort = {
                    dialogDelegate.backToPrepare()
                },
                onFailed = { error ->
                    if (apkInfo != null && apkInfo.sha256.isNotBlank() && apkInfo.packageName.isNotBlank()) {
                        onPreSessionFailureSignal?.invoke(apkInfo.sha256, apkInfo.packageName)
                    }
                    if (trackDialogTarget) {
                        dialogDelegate.installFailed(error)
                    } else {
                        onError(error)
                    }
                },
            )
        }
    }

    fun executeSkipParseAndInstallSingle(
        application: Application,
        viewModelScope: CoroutineScope,
        parseDelegate: InstallParseDelegate,
        dialogDelegate: InstallDialogDelegate,
        scanDelegate: InstallScanDelegate,
        controllers: InstallControllerHolder,
    ) {
        scanDelegate.resetScanState()
        parseDelegate.stopParsing()
        val uri = parseDelegate.pendingOriginalUri ?: return
        val fileName = parseDelegate.pendingFileName ?: uri.lastPathSegment ?: "Unknown"
        dialogDelegate.startInstalling()
        viewModelScope.launch {
            val deleteAfterInstall = InstallSessionManager.readDeleteApkPref(application)
            val newTarget = DialogTarget(
                sessionId = UUID.randomUUID(),
                packageName = "",
                appName = fileName,
                iconPath = null,
                apkUri = uri,
                deleteAfterInstall = deleteAfterInstall,
            )
            dialogDelegate.setTarget(newTarget)
            InstallExecutionCoordinator.executeSkipSingle(
                application = application,
                scope = viewModelScope,
                uri = uri,
                fileName = fileName,
                sessionId = newTarget.sessionId,
                resolveActiveController = { controllers.activeController() },
                onSuccess = {
                    dialogDelegate.installSuccess()
                    dialogDelegate.clearTarget()
                },
            )
        }
    }

    fun executeRetrySession(
        application: Application,
        viewModelScope: CoroutineScope,
        id: UUID,
        sessionDataRepository: SessionDataRepository,
        controllers: InstallControllerHolder,
        onParseApk: (android.net.Uri, SplitPackage.Provider, String) -> Unit,
    ) {
        val session = sessionDataRepository.sessions.value.find { it.id == id }
        val uri = session?.originalUri ?: session?.uris?.firstOrNull()
        if (session != null && uri != null) {
            sessionDataRepository.removeSessionData(id)
            viewModelScope.launch {
                val ext = session.name.substringAfterLast('.', "").lowercase()
                val splitProvider = InstallApkSplitsHelper.buildSplitProvider(application, uri, ext)
                onParseApk(uri, splitProvider, session.name)
            }
            return
        }
        viewModelScope.launch {
            controllers.activeController().retry(id, viewModelScope, application)
        }
    }
}
