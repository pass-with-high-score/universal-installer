package app.pwhs.universalinstaller.wearos.presentation.home

import android.text.format.Formatter
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import app.pwhs.core.R as CoreR
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.presentation.component.ThinProgressBar
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme

/**
 * Wear OS Quick Drop sheet:
 * - PIN entry fits cleanly on a single round screen (no scrolling needed) and auto-resolves
 *   the instant all 6 digits are entered.
 * - Resolved preview & download uses a scrollable card with Cancel support.
 */
@Composable
fun WearQuickDropSheet(
    state: WearQuickDropState,
    onResolvePin: (String) -> Unit,
    onDownloadResolved: () -> Unit,
    onCancelDownload: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var pin by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val resolved = state.resolved
        if (resolved == null) {
            val isRound = LocalConfiguration.current.isScreenRound
            // Fit the PIN readout and 4-row keypad strictly inside the inscribed safe area of
            // round watches (and comfortably below TimeText), while still using full width on
            // square displays.
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val topInset = if (isRound) maxOf(26.dp, maxHeight * 0.145f) else 10.dp
                val bottomInset = if (isRound) maxHeight * 0.14f else 10.dp
                val sideInset = if (isRound) maxWidth * 0.145f else 10.dp
                val bottomRowExtraInset = if (isRound) maxWidth * 0.055f else 0.dp

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            top = topInset,
                            bottom = bottomInset,
                            start = sideInset,
                            end = sideInset,
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val display = buildString {
                            for (i in 0 until 6) {
                                if (i == 3) append(' ')
                                append(pin.getOrNull(i) ?: '•')
                            }
                        }
                        Text(
                            text = if (state.isResolving) {
                                stringResource(R.string.wear_quick_drop_checking)
                            } else {
                                display
                            },
                            fontSize = if (state.isResolving) 12.sp else 16.sp,
                            fontFamily = if (state.isResolving) FontFamily.Default else FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.error != null) {
                            Text(
                                text = state.error,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("✕", "0", "⌫"),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        rows.forEachIndexed { rowIndex, row ->
                            val isBottomRow = rowIndex == rows.lastIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = if (isBottomRow) bottomRowExtraInset else 0.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                row.forEach { key ->
                                    val isActionKey = key == "✕" || key == "⌫"
                                    Button(
                                        onClick = {
                                            if (state.isResolving) return@Button
                                            when (key) {
                                                "✕" -> if (pin.isNotEmpty()) {
                                                    pin = ""
                                                    if (state.error != null) onReset()
                                                } else {
                                                    onDismiss()
                                                }
                                                "⌫" -> if (pin.isNotEmpty()) {
                                                    pin = pin.dropLast(1)
                                                    if (state.error != null) onReset()
                                                }
                                                else -> if (pin.length < 6) {
                                                    if (state.error != null) onReset()
                                                    val next = pin + key
                                                    pin = next
                                                    if (next.length == 6) {
                                                        onResolvePin(next)
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(0.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isActionKey) {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainer
                                            },
                                            contentColor = if (key == "✕") {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                        ),
                                    ) {
                                        Text(
                                            text = key,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val listState = rememberTransformingLazyColumnState()
            val spec = rememberTransformationSpec()
            val hasError = state.error != null
            ScreenScaffold(scrollState = listState) { contentPadding ->
                TransformingLazyColumn(
                    state = listState,
                    contentPadding = contentPadding,
                ) {
                    item {
                        ListHeader(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(
                                    top = ListHeaderDefaults.minimumTopListContentPadding,
                                    bottom = 0.dp,
                                ),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(text = stringResource(R.string.wear_quick_drop_title))
                        }
                    }

                    item {
                        Card(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            contentPadding = PaddingValues(10.dp),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Image(
                                    painter = painterResource(CoreR.drawable.ic_feature_quick_drop),
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = resolved.appName.ifBlank { resolved.fileName },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val sizeStr = Formatter.formatFileSize(context, resolved.fileSize)
                                Text(
                                    text = listOfNotNull(
                                        resolved.versionName.takeIf { it.isNotBlank() }?.let { "v$it" },
                                        sizeStr,
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (state.isDownloading) {
                                    ThinProgressBar(
                                        progress = (state.downloadProgressPct / 100f).coerceIn(0f, 1f),
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.wear_quick_drop_downloading, state.downloadProgressPct),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }

                    if (state.isDownloading) {
                        item {
                            FilledTonalButton(
                                onClick = onCancelDownload,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, spec)
                                    .then(
                                        if (!hasError) {
                                            Modifier.minimumVerticalContentPadding(
                                                top = 0.dp,
                                                bottom = ButtonDefaults.minimumVerticalListContentPadding,
                                            )
                                        } else Modifier
                                    ),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                Text(
                                    text = stringResource(R.string.cancel),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        item {
                            Button(
                                onClick = onDownloadResolved,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, spec),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                Text(
                                    text = stringResource(R.string.wear_quick_drop_download_btn),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        item {
                            FilledTonalButton(
                                onClick = {
                                    pin = ""
                                    onReset()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, spec)
                                    .then(
                                        if (!hasError) {
                                            Modifier.minimumVerticalContentPadding(
                                                top = 0.dp,
                                                bottom = ButtonDefaults.minimumVerticalListContentPadding,
                                            )
                                        } else Modifier
                                    ),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                Text(
                                    text = stringResource(R.string.wear_quick_drop_clear),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    if (state.error != null) {
                        item {
                            Text(
                                text = state.error,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .transformedHeight(this, spec)
                                    .minimumVerticalContentPadding(
                                        top = 0.dp,
                                        bottom = ButtonDefaults.minimumVerticalListContentPadding,
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@WearPreviewDevices
@Composable
private fun WearQuickDropPinPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            WearQuickDropSheet(
                state = WearQuickDropState(),
                onResolvePin = {},
                onDownloadResolved = {},
                onCancelDownload = {},
                onReset = {},
                onDismiss = {},
            )
        }
    }
}
