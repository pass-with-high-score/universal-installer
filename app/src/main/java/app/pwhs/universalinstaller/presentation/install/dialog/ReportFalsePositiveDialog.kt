package app.pwhs.universalinstaller.presentation.install.dialog

import android.graphics.drawable.Drawable
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pwhs.core.network.VirusDetecService
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import app.pwhs.universalinstaller.presentation.composable.AppModalBottomSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportFalsePositiveDialog(
    sha256: String,
    packageName: String,
    appName: String,
    onDismiss: () -> Unit,
    isCleanVerdict: Boolean = false,
    verdictLabel: String? = null,
    riskScore: Int? = null,
    installSource: String? = null,
    certSha256: String = "",
    appIcon: Drawable? = null,
    reportContext: FalsePositiveReportContext = FalsePositiveReportContext(),
    virusDetecService: VirusDetecService = koinInject(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resolvedInstallSource = remember(packageName, installSource) {
        installSource?.takeIf { it.isNotBlank() } ?: resolveInstallSource(context, packageName)
    }

    var reason by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("") }
    var sourceUrl by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var allowSampleUpload by remember { mutableStateOf(true) }
    var showAutoInfoSheet by remember { mutableStateOf(false) }
    var submitStage by remember { mutableStateOf<FpSubmitStage>(FpSubmitStage.Idle) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val mergedContext = remember(reportContext, certSha256, verdictLabel, riskScore) {
        reportContext.copy(
            certSha256 = reportContext.certSha256.ifBlank { certSha256.trim() },
            verdict = reportContext.verdict.ifBlank { verdictLabel.orEmpty() },
            riskScore = reportContext.riskScore ?: riskScore,
        )
    }
    val preview by produceState<ResolvedFalsePositivePreview?>(
        initialValue = null,
        key1 = sha256,
        key2 = mergedContext,
        key3 = resolvedInstallSource,
    ) {
        value = resolveFalsePositivePreview(
            context = context,
            sha256 = sha256,
            packageName = packageName,
            appName = appName,
            installSource = resolvedInstallSource,
            reportContext = mergedContext,
        )
    }

    val isSubmitting = submitStage != FpSubmitStage.Idle
    val isReasonValid = reason.trim().length >= 5

    val dismissWithAnim: () -> Unit = {
        if (!isSubmitting) {
            scope.launch {
                sheetState.hide()
                onDismiss()
            }
        }
    }

    AppModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.imePadding(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Header Icon Badge + Top-right Transparency Info Button
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .align(Alignment.Center)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flag,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    IconButton(
                        onClick = { showAutoInfoSheet = true },
                        enabled = !isSubmitting,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Info,
                            contentDescription = stringResource(R.string.fp_info_button_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = stringResource(if (isCleanVerdict) R.string.fn_sheet_title else R.string.fp_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = stringResource(if (isCleanVerdict) R.string.fn_sheet_subtitle else R.string.fp_sheet_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(16.dp))

                // Target APK Information Card
                FpTargetAppCard(
                    appName = appName,
                    packageName = packageName,
                    sha256 = sha256,
                    verdictLabel = verdictLabel,
                    riskScore = riskScore,
                    appIcon = appIcon,
                    sampleFilePath = reportContext.sampleFilePath,
                )

                Spacer(Modifier.height(16.dp))

                // Quick Preset Reasons
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.fp_quick_reason_header),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )

                    val quickReasons = when {
                        isCleanVerdict -> QUICK_REASON_RES_SAFE
                        (riskScore ?: 100) < 70 -> QUICK_REASON_RES_SUSPICIOUS
                        else -> QUICK_REASON_RES_MALICIOUS
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickReasons.forEach { resId ->
                            val preset = stringResource(resId)
                            FilterChip(
                                selected = reason.contains(preset),
                                onClick = {
                                    selectedCategory = presetResToCategory(resId)
                                    reason = if (reason.isBlank()) {
                                        preset
                                    } else if (!reason.contains(preset)) {
                                        "$reason. $preset"
                                    } else {
                                        reason
                                    }
                                    errorMessage = null
                                },
                                label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                                shape = RoundedCornerShape(10.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Reason Input Field
                OutlinedTextField(
                    value = reason,
                    onValueChange = {
                        reason = it
                        errorMessage = null
                    },
                    label = { Text(stringResource(R.string.fp_reason_label)) },
                    placeholder = { Text(stringResource(R.string.fp_reason_placeholder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    isError = reason.isNotBlank() && !isReasonValid,
                    supportingText = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (reason.isNotBlank() && !isReasonValid) {
                                Text(
                                    text = stringResource(R.string.fp_reason_min_length_error),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                Text("")
                            }
                            Text(stringResource(R.string.fp_reason_char_count, reason.trim().length))
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 5,
                    enabled = !isSubmitting,
                )

                Spacer(Modifier.height(8.dp))

                // Source URL Input Field (Optional)
                OutlinedTextField(
                    value = sourceUrl,
                    onValueChange = { sourceUrl = it },
                    label = { Text(stringResource(R.string.fp_source_url_label)) },
                    placeholder = { Text(stringResource(R.string.fp_source_url_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Link, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmitting,
                )

                Spacer(Modifier.height(8.dp))

                // Email Input Field
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text(stringResource(R.string.fp_email_label)) },
                    placeholder = { Text(stringResource(R.string.fp_email_placeholder)) },
                    leadingIcon = { Icon(Icons.Rounded.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isSubmitting,
                )

                if (preview?.hasReadableSample != false) {
                    Spacer(Modifier.height(10.dp))
                    FpAttachSampleCard(
                        checked = allowSampleUpload,
                        enabled = !isSubmitting,
                        fileSizeBytes = preview?.fileSize ?: reportContext.fileSize,
                        onCheckedChange = { allowSampleUpload = it },
                    )
                }

                // Error Message Banner if submit failed
                if (errorMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
            }

            // Pinned Bottom Action Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = dismissWithAnim,
                            enabled = !isSubmitting,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Text(stringResource(R.string.fp_btn_cancel))
                        }

                        Button(
                            onClick = {
                                if (!isReasonValid) return@Button
                                errorMessage = null
                                scope.launch {
                                    submitFalsePositiveWithOptionalSample(
                                        context = context,
                                        virusDetecService = virusDetecService,
                                        sha256 = sha256,
                                        packageName = packageName,
                                        appName = appName,
                                        reason = reason.trim(),
                                        contactEmail = email.trim(),
                                        category = selectedCategory,
                                        sourceUrl = sourceUrl.trim(),
                                        installSource = resolvedInstallSource,
                                        reportContext = mergedContext,
                                        allowSampleUpload = allowSampleUpload,
                                        onStageChange = { submitStage = it },
                                    ).onSuccess { res ->
                                        submitStage = FpSubmitStage.Idle
                                        Toast.makeText(
                                            context,
                                            res.message.ifBlank { context.getString(R.string.fp_success_toast) },
                                            Toast.LENGTH_LONG
                                        ).show()
                                        dismissWithAnim()
                                    }.onFailure { err ->
                                        submitStage = FpSubmitStage.Idle
                                        errorMessage = err.message ?: context.getString(R.string.fp_error_submit_failed)
                                    }
                                }
                            },
                            enabled = isReasonValid && !isSubmitting,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp),
                        ) {
                            if (isSubmitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.width(8.dp))
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            val buttonText = when (val stage = submitStage) {
                                is FpSubmitStage.UploadingSample ->
                                    stringResource(R.string.fp_uploading_sample, stage.progressPercent)
                                FpSubmitStage.ConfirmingSample ->
                                    stringResource(R.string.fp_confirming_sample)
                                FpSubmitStage.Submitting,
                                FpSubmitStage.Idle -> stringResource(R.string.fp_btn_submit)
                            }
                            Text(
                                text = buttonText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAutoInfoSheet) {
        FpAutoIncludedInfoSheet(
            preview = preview,
            allowSampleUpload = allowSampleUpload,
            onDismiss = { showAutoInfoSheet = false },
        )
    }
}
