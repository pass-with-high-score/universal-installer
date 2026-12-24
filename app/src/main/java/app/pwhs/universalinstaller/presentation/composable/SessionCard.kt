package app.pwhs.universalinstaller.presentation.composable

import android.content.ClipData
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SupportAgent
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.pwhs.core.data.local.dataStore
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import android.graphics.BitmapFactory
import app.pwhs.universalinstaller.domain.model.SessionData
import app.pwhs.universalinstaller.domain.model.SessionProgress
import app.pwhs.universalinstaller.presentation.install.DialogTarget
import app.pwhs.universalinstaller.presentation.install.dialog.InstallSupportBottomSheet
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun SessionCard(
    modifier: Modifier = Modifier,
    sessionData: SessionData,
    sessionProgress: SessionProgress?,
    onCancel: () -> Unit,
    onRetry: () -> Unit = {},
    /** Clear a failed session from the list. Without this a failed install had Retry and no way
     *  out at all — the card stayed for good (issue #93). */
    onDismiss: () -> Unit = {},
    onOpenShizuku: (() -> Unit)? = null,
    onFallbackInstall: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copiedToast = stringResource(R.string.dialog_failed_copied)
    var showSupportSheet by remember { mutableStateOf(false) }
    val prefs by context.dataStore.data.collectAsState(initial = null)
    val isUsingSystemInstaller = prefs?.let {
        it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_SHIZUKU] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_ROOT] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_DHIZUKU] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_CUSTOM_AUTHORIZER] != true &&
            it[app.pwhs.universalinstaller.presentation.setting.PreferencesKeys.USE_MICROG] != true
    } ?: true
    val effectiveFallbackInstall = onFallbackInstall?.takeIf { !isUsingSystemInstaller }
    val errorText = sessionData.error.resolve(context)
    val hasError = errorText.isNotEmpty()
    val stalledText = sessionData.stalledWarning.resolve(context)
    val progress = sessionProgress?.let {
        if (it.progressMax > 0) it.currentProgress.toFloat() / it.progressMax.toFloat()
        else 0f
    } ?: 0f
    val isComplete = progress >= 1f && !hasError
    val isStalled = !hasError && !isComplete && stalledText.isNotBlank()

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "sessionProgress"
    )

    val containerColor by animateColorAsState(
        targetValue = when {
            isComplete -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "cardColor"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            hasError -> MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
            isComplete -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "cardBorderColor"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = BorderStroke(1.dp, borderColor),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = if (hasError) 8.dp else 16.dp,
            )
        ) {
            // Header row: icon + name + action button (non-error)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AppIcon(sessionData, hasError, isComplete)

                Column(modifier = Modifier.weight(1f)) {
                    val displayName = sessionData.appName.ifEmpty { sessionData.name }
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (sessionData.appName.isNotEmpty()) {
                        Text(
                            text = sessionData.name,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!hasError) {
                        Text(
                            text = if (isComplete) stringResource(R.string.session_installed_success)
                            else stringResource(R.string.session_installing_progress, (progress * 100).toInt()),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isComplete) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                // Cancel button (only when installing)
                if (!hasError && sessionData.isCancellable && !isComplete) {
                    FilledTonalButton(onClick = onCancel) {
                        Icon(
                            imageVector = Icons.Rounded.Cancel,
                            contentDescription = stringResource(R.string.cancel),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Error section — highlighted box + actions + Need help?
            if (hasError) {
                val parts = errorText.split("\n", limit = 2)
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 40.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = parts[0],
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                            )
                            if (parts.size > 1 && parts[1].isNotBlank()) {
                                Text(
                                    text = parts[1],
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val clip = ClipData.newPlainText("install-error", errorText)
                                    clipboard.setClipEntry(ClipEntry(clip))
                                    Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(2.dp)
                                .size(34.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = stringResource(R.string.dialog_failed_copy_error),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                if (onOpenShizuku != null && app.pwhs.universalinstaller.presentation.install.InstallErrorHelper.shouldSuggestShizuku(errorText)) {
                    Spacer(Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = onOpenShizuku,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.install_error_suggest_shizuku_action),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                if (effectiveFallbackInstall != null) {
                    Spacer(Modifier.height(8.dp))
                    FilledTonalButton(
                        onClick = effectiveFallbackInstall,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.dialog_failed_fallback_install, "Install via System Installer"),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        ),
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.session_dismiss),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.session_retry),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TextButton(onClick = { showSupportSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.SupportAgent,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.dialog_failed_get_support),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            // Progress bar
            if (!isComplete && !hasError && progress > 0f) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(MaterialTheme.shapes.extraSmall),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                )
            } else if (!isComplete && !hasError) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(MaterialTheme.shapes.extraSmall),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                )
            }
            if (isStalled) {
                Spacer(Modifier.height(12.dp))
                SessionStalledBanner(
                    warningText = stalledText,
                    onDismiss = onDismiss,
                    onRetry = onRetry,
                    onOpenSettings = onOpenShizuku,
                    onOpenSecuritySettings = { openDeviceSecuritySettings(context) },
                )
            }
        }
    }

    if (showSupportSheet) {
        InstallSupportBottomSheet(
            target = DialogTarget(
                sessionId = sessionData.id,
                appName = sessionData.appName.ifBlank { sessionData.name },
                packageName = sessionData.packageName,
                iconPath = sessionData.iconPath,
                apkUri = sessionData.originalUri ?: sessionData.uris.firstOrNull(),
            ),
            errorMessage = errorText,
            onDismiss = { showSupportSheet = false },
            onRetryInstall = {
                showSupportSheet = false
                onRetry()
            },
        )
    }
}

@Composable
private fun AppIcon(
    sessionData: SessionData,
    hasError: Boolean,
    isComplete: Boolean,
) {
    val iconBitmap = sessionData.iconPath?.let { path ->
        try {
            val file = File(path)
            if (file.exists()) BitmapFactory.decodeFile(path)?.asImageBitmap() else null
        } catch (_: Exception) { null }
    }

    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap,
            contentDescription = sessionData.appName,
            modifier = Modifier
                .size(40.dp)
                .clip(MaterialTheme.shapes.medium),
        )
    } else {
        Icon(
            imageVector = when {
                hasError -> Icons.Rounded.Error
                isComplete -> Icons.Rounded.CheckCircle
                else -> Icons.AutoMirrored.Rounded.InsertDriveFile
            },
            contentDescription = null,
            tint = when {
                hasError -> MaterialTheme.colorScheme.error
                isComplete -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.size(40.dp)
        )
    }
}
