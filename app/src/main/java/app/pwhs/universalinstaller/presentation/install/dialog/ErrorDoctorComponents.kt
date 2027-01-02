package app.pwhs.universalinstaller.presentation.install.dialog

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import app.pwhs.core.billing.BillingManager
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.intel.DiagnoseRequest
import app.pwhs.core.network.intel.DiagnoseResponse
import app.pwhs.core.network.intel.DoctorAction
import app.pwhs.core.util.DeviceCompat
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.data.remote.TrustDoctorServiceProvider
import app.pwhs.universalinstaller.presentation.install.InstallErrorClassifier
import app.pwhs.universalinstaller.presentation.pro.UpgradeProBottomSheet
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/** Resolves the installer backend currently configured by the user for the Doctor request. */
internal suspend fun resolveInstallerModeName(context: Context): String {
    val prefs = runCatching { context.dataStore.data.first() }.getOrNull() ?: return "DEFAULT"
    return when {
        prefs[PreferencesKeys.USE_SHIZUKU] == true -> "SHIZUKU"
        prefs[PreferencesKeys.USE_ROOT] == true -> "ROOT"
        prefs[PreferencesKeys.USE_DHIZUKU] == true -> "DHIZUKU"
        prefs[PreferencesKeys.USE_CUSTOM_AUTHORIZER] == true -> "CUSTOM"
        prefs[PreferencesKeys.USE_MICROG] == true -> "MICROG"
        else -> "DEFAULT"
    }
}

private sealed interface DoctorState {
    data object Loading : DoctorState
    data class Ready(val response: DiagnoseResponse) : DoctorState
    data object Unavailable : DoctorState
}

/**
 * Smart Error Doctor card. Calls the backend diagnosis and shows the result above the
 * offline [app.pwhs.universalinstaller.presentation.install.InstallErrorHelper] content.
 * Renders nothing when the backend is offline / returns 404, keeping the offline UI as fallback.
 */
