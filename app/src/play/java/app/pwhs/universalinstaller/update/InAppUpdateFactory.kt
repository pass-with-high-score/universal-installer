package app.pwhs.universalinstaller.update

import android.app.Activity
import android.content.Context
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.VirusTotalKeyManager
import app.pwhs.core.telemetry.AnalyticsHelper
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import kotlin.coroutines.resume

fun createInAppUpdateManager(context: Context): InAppUpdateManager =
    PlayInAppUpdateManager(context.applicationContext)

private class PlayInAppUpdateManager(
    private val appContext: Context,
) : InAppUpdateManager {

    private val playManager = AppUpdateManagerFactory.create(appContext)
    private val _state = MutableStateFlow(InAppUpdateState.Idle)
    override val state: StateFlow<InAppUpdateState> = _state.asStateFlow()

    @Volatile
    private var activeDecision: InAppUpdateDecision = InAppUpdateDecision.NONE

    private val installStateListener = InstallStateUpdatedListener { installState ->
        when (installState.installStatus()) {
            InstallStatus.DOWNLOADING,
            InstallStatus.PENDING -> _state.value = InAppUpdateState.Downloading
            InstallStatus.DOWNLOADED -> {
                _state.value = InAppUpdateState.Downloaded
                AnalyticsHelper.logInAppUpdateAction("downloaded", activeDecision.name.lowercase())
            }
            InstallStatus.INSTALLED,
            InstallStatus.CANCELED,
            InstallStatus.FAILED -> _state.value = InAppUpdateState.Idle
            else -> Unit
        }
    }

    init {
        playManager.registerListener(installStateListener)
    }

    override suspend fun checkForUpdate(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        VirusTotalKeyManager.ensureRemoteConfigFetched()
        if (!VirusTotalKeyManager.isInAppUpdateEnabled()) return

        val info = requestUpdateInfo() ?: return
        if (info.installStatus() == InstallStatus.DOWNLOADED) {
            _state.value = InAppUpdateState.Downloaded
            return
        }
        if (info.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return

        val lastDismissedAt = runCatching {
            appContext.dataStore.data.first()[PreferencesKeys.IN_APP_UPDATE_LAST_DISMISSED_AT] ?: 0L
        }.getOrDefault(0L)

        val decision = InAppUpdatePolicy.decide(
            enabled = VirusTotalKeyManager.isInAppUpdateEnabled(),
            configuredMode = VirusTotalKeyManager.getInAppUpdateMode(),
            updatePriority = info.updatePriority(),
            stalenessDays = info.clientVersionStalenessDays(),
            minStalenessDaysForImmediate = VirusTotalKeyManager.getInAppUpdateMinStalenessDaysImmediate(),
            flexibleAllowed = info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE),
            immediateAllowed = info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE),
            lastDismissedAtMs = lastDismissedAt,
            cooldownDays = VirusTotalKeyManager.getInAppUpdateCooldownDays(),
            nowMs = System.currentTimeMillis(),
        )
        if (decision == InAppUpdateDecision.NONE) return

        val updateType = if (decision == InAppUpdateDecision.IMMEDIATE) {
            AppUpdateType.IMMEDIATE
        } else {
            AppUpdateType.FLEXIBLE
        }

        activeDecision = decision
        AnalyticsHelper.logInAppUpdateAction("prompt_shown", decision.name.lowercase())
        runCatching {
            playManager.startUpdateFlowForResult(
                info,
                launcher,
                AppUpdateOptions.newBuilder(updateType).build(),
            )
        }.onFailure {
            Timber.w(it, "PlayInAppUpdateManager: failed to start update flow")
            activeDecision = InAppUpdateDecision.NONE
        }
    }

    override fun onResume(launcher: ActivityResultLauncher<IntentSenderRequest>) {
        playManager.appUpdateInfo.addOnSuccessListener { info ->
            when {
                info.installStatus() == InstallStatus.DOWNLOADED -> {
                    _state.value = InAppUpdateState.Downloaded
                }
                info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS -> {
                    activeDecision = InAppUpdateDecision.IMMEDIATE
                    runCatching {
                        playManager.startUpdateFlowForResult(
                            info,
                            launcher,
                            AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build(),
                        )
                    }.onFailure {
                        Timber.w(it, "PlayInAppUpdateManager: failed to resume immediate update")
                    }
                }
            }
        }
    }

    override suspend fun onActivityResult(resultCode: Int) {
        val mode = activeDecision.name.lowercase()
        when (resultCode) {
            Activity.RESULT_OK -> {
                AnalyticsHelper.logInAppUpdateAction("accepted", mode)
            }
            Activity.RESULT_CANCELED -> {
                AnalyticsHelper.logInAppUpdateAction("dismissed", mode)
                if (activeDecision == InAppUpdateDecision.FLEXIBLE) {
                    runCatching {
                        appContext.dataStore.edit {
                            it[PreferencesKeys.IN_APP_UPDATE_LAST_DISMISSED_AT] = System.currentTimeMillis()
                        }
                    }.onFailure { Timber.w(it, "PlayInAppUpdateManager: failed to save dismissal timestamp") }
                }
            }
            else -> {
                AnalyticsHelper.logInAppUpdateAction("failed", mode)
            }
        }
    }

    override fun completeUpdate() {
        AnalyticsHelper.logInAppUpdateAction("restart_clicked", activeDecision.name.lowercase())
        runCatching { playManager.completeUpdate() }
            .onFailure { Timber.w(it, "PlayInAppUpdateManager: completeUpdate failed") }
    }

    override fun dismissDownloadedPrompt() {
        _state.value = InAppUpdateState.Idle
    }

    override fun dispose() {
        runCatching { playManager.unregisterListener(installStateListener) }
    }

    private suspend fun requestUpdateInfo() = suspendCancellableCoroutine { cont ->
        playManager.appUpdateInfo
            .addOnSuccessListener { info ->
                if (cont.isActive) cont.resume(info)
            }
            .addOnFailureListener { error ->
                Timber.d(error, "PlayInAppUpdateManager: appUpdateInfo unavailable")
                if (cont.isActive) cont.resume(null)
            }
    }
}
