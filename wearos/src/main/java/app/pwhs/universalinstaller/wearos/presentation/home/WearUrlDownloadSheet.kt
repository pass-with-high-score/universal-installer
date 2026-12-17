package app.pwhs.universalinstaller.wearos.presentation.home

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import app.pwhs.universalinstaller.wearos.R
import app.pwhs.universalinstaller.wearos.presentation.component.ThinProgressBar
import app.pwhs.universalinstaller.wearos.presentation.theme.UniversalInstallerTheme

data class WearUrlDownloadState(
    val isDownloading: Boolean = false,
    val progressPct: Int = 0,
    val speedText: String = "",
    val completedApkId: String? = null,
    val error: String? = null,
)

/**
 * Wear OS Download from URL / Aftvnews Shortcode sheet.
 * Uses multi-threaded [app.pwhs.core.network.NetworkApkDownloader] under the hood.
 */
@Composable
fun WearUrlDownloadSheet(
    state: WearUrlDownloadState,
    onDownload: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val focusRequester = remember { FocusRequester() }
    var urlInput by remember { mutableStateOf("") }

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
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(
                                top = ListHeaderDefaults.minimumTopListContentPadding,
                                bottom = 0.dp,
                            ),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text(text = stringResource(R.string.wear_url_download_title))
                    }
                }

                if (state.isDownloading) {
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
                            contentPadding = PaddingValues(12.dp),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                ThinProgressBar(
                                    progress = (state.progressPct / 100f).coerceIn(0f, 1f),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = buildString {
                                        append(stringResource(R.string.wear_quick_drop_downloading, state.progressPct))
                                        if (state.speedText.isNotBlank()) {
                                            append(" • ")
                                            append(state.speedText)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    item {
                        FilledTonalButton(
                            onClick = onCancelDownload,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(
                                    top = 0.dp,
                                    bottom = ButtonDefaults.minimumVerticalListContentPadding,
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
                        Card(
                            onClick = { focusRequester.requestFocus() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (urlInput.isEmpty()) {
                                    Text(
                                        text = stringResource(R.string.wear_url_download_hint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = urlInput,
                                    onValueChange = { urlInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 13.sp,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Go,
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            if (urlInput.isNotBlank()) onDownload(urlInput.trim())
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester),
                                )
                            }
                        }
                    }

                    item {
                        FilledTonalButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted = cm?.primaryClip
                                    ?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.coerceToText(context)
                                    ?.toString()
                                    ?.trim()
                                    .orEmpty()
                                if (pasted.isNotEmpty()) {
                                    urlInput = pasted
                                } else {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.wear_clipboard_empty),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                        ) {
                            Text(
                                text = stringResource(R.string.wear_paste_clipboard),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    item {
                        Button(
                            onClick = { onDownload(urlInput.trim()) },
                            enabled = urlInput.isNotBlank(),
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
                                    .transformedHeight(this, spec),
                            )
                        }
                    }

                    item {
                        FilledTonalButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(
                                    top = 0.dp,
                                    bottom = ButtonDefaults.minimumVerticalListContentPadding,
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
                }
            }
        }
    }
}

@WearPreviewDevices
@Composable
private fun WearUrlDownloadSheetPreview() {
    UniversalInstallerTheme {
        AppScaffold {
            WearUrlDownloadSheet(
                state = WearUrlDownloadState(),
                onDownload = {},
                onCancelDownload = {},
                onDismiss = {},
            )
        }
    }
}