@Composable
internal fun SmartErrorDoctorCard(
    errorMessage: String,
    packageName: String,
    isUpdate: Boolean?,
    certMismatch: Boolean?,
    onRetryInstall: (() -> Unit)?,
    onStripIncompatibleSplits: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    billingManager: BillingManager = koinInject(),
) {
    val context = LocalContext.current
    var state by remember(errorMessage) { mutableStateOf<DoctorState>(DoctorState.Loading) }
    val proFlow = remember(context) { TrustDoctorServiceProvider.observeHasProOrTrialAccess(context) }
    val hasLocalPro by proFlow.collectAsState(initial = false)
    val billingPro by billingManager.isProUser.collectAsState()
    val isBillingAvailable by billingManager.isBillingAvailable.collectAsState()
    val isProOrTrial = hasLocalPro || billingPro
    var showPaywall by remember { mutableStateOf(false) }

    LaunchedEffect(errorMessage) {
        if (errorMessage.isBlank()) {
            state = DoctorState.Unavailable
            return@LaunchedEffect
        }
        state = DoctorState.Loading
        val request = DiagnoseRequest(
            errorCode = InstallErrorClassifier.extractErrorCodeFromMessage(errorMessage),
            rawMessage = errorMessage.take(1000),
            romFamily = InstallErrorClassifier.detectRomFamily(),
            installerMode = resolveInstallerModeName(context),
            isUpdate = isUpdate ?: false,
            certMismatch = certMismatch ?: false,
        )
        state = TrustDoctorServiceProvider.doctorRadarService(context).diagnose(request).fold(
            onSuccess = { resp ->
                if (resp.title.isBlank() && resp.plainExplanation.isBlank()) DoctorState.Unavailable
                else DoctorState.Ready(resp)
            },
            onFailure = { DoctorState.Unavailable },
        )
    }

    when (val s = state) {
        DoctorState.Unavailable -> Unit
        DoctorState.Loading -> DoctorSurface(modifier) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(
                        R.string.error_doctor_diagnosing,
                        android.os.Build.MANUFACTURER.orEmpty(),
                        InstallErrorClassifier.detectRomFamily(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        is DoctorState.Ready -> {
            val resp = s.response
            val remediation = resp.proRemediation
            DoctorSurface(modifier) {
                DoctorHeader(resp)
                if (remediation != null) {
                    if (remediation.steps.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.error_doctor_steps_header),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        remediation.steps.forEachIndexed { idx, step ->
                            Text(
                                text = "${idx + 1}. $step",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                    val fixLabel = oneTapLabelRes(remediation.recommendedAction)
                    val canRun = remediation.recommendedAction != DoctorAction.STRIP_INCOMPATIBLE_ABI_SPLITS ||
                        onStripIncompatibleSplits != null
                    if (fixLabel != null && canRun) {
                        val scope = rememberCoroutineScope()
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    executeDoctorAction(
                                        context = context,
                                        action = remediation.recommendedAction,
                                        packageName = packageName,
                                        onRetryInstall = onRetryInstall,
                                        onStripIncompatibleSplits = onStripIncompatibleSplits,
                                        onDismiss = onDismiss,
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(fixLabel), fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else if (!isProOrTrial && isBillingAvailable) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { showPaywall = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.error_doctor_pro_teaser_title),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.error_doctor_pro_teaser_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPaywall) {
        UpgradeProBottomSheet(
            billingManager = billingManager,
            onDismissRequest = { showPaywall = false },
            source = "error_doctor_one_tap_fix",
        )
    }
}

@Composable
private fun DoctorSurface(modifier: Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) { content() }
    }
}

@Composable
private fun DoctorHeader(resp: DiagnoseResponse) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = Icons.Rounded.MedicalServices,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = resp.title.ifBlank { stringResource(R.string.error_doctor_card_title) },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (resp.plainExplanation.isNotBlank()) {
                Text(
                    text = resp.plainExplanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (resp.communityOccurrencePct > 0) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                R.string.error_doctor_occurrence_badge,
                                resp.communityOccurrencePct,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}

private fun oneTapLabelRes(action: DoctorAction): Int? = when (action) {
    DoctorAction.NONE -> null
    DoctorAction.OPEN_DEVELOPER_OPTIONS -> R.string.error_doctor_one_tap_open_dev_options
    DoctorAction.OPEN_PLAY_PROTECT_SETTINGS -> R.string.error_doctor_one_tap_open_play_protect
    DoctorAction.ENABLE_SHIZUKU_BYPASS_LOW_TARGET_SDK -> R.string.error_doctor_one_tap_bypass_low_sdk
    DoctorAction.RETRY_WITH_DOWNGRADE_FLAG -> R.string.error_doctor_one_tap_allow_downgrade
    DoctorAction.UNINSTALL_KEEP_DATA_AND_RETRY -> R.string.error_doctor_one_tap_uninstall_keep_data
    DoctorAction.SWITCH_TO_DEFAULT_INSTALLER -> R.string.error_doctor_one_tap_switch_default
    DoctorAction.STRIP_INCOMPATIBLE_ABI_SPLITS -> R.string.error_doctor_one_tap_strip_abi
}

private fun toast(context: Context, resId: Int) =
    Toast.makeText(context, context.getString(resId), Toast.LENGTH_LONG).show()

private fun startSafely(context: Context, intent: Intent): Boolean =
    runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess

internal suspend fun executeDoctorAction(
    context: Context,
    action: DoctorAction,
    packageName: String,
    onRetryInstall: (() -> Unit)?,
    onStripIncompatibleSplits: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    when (action) {
        DoctorAction.NONE -> Unit
        DoctorAction.OPEN_DEVELOPER_OPTIONS -> {
            val intent = DeviceCompat.developerOptionsIntent(context)
            if (intent == null || !startSafely(context, intent)) {
                toast(context, R.string.error_doctor_dev_options_fallback_toast)
                startSafely(context, Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
            }
        }

        DoctorAction.OPEN_PLAY_PROTECT_SETTINGS -> {
            // Play Protect lives under Security settings (Google Play services > Play Protect).
            val opened = startSafely(context, Intent(Settings.ACTION_SECURITY_SETTINGS))
            if (!opened) startSafely(context, Intent(Settings.ACTION_SETTINGS))
        }

        DoctorAction.ENABLE_SHIZUKU_BYPASS_LOW_TARGET_SDK -> {
            context.dataStore.edit { it[PreferencesKeys.SHIZUKU_BYPASS_LOW_TARGET_SDK] = true }
            toast(context, R.string.error_doctor_action_applied_toast)
        }

        DoctorAction.RETRY_WITH_DOWNGRADE_FLAG -> {
            context.dataStore.edit {
                it[PreferencesKeys.SHIZUKU_REQUEST_DOWNGRADE] = true
                it[PreferencesKeys.ROOT_REQUEST_DOWNGRADE] = true
                it[PreferencesKeys.DHIZUKU_REQUEST_DOWNGRADE] = true
            }
            toast(context, R.string.error_doctor_action_applied_toast)
            onRetryInstall?.invoke()
        }

        DoctorAction.UNINSTALL_KEEP_DATA_AND_RETRY -> {
            context.dataStore.edit { it[PreferencesKeys.SHIZUKU_UNINSTALL_KEEP_DATA] = true }
            if (packageName.isNotBlank()) {
                toast(context, R.string.error_doctor_uninstall_manual_toast)
                startSafely(context, Intent(Intent.ACTION_DELETE, Uri.parse("package:$packageName")))
            }
            onDismiss()
        }

        DoctorAction.SWITCH_TO_DEFAULT_INSTALLER -> {
            context.dataStore.edit {
                it[PreferencesKeys.USE_SHIZUKU] = false
                it[PreferencesKeys.USE_ROOT] = false
                it[PreferencesKeys.USE_DHIZUKU] = false
                it[PreferencesKeys.USE_CUSTOM_AUTHORIZER] = false
                it[PreferencesKeys.USE_MICROG] = false
            }
            toast(context, R.string.error_doctor_action_applied_toast)
            onRetryInstall?.invoke()
        }

        DoctorAction.STRIP_INCOMPATIBLE_ABI_SPLITS -> onStripIncompatibleSplits?.invoke()
    }
}
