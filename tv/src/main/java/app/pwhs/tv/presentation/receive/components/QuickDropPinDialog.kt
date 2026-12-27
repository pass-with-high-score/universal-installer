package app.pwhs.tv.presentation.receive.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Dangerous
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.pwhs.core.R as CoreR
import app.pwhs.tv.R
import app.pwhs.tv.TvButtonNoScale
import app.pwhs.tv.TvNoScale
import app.pwhs.tv.formatSize
import app.pwhs.tv.presentation.receive.TvQuickDropState
import app.pwhs.tv.presentation.receive.TvResolvedDrop

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun QuickDropPinDialog(
    state: TvQuickDropState,
    onResolvePin: (String) -> Unit,
    onDownloadResolved: () -> Unit,
    onResetResolved: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }
    val firstKeyFocus = remember { FocusRequester() }
    val downloadBtnFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstKeyFocus.requestFocus() }
    }
    LaunchedEffect(state.resolved) {
        if (state.resolved != null) {
            runCatching { downloadBtnFocus.requestFocus() }
        }
    }

    fun appendDigit(d: Char) {
        if (state.isResolving || state.isDownloading || state.resolved != null) return
        if (pin.length < 6) {
            pin += d
            if (pin.length == 6) onResolvePin(pin)
        }
    }

    Dialog(onDismissRequest = { if (!state.isDownloading) onDismiss() }) {
        Box(
            modifier = Modifier
                .width(560.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(24.dp))
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown || state.resolved != null) return@onPreviewKeyEvent false
                    val digit = keyToDigit(ev.key)
                    if (digit != null) {
                        appendDigit(digit)
                        true
                    } else if (ev.key == Key.Backspace || ev.key == Key.Delete) {
                        if (pin.isNotEmpty()) pin = pin.dropLast(1)
                        true
                    } else {
                        false
                    }
                }
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(CoreR.drawable.ic_feature_quick_drop),
                        contentDescription = null,
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.tv_quick_drop_dialog_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                val resolved = state.resolved
                if (resolved == null) {
                    Text(
                        text = stringResource(R.string.tv_quick_drop_dialog_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // 6-digit PIN display boxes
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    ) {
                        repeat(6) { idx ->
                            val ch = pin.getOrNull(idx)?.toString() ?: "•"
                            val filled = idx < pin.length
                            Box(
                                modifier = Modifier
                                    .size(width = 58.dp, height = 64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .border(
                                        width = if (filled) 2.dp else 1.dp,
                                        color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(12.dp),
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = ch,
                                    fontSize = 26.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (filled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                )
                            }
                        }
                    }

                    // D-Pad friendly 0-9 Numpad
                    TvPinNumpad(
                        firstKeyFocus = firstKeyFocus,
                        enabled = !state.isResolving,
                        onDigit = { appendDigit(it) },
                        onClear = { pin = "" },
                        onBackspace = { if (pin.isNotEmpty()) pin = pin.dropLast(1) },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onDismiss,
                            scale = TvButtonNoScale,
                            modifier = Modifier.weight(1f),
                            shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                            colors = ButtonDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Text(
                                text = stringResource(R.string.tv_dialog_btn_cancel),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        }
                        Button(
                            onClick = { onResolvePin(pin) },
                            enabled = pin.length == 6 && !state.isResolving,
                            scale = TvButtonNoScale,
                            modifier = Modifier.weight(1.4f),
                            shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                        ) {
                            Text(
                                text = if (state.isResolving) {
                                    stringResource(R.string.tv_quick_drop_resolving)
                                } else {
                                    stringResource(R.string.tv_quick_drop_resolve_btn)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    TvResolvedDropSummary(
                        resolved = resolved,
                        formattedSize = formatSize(context, resolved.fileSize),
                        isDownloading = state.isDownloading,
                        downloadProgressPct = state.downloadProgressPct,
                        downloadBtnFocus = downloadBtnFocus,
                        onDownload = onDownloadResolved,
                        onChangePin = {
                            pin = ""
                            onResetResolved()
                        },
                    )
                }

                if (state.error != null) {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvPinNumpad(
    firstKeyFocus: FocusRequester,
    enabled: Boolean,
    onDigit: (Char) -> Unit,
    onClear: () -> Unit,
    onBackspace: () -> Unit,
) {
    val rows = listOf(
        listOf("1", "2", "3", "4", "5"),
        listOf("6", "7", "8", "9", "0"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEachIndexed { rIdx, row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEachIndexed { cIdx, label ->
                    val mod = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .then(if (rIdx == 0 && cIdx == 0) Modifier.focusRequester(firstKeyFocus) else Modifier)
                    Surface(
                        onClick = { if (enabled) onDigit(label.first()) },
                        scale = TvNoScale,
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            focusedContainerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            focusedContentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        modifier = mod,
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                onClick = { if (enabled) onClear() },
                scale = TvNoScale,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    focusedContainerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedContentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.weight(1f).height(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().height(42.dp)) {
                    Text(stringResource(R.string.tv_quick_drop_clear), style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(
                onClick = { if (enabled) onBackspace() },
                scale = TvNoScale,
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    focusedContainerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedContentColor = MaterialTheme.colorScheme.onSecondary,
                ),
                modifier = Modifier.weight(1f).height(42.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.tv_quick_drop_backspace), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvResolvedDropSummary(
    resolved: TvResolvedDrop,
    formattedSize: String,
    isDownloading: Boolean,
    downloadProgressPct: Int,
    downloadBtnFocus: FocusRequester,
    onDownload: () -> Unit,
    onChangePin: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = resolved.appName.ifBlank { resolved.fileName },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = listOfNotNull(
                        resolved.packageName.takeIf { it.isNotBlank() },
                        resolved.versionName.takeIf { it.isNotBlank() }?.let { "v$it" },
                        formattedSize.takeIf { it.isNotBlank() },
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TvSecurityBadgeRow(resolved)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onChangePin,
                enabled = !isDownloading,
                scale = TvButtonNoScale,
                modifier = Modifier.weight(1f),
                shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
                colors = ButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Text(
                    text = stringResource(R.string.tv_quick_drop_change_pin),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = onDownload,
                enabled = !isDownloading,
                scale = TvButtonNoScale,
                modifier = Modifier
                    .weight(1.5f)
                    .focusRequester(downloadBtnFocus),
                shape = ButtonDefaults.shape(RoundedCornerShape(12.dp)),
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isDownloading) {
                        stringResource(R.string.tv_quick_drop_downloading, downloadProgressPct)
                    } else {
                        stringResource(R.string.tv_quick_drop_download_install_btn)
                    },
                )
            }
        }
    }
}

@Composable
private fun TvSecurityBadgeRow(resolved: TvResolvedDrop) {
    val sigBadge = when (resolved.signatureStatusName) {
        "VERIFIED_OFFICIAL" -> Triple(
            if (resolved.developerLabel.isNotBlank()) "${stringResource(R.string.tv_quick_drop_badge_verified)} • ${resolved.developerLabel}"
            else stringResource(R.string.tv_quick_drop_badge_verified),
            Icons.Rounded.VerifiedUser,
            Color(0xFF4CAF50),
        )
        "MODIFIED_UNOFFICIAL" -> Triple(
            stringResource(R.string.tv_quick_drop_badge_unofficial),
            Icons.Rounded.WarningAmber,
            Color(0xFFFFB74D),
        )
        "CRITICAL_IMPERSONATION" -> Triple(
            stringResource(R.string.tv_quick_drop_badge_impersonation),
            Icons.Rounded.Dangerous,
            MaterialTheme.colorScheme.error,
        )
        else -> null
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        resolved.verdictLabel?.let { label ->
            val tint = if (resolved.isVerdictRisk) Color(0xFFEF5350) else Color(0xFF4CAF50)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(
                    imageVector = if (resolved.isVerdictRisk) Icons.Rounded.WarningAmber else Icons.Rounded.GppGood,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(16.dp),
                )
                Text(label, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.SemiBold)
            }
        }
        sigBadge?.let { (label, icon, tint) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = tint, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun keyToDigit(key: Key): Char? = when (key) {
    Key.Zero, Key.NumPad0 -> '0'
    Key.One, Key.NumPad1 -> '1'
    Key.Two, Key.NumPad2 -> '2'
    Key.Three, Key.NumPad3 -> '3'
    Key.Four, Key.NumPad4 -> '4'
    Key.Five, Key.NumPad5 -> '5'
    Key.Six, Key.NumPad6 -> '6'
    Key.Seven, Key.NumPad7 -> '7'
    Key.Eight, Key.NumPad8 -> '8'
    Key.Nine, Key.NumPad9 -> '9'
    else -> null
}
