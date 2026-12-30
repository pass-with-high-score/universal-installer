package app.pwhs.updater.presentation.dialog

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import app.pwhs.core.R
import app.pwhs.core.ui.theme.Spacing
import app.pwhs.updater.worker.PeriodicUpdateCheckWorker

private val INTERVAL_OPTIONS_HOURS = listOf(6L, 12L, 24L, 48L)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UpdateCheckSettingsDialog(
    intervalHours: Long,
    wifiOnly: Boolean,
    notificationsEnabled: Boolean,
    lastSuccessfulCheckAt: Long,
    nextScheduledCheckAt: Long?,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, intervalHours: Long, wifiOnly: Boolean, notificationsEnabled: Boolean) -> Unit,
) {
    val context = LocalContext.current
    var enabled by remember(intervalHours) { mutableStateOf(intervalHours > 0L) }
    var selectedInterval by remember(intervalHours) {
        mutableLongStateOf(
            if (intervalHours > 0L) intervalHours else PeriodicUpdateCheckWorker.DEFAULT_INTERVAL_HOURS
        )
    }
    var wifiOnlyState by remember(wifiOnly) { mutableStateOf(wifiOnly) }
    var notificationsState by remember(notificationsEnabled) { mutableStateOf(notificationsEnabled) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsState = granted
    }

    val neverLabel = stringResource(R.string.updates_settings_never)
    val disabledLabel = stringResource(R.string.updates_settings_disabled)
    val scheduledLabel = stringResource(R.string.updates_settings_scheduled)

    val lastCheckText = remember(lastSuccessfulCheckAt, neverLabel) {
        if (lastSuccessfulCheckAt > 0L) {
            DateUtils.getRelativeTimeSpanString(
                lastSuccessfulCheckAt,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS,
            ).toString()
        } else {
            neverLabel
        }
    }

    val nextCheckText = remember(enabled, nextScheduledCheckAt, disabledLabel, scheduledLabel) {
        when {
            !enabled -> disabledLabel
            nextScheduledCheckAt != null && nextScheduledCheckAt > 0L -> {
                DateUtils.getRelativeTimeSpanString(
                    nextScheduledCheckAt,
                    System.currentTimeMillis(),
                    DateUtils.MINUTE_IN_MILLIS,
                ).toString()
            }
            else -> scheduledLabel
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        icon = {
            Icon(
                imageVector = Icons.Rounded.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.updates_settings_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.M),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusRow(
                            label = stringResource(R.string.updates_settings_last_check),
                            value = lastCheckText,
                        )
                        StatusRow(
                            label = stringResource(R.string.updates_settings_next_check),
                            value = nextCheckText,
                        )
                    }
                }

                SwitchSettingRow(
                    title = stringResource(R.string.updates_settings_enable),
                    subtitle = stringResource(R.string.updates_settings_enable_desc),
                    checked = enabled,
                    enabled = true,
                    onCheckedChange = { enabled = it },
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (enabled) 1f else 0.5f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.updates_settings_interval),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        INTERVAL_OPTIONS_HOURS.forEach { hours ->
                            FilterChip(
                                selected = selectedInterval == hours,
                                onClick = { selectedInterval = hours },
                                enabled = enabled,
                                label = {
                                    Text(stringResource(R.string.updates_settings_interval_hours, hours.toInt()))
                                },
                            )
                        }
                    }
                }

                SwitchSettingRow(
                    title = stringResource(R.string.updates_settings_wifi_only),
                    subtitle = stringResource(R.string.updates_settings_wifi_only_desc),
                    checked = wifiOnlyState,
                    enabled = enabled,
                    onCheckedChange = { wifiOnlyState = it },
                )

                SwitchSettingRow(
                    title = stringResource(R.string.updates_settings_notifications),
                    subtitle = stringResource(R.string.updates_settings_notifications_desc),
                    checked = notificationsState,
                    enabled = enabled,
                    onCheckedChange = { wantEnabled ->
                        if (wantEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                return@SwitchSettingRow
                            }
                        }
                        notificationsState = wantEnabled
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(enabled, selectedInterval, wifiOnlyState, notificationsState) },
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
