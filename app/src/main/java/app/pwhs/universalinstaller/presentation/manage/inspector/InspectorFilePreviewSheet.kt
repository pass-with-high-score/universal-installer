package app.pwhs.universalinstaller.presentation.manage.inspector

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pwhs.core.util.copyToClipboard
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InspectorFilePreviewSheet(
    apkFilePath: String,
    entry: ApkArchiveEntry,
    packageName: String,
    isExternalApk: Boolean,
    onDismiss: () -> Unit,
    onSaveEntry: (ApkArchiveEntry) -> Unit,
    onShareEntry: (ApkArchiveEntry) -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var wrapLines by remember(entry.path) { mutableStateOf(false) }

    val previewState by produceState<EntryPreviewResult?>(initialValue = null, apkFilePath, entry.path) {
        value = withContext(Dispatchers.IO) {
            val resResolver: ((Int) -> String?)? = if (!isExternalApk && packageName.isNotBlank()) {
                val pkgRes = runCatching {
                    context.createPackageContext(packageName, 0).resources
                }.getOrNull()
                if (pkgRes != null) {
                    { id: Int -> runCatching { pkgRes.getResourceName(id).substringAfter(':') }.getOrNull() }
                } else null
            } else null
            InspectorFilesExplorer.readPreview(File(apkFilePath), entry.path, resResolver)
        }
    }

    val uncompressedText = remember(entry.sizeBytes) {
        Formatter.formatFileSize(context, entry.sizeBytes)
    }
    val compressedText = remember(entry.compressedSizeBytes) {
        Formatter.formatFileSize(context, entry.compressedSizeBytes)
    }
    val crcHex = remember(entry.crc) {
        InspectorFilesExplorer.formatCrcHex(entry.crc)
    }

    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.path,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clickable {
                    context.copyToClipboard(entry.path)
                    Toast.makeText(
                        context,
                        context.getString(R.string.inspector_files_path_copied),
                        Toast.LENGTH_SHORT,
                    ).show()
                },
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = if (entry.isCompressed) {
                            stringResource(R.string.inspector_files_size_pair, uncompressedText, compressedText)
                        } else {
                            uncompressedText
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Text(
                        text = "CRC $crcHex",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if ((previewState as? EntryPreviewResult.TextContent)?.decodedFromBinaryXml == true) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Code,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.inspector_files_decoded_xml),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = false,
                    onClick = { onSaveEntry(entry) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text(stringResource(R.string.inspector_files_extract)) },
                )
                FilterChip(
                    selected = false,
                    onClick = { onShareEntry(entry) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text(stringResource(R.string.inspector_files_share)) },
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        context.copyToClipboard(entry.path)
                        Toast.makeText(
                            context,
                            context.getString(R.string.inspector_files_path_copied),
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text(stringResource(R.string.inspector_files_copy_path)) },
                )
                val textContent = previewState as? EntryPreviewResult.TextContent
                if (textContent != null) {
                    FilterChip(
                        selected = wrapLines,
                        onClick = { wrapLines = !wrapLines },
                        label = { Text(stringResource(R.string.inspector_manifest_wrap)) },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            context.copyToClipboard(textContent.text)
                            Toast.makeText(
                                context,
                                context.getString(R.string.manage_copied_toast, entry.name),
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text(stringResource(R.string.inspector_files_copy_text)) },
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            when (val current = previewState) {
                null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is EntryPreviewResult.TextContent -> {
                    TextPreviewBody(
                        content = current,
                        wrapLines = wrapLines,
                    )
                }
                is EntryPreviewResult.ImageContent -> {
                    ImagePreviewBody(bytes = current.bytes)
                }
                is EntryPreviewResult.BinarySummary -> {
                    BinaryPreviewBody(summary = current)
                }
                is EntryPreviewResult.Error -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = current.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TextPreviewBody(
    content: EntryPreviewResult.TextContent,
    wrapLines: Boolean,
) {
    val lines = remember(content.text) { content.text.lines() }
    val lineNumWidth = (lines.size.toString().length * 9 + 12).dp
    val hScroll = rememberScrollState()

    Column(modifier = Modifier.fillMaxWidth()) {
        if (content.truncated) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.inspector_files_preview_truncated),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 440.dp),
        ) {
            SelectionContainer {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (wrapLines) Modifier else Modifier.horizontalScroll(hScroll)),
                    contentPadding = PaddingValues(10.dp),
                ) {
                    itemsIndexed(lines) { idx, line ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = (idx + 1).toString(),
                                modifier = Modifier
                                    .widthIn(min = lineNumWidth)
                                    .padding(end = 10.dp),
                                textAlign = TextAlign.End,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                            Text(
                                text = line,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                softWrap = wrapLines,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImagePreviewBody(bytes: ByteArray) {
    var decodedBitmap by remember(bytes) { mutableStateOf<Bitmap?>(null) }
    var decodeFailed by remember(bytes) { mutableStateOf(false) }

    LaunchedEffect(bytes) {
        val result = withContext(Dispatchers.Default) {
            runCatching { decodeSampledBitmap(bytes, maxDimPx = 2048) }.getOrNull()
        }
        decodedBitmap = result
        decodeFailed = result == null
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp, max = 380.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            decodeFailed -> Text(
                text = stringResource(R.string.inspector_files_image_error),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            decodedBitmap == null -> CircularProgressIndicator()
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val bmp = decodedBitmap!!
                Image(
                    bitmap = remember(bmp) { bmp.asImageBitmap() },
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 310.dp),
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${bmp.width} × ${bmp.height} px",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BinaryPreviewBody(summary: EntryPreviewResult.BinarySummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.inspector_files_binary_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            SelectionContainer {
                Text(
                    text = summary.hexPreview.ifEmpty { "—" },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    softWrap = false,
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }
        }
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, maxDimPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDimPx || bounds.outHeight / sample > maxDimPx) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}
