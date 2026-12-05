package app.pwhs.universalinstaller.wearos.presentation.home

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.presentation.component.ThinProgressBar

@Composable
fun WearQuickDropSheet(
    state: WearQuickDropState,
    onResolvePin: (String) -> Unit,
    onDownloadResolved: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    var pin by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        ScreenScaffold(scrollState = listState) { contentPadding ->
            TransformingLazyColumn(
                state = listState,
                contentPadding = contentPadding,
            ) {
                item {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text(text = stringResource(R.string.wear_quick_drop_title))
                    }
                }

                val resolved = state.resolved
                if (resolved == null) {
                    item {
                        val display = buildString {
                            for (i in 0 until 6) {
                                if (i == 3) append(' ')
                                append(pin.getOrNull(i) ?: '•')
                            }
                        }
                        Text(
                            text = display,
                            fontSize = 20.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        )
                    }

                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9"),
                        listOf("C", "0", "⌫"),
                    )
                    items(rows.size) { rowIndex ->
                        val row = rows[rowIndex]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        ) {
                            row.forEach { key ->
                                CompactButton(
                                    onClick = {
                                        if (state.isResolving) return@CompactButton
                                        when (key) {
                                            "C" -> pin = ""
                                            "⌫" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                            else -> if (pin.length < 6) pin += key
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp),
                                ) {
                                    Text(
                                        text = key,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Button(
                            onClick = { onResolvePin(pin) },
                            enabled = pin.length == 6 && !state.isResolving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(
                                text = if (state.isResolving) {
                                    stringResource(R.string.wear_quick_drop_checking)
                                } else {
                                    stringResource(R.string.wear_quick_drop_go)
                                },
                                maxLines = 1,
                            )
                        }
                    }
                } else {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainer,
                                    RoundedCornerShape(16.dp),
                                )
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = resolved.appName.ifBlank { resolved.fileName },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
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
                                )
                            }
                        }
                    }

                    if (!state.isDownloading) {
                        item {
                            Button(
                                onClick = onDownloadResolved,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .transformedHeight(this, spec),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                Text(stringResource(R.string.wear_quick_drop_download_btn), maxLines = 1)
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
                                    .transformedHeight(this, spec),
                                transformation = SurfaceTransformation(spec),
                            ) {
                                Text(stringResource(R.string.wear_quick_drop_clear), maxLines = 1)
                            }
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
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                if (!state.isDownloading) {
                    item {
                        FilledTonalButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(stringResource(android.R.string.cancel), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
