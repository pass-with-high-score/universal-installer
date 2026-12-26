package app.pwhs.universalinstaller.presentation.install

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.pwhs.core.util.TransferFormatter
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.ui.theme.UniversalInstallerTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WatchSendDialog(
    state: WatchSendState,
    onDismiss: () -> Unit,
    onCancel: () -> Unit = onDismiss,
    onConfirmSend: () -> Unit = {},
    isMinimized: Boolean = false,
    onMinimize: () -> Unit = {},
) {
    val isInFlight = state is WatchSendState.Sending || state is WatchSendState.CheckingWatch
    if (state is WatchSendState.Idle || (isMinimized && isInFlight)) return

    AlertDialog(
        // Tapping outside or pressing Back while sending minimizes to background instead of cancelling.
        onDismissRequest = { if (isInFlight) onMinimize() else onDismiss() },
        modifier = Modifier.padding(horizontal = 24.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        icon = {
            val isError = state is WatchSendState.NoWatch ||
                state is WatchSendState.Unsupported ||
                state is WatchSendState.Error
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        if (isError) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = state.icon(),
                    contentDescription = null,
                    tint = state.iconTint(),
                    modifier = Modifier.size(28.dp),
                )
            }
        },
        title = {
            Text(
                text = stringResource(state.titleRes()),
                style = MaterialTheme.typography.headlineSmall,
            )
        },
        text = { WatchSendBody(state) },
        confirmButton = {
            when {
                isInFlight ->
                    Button(onClick = onMinimize) {
                        Text(stringResource(R.string.watch_send_background))
                    }

                state is WatchSendState.ConfirmNotWatchApp ->
                    Button(onClick = onConfirmSend) {
                        Text(stringResource(R.string.watch_send_anyway))
                    }

                state.isTerminal() ->
                    Button(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) }
            }
        },
        dismissButton = {
            if (!state.isTerminal()) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WatchSendBody(state: WatchSendState) {
    when (state) {
        is WatchSendState.CheckingWatch -> Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LoadingIndicator(modifier = Modifier.size(32.dp))
            Text(
                text = stringResource(R.string.watch_send_connecting),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        is WatchSendState.Sending -> {
            val context = LocalContext.current
            val animatedProgress by animateFloatAsState(
                targetValue = state.progress.coerceIn(0f, 1f),
                animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
                label = "watchDialogProgress",
            )
            val percent = (state.progress * 100).toInt().coerceIn(0, 100)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = stringResource(R.string.watch_send_channel_name),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (state.fileName.isNotBlank()) {
                            Text(
                                text = state.fileName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                LinearWavyProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.totalBytes > 0) {
                        Text(
                            text = "${Formatter.formatShortFileSize(context, state.bytesSent)} / ${Formatter.formatShortFileSize(context, state.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val speedStr = TransferFormatter.formatSpeed(state.speedBytesPerSec)
                    val etaStr = TransferFormatter.formatEta(context, state.etaSeconds)
                    val statsText = listOfNotNull(
                        speedStr.takeIf { it.isNotEmpty() },
                        etaStr,
                    ).joinToString(" • ")
                    if (statsText.isNotEmpty()) {
                        Text(
                            text = statsText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        else -> Text(
            text = state.message(),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun WatchSendState.message(): String = when (this) {
    is WatchSendState.Success -> stringResource(R.string.watch_send_success_msg)
    is WatchSendState.ConfirmNotWatchApp ->
        stringResource(R.string.watch_send_not_watch_app_msg, fileName)
    is WatchSendState.NoWatch -> stringResource(R.string.watch_send_no_watch_msg)
    is WatchSendState.Unsupported -> reason
    is WatchSendState.Error -> message
    else -> ""
}

private fun WatchSendState.titleRes(): Int = when (this) {
    is WatchSendState.Success -> R.string.watch_send_success_title
    is WatchSendState.ConfirmNotWatchApp -> R.string.watch_send_not_watch_app_title
    is WatchSendState.NoWatch -> R.string.watch_send_no_watch_title
    is WatchSendState.Unsupported -> R.string.watch_send_unsupported_title
    is WatchSendState.Error -> R.string.watch_send_error_title
    else -> R.string.watch_send_title
}

private fun WatchSendState.icon(): ImageVector = when (this) {
    is WatchSendState.Success -> Icons.Rounded.CheckCircle
    is WatchSendState.ConfirmNotWatchApp -> Icons.AutoMirrored.Rounded.HelpOutline
    is WatchSendState.Unsupported, is WatchSendState.Error -> Icons.Rounded.ErrorOutline
    else -> Icons.Rounded.Watch
}

@Composable
private fun WatchSendState.iconTint(): Color = when (this) {
    is WatchSendState.NoWatch, is WatchSendState.Unsupported, is WatchSendState.Error ->
        MaterialTheme.colorScheme.error

    else -> MaterialTheme.colorScheme.primary
}

private fun WatchSendState.isTerminal(): Boolean = when (this) {
    is WatchSendState.CheckingWatch,
    is WatchSendState.Sending,
    is WatchSendState.ConfirmNotWatchApp -> false

    else -> true
}

@Preview
@Composable
private fun WatchSendDialogCheckingPreview() {
    UniversalInstallerTheme { WatchSendDialog(WatchSendState.CheckingWatch, onDismiss = {}) }
}

@Preview
@Composable
private fun WatchSendDialogSendingPreview() {
    UniversalInstallerTheme {
        WatchSendDialog(
            WatchSendState.Sending(
                progress = 0.42f,
                bytesSent = 10_500_000L,
                totalBytes = 25_000_000L,
                speedBytesPerSec = 150_000L,
                etaSeconds = 97L,
            ),
            onDismiss = {}
        )
    }
}

@Preview
@Composable
private fun WatchSendDialogSuccessPreview() {
    UniversalInstallerTheme { WatchSendDialog(WatchSendState.Success, onDismiss = {}) }
}

@Preview
@Composable
private fun WatchSendDialogNoWatchPreview() {
    UniversalInstallerTheme { WatchSendDialog(WatchSendState.NoWatch, onDismiss = {}) }
}

@Preview
@Composable
private fun WatchSendDialogUnsupportedPreview() {
    UniversalInstallerTheme {
        WatchSendDialog(WatchSendState.Unsupported("This is a set of separate split APKs."), onDismiss = {})
    }
}

@Preview
@Composable
private fun WatchSendDialogConfirmNotWatchAppPreview() {
    UniversalInstallerTheme {
        WatchSendDialog(
            state = WatchSendState.ConfirmNotWatchApp(Uri.EMPTY, "Instagram.apk"),
            onDismiss = {},
        )
    }
}

@Preview
@Composable
private fun WatchSendDialogErrorPreview() {
    UniversalInstallerTheme { WatchSendDialog(WatchSendState.Error("Transfer failed"), onDismiss = {}) }
}
