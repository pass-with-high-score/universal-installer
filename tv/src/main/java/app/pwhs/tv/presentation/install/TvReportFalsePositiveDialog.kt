package app.pwhs.tv.presentation.install

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import androidx.tv.material3.Text
import app.pwhs.core.domain.model.FalsePositiveRequest
import app.pwhs.core.domain.model.VtResult
import app.pwhs.core.network.DeviceIdProvider
import app.pwhs.core.network.ProTokenStore
import app.pwhs.core.network.SyncTokenStore
import app.pwhs.core.network.VirusDetecService
import app.pwhs.tv.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TvReportFalsePositiveDialog(
    sha256: String,
    packageName: String,
    appName: String,
    onDismiss: () -> Unit,
    md5: String = "",
    versionName: String = "",
    versionCode: Long = 0L,
    fileSize: Long = 0L,
    vtResult: VtResult? = null,
    sampleUri: Uri? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val submitFocus = remember { FocusRequester() }

    val presets = listOf(
        stringResource(R.string.tv_vt_fp_reason_official) to "official_app",
        stringResource(R.string.tv_vt_fp_reason_opensource) to "open_source",
        stringResource(R.string.tv_vt_fp_reason_dev_build) to "developer_build",
    )

    var selectedPresetIdx by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var uploadPercent by remember { mutableStateOf<Int?>(null) }
    var submitted by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { runCatching { submitFocus.requestFocus() } }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.widthIn(min = 480.dp, max = 580.dp),
            shape = RoundedCornerShape(28.dp),
            colors = SurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Column(modifier = Modifier.padding(28.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = if (submitted) Icons.Rounded.CheckCircle else Icons.Rounded.Flag,
                        contentDescription = null,
                        tint = if (submitted) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp),
                    )
                    Text(
                        text = stringResource(R.string.tv_vt_report_fp_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.height(14.dp))

                if (submitted) {
                    Text(
                        text = stringResource(R.string.tv_vt_report_fp_success),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(22.dp))
                    val btnShape = RoundedCornerShape(14.dp)
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().clip(btnShape).focusRequester(submitFocus),
                        shape = ButtonDefaults.shape(btnShape),
                    ) {
                        Text(
                            text = stringResource(R.string.tv_dialog_btn_done),
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.tv_vt_report_fp_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        presets.forEachIndexed { idx, (label, _) ->
                            val selected = selectedPresetIdx == idx
                            Surface(
                                onClick = { selectedPresetIdx = idx },
                                scale = app.pwhs.tv.TvNoScale,
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    focusedContainerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    focusedContentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                        label = { Text(stringResource(R.string.tv_vt_report_fp_note_label)) },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.30f),
                            focusedLabelColor = MaterialTheme.colorScheme.primary,
                            unfocusedLabelColor = Color.White.copy(alpha = 0.72f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            cursorColor = MaterialTheme.colorScheme.primary,
                            focusedContainerColor = Color(0xFF282F3B),
                            unfocusedContainerColor = Color(0xFF1D222B),
                        ),
                    )

                    if (!errorMsg.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = errorMsg.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Spacer(Modifier.height(20.dp))

                    val btnShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Button(
                            onClick = onDismiss,
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1f).clip(btnShape),
                            shape = ButtonDefaults.shape(btnShape),
                            colors = ButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        ) {
                            Text(
                                text = stringResource(R.string.tv_dialog_btn_cancel),
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Button(
                            onClick = {
                                if (isSubmitting) return@Button
                                isSubmitting = true
                                errorMsg = null
                                scope.launch {
                                    val (presetLabel, category) = presets[selectedPresetIdx]
                                    val combinedReason = buildString {
                                        append(presetLabel)
                                        if (note.isNotBlank()) {
                                            append(" — ")
                                            append(note.trim())
                                        }
                                    }
                                    val email = runCatching { SyncTokenStore.getBoundEmail(context).orEmpty() }
                                        .getOrDefault("")
                                    val service = VirusDetecService().apply {
                                        deviceIdProvider = { DeviceIdProvider.getDeviceId(context) }
                                        proTokenProvider = { ProTokenStore.getValidToken(context) }
                                        syncTokenProvider = { SyncTokenStore.getValidToken(context) }
                                    }
                                    val report = vtResult?.report
                                    val res = service.submitFalsePositive(
                                        FalsePositiveRequest(
                                            sha256 = sha256,
                                            md5 = md5,
                                            packageName = packageName,
                                            appName = appName,
                                            reason = combinedReason,
                                            contactEmail = email,
                                            category = category,
                                            installSource = "android_tv",
                                            certSha256 = report?.certSha256.orEmpty(),
                                            versionName = versionName.ifBlank { report?.versionName.orEmpty() },
                                            versionCode = if (versionCode > 0L) versionCode else (report?.versionCode ?: 0L),
                                            fileSize = fileSize,
                                            verdict = report?.verdict?.name ?: vtResult?.status?.name.orEmpty(),
                                            riskScore = report?.riskScore,
                                            triggeredRules = report?.findings?.map { it.ruleId }.orEmpty(),
                                        )
                                    )
                                    val fpResp = res.getOrNull()
                                    if (fpResp != null) {
                                        val upload = fpResp.sampleUpload
                                        if (fpResp.needSampleUpload && upload != null && upload.url.isNotBlank() && sampleUri != null) {
                                            uploadTvSampleBestEffort(
                                                context = context,
                                                service = service,
                                                sha256 = sha256,
                                                reportId = fpResp.reportId,
                                                sampleUpload = upload,
                                                sampleUri = sampleUri,
                                                onProgress = { uploadPercent = it },
                                            )
                                        }
                                        uploadPercent = null
                                        isSubmitting = false
                                        submitted = true
                                    } else {
                                        uploadPercent = null
                                        isSubmitting = false
                                        errorMsg = res.exceptionOrNull()?.message ?: "Failed to submit report"
                                    }
                                }
                            },
                            enabled = !isSubmitting,
                            modifier = Modifier.weight(1.3f).clip(btnShape).focusRequester(submitFocus),
                            shape = ButtonDefaults.shape(btnShape),
                            colors = ButtonDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(
                                text = when {
                                    uploadPercent != null ->
                                        stringResource(R.string.tv_vt_report_fp_uploading_sample, uploadPercent ?: 0)
                                    isSubmitting -> stringResource(R.string.tv_vt_report_fp_submitting)
                                    else -> stringResource(R.string.tv_vt_report_fp_submit)
                                },
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun uploadTvSampleBestEffort(
    context: Context,
    service: VirusDetecService,
    sha256: String,
    reportId: String,
    sampleUpload: app.pwhs.core.domain.model.FalsePositiveSampleUpload,
    sampleUri: Uri,
    onProgress: (Int) -> Unit,
) {
    val targetSha = sha256.trim().lowercase()
    val maxBytes = sampleUpload.maxBytes
    var tempFile: File? = null
    try {
        val uploadFile = withContext(Dispatchers.IO) {
            val direct = if (sampleUri.scheme == ContentResolver.SCHEME_FILE) {
                sampleUri.path?.let(::File)?.takeIf { it.isFile && it.canRead() }
            } else null

            if (direct != null) {
                val len = direct.length()
                if (len <= 0L || (maxBytes > 0L && len > maxBytes)) return@withContext null
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(16 * 1024)
                direct.inputStream().use { input ->
                    var n = input.read(buf)
                    while (n >= 0) {
                        digest.update(buf, 0, n)
                        n = input.read(buf)
                    }
                }
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                if (sha != targetSha) return@withContext null
                direct
            } else {
                val staged = File(context.cacheDir, "tv_fp_sample_${targetSha.take(12)}.apk")
                tempFile = staged
                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(16 * 1024)
                var total = 0L
                val ok = context.contentResolver.openInputStream(sampleUri)?.use { input ->
                    FileOutputStream(staged).use { out ->
                        var n = input.read(buf)
                        while (n >= 0) {
                            total += n
                            if (maxBytes > 0L && total > maxBytes) return@use false
                            digest.update(buf, 0, n)
                            out.write(buf, 0, n)
                            n = input.read(buf)
                        }
                        true
                    }
                } ?: false
                if (!ok || total <= 0L) return@withContext null
                val sha = digest.digest().joinToString("") { "%02x".format(it) }
                if (sha != targetSha) return@withContext null
                staged
            }
        } ?: return

        onProgress(0)
        service.uploadFalsePositiveSample(
            sampleUpload = sampleUpload,
            reportId = reportId,
            file = uploadFile,
            onProgress = onProgress,
        ).onFailure { err ->
            Timber.w(err, "TV FP sample upload failed for report $reportId")
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Timber.w(t, "TV FP sample upload skipped for report $reportId")
    } finally {
        tempFile?.let { runCatching { it.delete() } }
    }
}
