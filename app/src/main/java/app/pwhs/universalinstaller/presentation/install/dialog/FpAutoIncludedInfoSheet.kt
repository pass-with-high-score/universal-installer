package app.pwhs.universalinstaller.presentation.install.dialog

import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

@Composable
internal fun FpAttachSampleCard(
    checked: Boolean,
    enabled: Boolean,
    fileSizeBytes: Long,
    onCheckedChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val sizeSuffix = if (fileSizeBytes > 0L) {
        " (${Formatter.formatShortFileSize(context, fileSizeBytes)})"
    } else {
        ""
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled) { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.fp_attach_apk_title) + sizeSuffix,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.fp_attach_apk_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class FpInfoRowData(
    val label: String,
    val value: String,
    val monospace: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FpAutoIncludedInfoSheet(
    preview: ResolvedFalsePositivePreview?,
    allowSampleUpload: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val rows = buildList {
        if (preview != null) {
            if (preview.packageName.isNotBlank()) {
                add(FpInfoRowData("Package", preview.packageName, monospace = true))
            }
            if (preview.versionName.isNotBlank() || preview.versionCode > 0L) {
                val version = buildString {
                    append(preview.versionName.ifBlank { "-" })
                    if (preview.versionCode > 0L) append(" (${preview.versionCode})")
                }
                add(FpInfoRowData("Version", version))
            }
            if (preview.fileSize > 0L) {
                add(FpInfoRowData("File size", Formatter.formatShortFileSize(context, preview.fileSize)))
            }
            if (preview.sha256.isNotBlank()) {
                add(FpInfoRowData("SHA-256", preview.sha256, monospace = true))
            }
            if (preview.md5.isNotBlank()) {
                add(FpInfoRowData("MD5", preview.md5, monospace = true))
            }
            if (preview.certSha256.isNotBlank()) {
                add(FpInfoRowData("Cert SHA-256", preview.certSha256, monospace = true))
            }
            if (preview.certSha1.isNotBlank()) {
                add(FpInfoRowData("Cert SHA-1", preview.certSha1, monospace = true))
            }
            if (preview.certSubject.isNotBlank()) {
                add(FpInfoRowData("Cert Subject", preview.certSubject))
            }
            if (preview.installSource.isNotBlank()) {
                add(FpInfoRowData("Install source", preview.installSource, monospace = true))
            }
            if (preview.verdict.isNotBlank()) {
                val verdictText = if (preview.riskScore != null) {
                    "${preview.verdict} (${preview.riskScore}/100)"
                } else {
                    preview.verdict
                }
                add(FpInfoRowData("Verdict / Risk", verdictText))
            }
            if (preview.triggeredRules.isNotEmpty()) {
                add(FpInfoRowData("Triggered rules", preview.triggeredRules.joinToString(", "), monospace = true))
            }
            val sampleStatus = if (allowSampleUpload && preview.hasReadableSample) {
                stringResource(R.string.fp_info_apk_sample_enabled)
            } else {
                stringResource(R.string.fp_info_apk_sample_disabled)
            }
            add(FpInfoRowData(stringResource(R.string.fp_info_field_apk_sample), sampleStatus))
        }
    }

    AppModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.fp_info_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = stringResource(R.string.fp_info_sheet_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(16.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
            ) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SelectionContainer {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            rows.forEachIndexed { index, row ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = row.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = row.value,
                                        style = if (row.monospace) {
                                            MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                            )
                                        } else {
                                            MaterialTheme.typography.bodySmall
                                        },
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                if (index < rows.lastIndex) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text(stringResource(R.string.fp_info_close))
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
