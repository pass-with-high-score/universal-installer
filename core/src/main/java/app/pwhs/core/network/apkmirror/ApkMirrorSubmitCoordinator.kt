package app.pwhs.core.network.apkmirror

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext

/**
 * Orchestrates APKMirror submission:
 * - [prepareAndCheck] prepares `.apk` files, hashes MD5, and checks `apk_uploadable`.
 * - [uploadPrepared] uploads a [ApkMirrorSubmitState.ReadyToSubmit] bundle with contributor metadata.
 * - [submit] runs both phases back-to-back for 1-tap flows (e.g. Wear OS).
 */
object ApkMirrorSubmitCoordinator {

    /**
     * Application-lifetime background scope so uploads initiated on TV / Wear OS are not cancelled
     * when the user leaves the Manage screen partway through.
     */
    val backgroundUploadScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun prepareAndCheck(
        context: Context,
        service: ApkMirrorService,
        target: ApkMirrorTarget,
        onState: (ApkMirrorSubmitState) -> Unit,
    ): ApkMirrorSubmitState.ReadyToSubmit? {
        if (!service.isConfigured()) {
            onState(ApkMirrorSubmitState.Error(target.appName, "APKMirror API is not configured"))
            return null
        }

        var prepared: PreparedApkBundle? = null
        var handedOff = false
        try {
            onState(ApkMirrorSubmitState.Preparing(target.appName))
            val bundle = ApkMirrorPackager.prepareTarget(context, target)
            prepared = bundle

            val hashed = withContext(Dispatchers.IO) {
                bundle.files.mapIndexed { idx, file ->
                    ApkFileWithHash(
                        file = file,
                        md5 = ApkHashUtils.computeMd5Hex(file),
                        sizeBytes = file.length().coerceAtLeast(0L),
                        isBase = idx == 0,
                    )
                }
            }
            if (ApkMirrorSubmissionHistory.isAllSubmitted(context, hashed.map { it.md5 })) {
                onState(
                    ApkMirrorSubmitState.NotUploadable(
                        appName = target.appName,
                        reason = context.getString(app.pwhs.core.R.string.apkmirror_already_submitted),
                    )
                )
                return null
            }
            val totalBytes = hashed.sumOf { it.sizeBytes }
            onState(
                ApkMirrorSubmitState.Checking(
                    appName = target.appName,
                    fileCount = hashed.size,
                    totalBytes = totalBytes,
                )
            )

            val checkResult = service.checkUploadable(hashed.map { it.md5 })
            val itemsByMd5 = checkResult.getOrElse { err ->
                if (err is CancellationException) throw err
                onState(
                    ApkMirrorSubmitState.Error(
                        appName = target.appName,
                        message = err.message ?: "Failed to check APKMirror",
                    )
                )
                return null
            }

            val baseHash = hashed.firstOrNull()?.md5
            val baseItem = baseHash?.let { itemsByMd5[it] }
            val anyBlacklisted = hashed.mapNotNull { itemsByMd5[it.md5] }.firstOrNull { it.isBlacklisted }
            if (anyBlacklisted != null) {
                onState(
                    ApkMirrorSubmitState.NotUploadable(
                        appName = target.appName,
                        reason = anyBlacklisted.reason ?: "This app is not accepted on APKMirror.",
                    )
                )
                return null
            }

            val uploadablePairs = hashed.filter { fileWithHash ->
                itemsByMd5[fileWithHash.md5]?.uploadable == true
            }
            val uploadableFiles = uploadablePairs.map { it.file }
            val uploadableMd5s = uploadablePairs.map { it.md5 }

            if (uploadableFiles.isEmpty()) {
                val dupeItem = baseItem?.takeIf { it.isDupeOrSimilar }
                    ?: hashed.mapNotNull { itemsByMd5[it.md5] }.firstOrNull { it.isDupeOrSimilar }
                if (dupeItem != null) {
                    onState(
                        ApkMirrorSubmitState.AlreadyExists(
                            appName = target.appName,
                            link = dupeItem.link,
                        )
                    )
                } else {
                    val reason = baseItem?.reason
                        ?: hashed.mapNotNull { itemsByMd5[it.md5]?.reason }.firstOrNull()
                        ?: "This APK cannot be uploaded to APKMirror."
                    onState(
                        ApkMirrorSubmitState.NotUploadable(
                            appName = target.appName,
                            reason = reason,
                        )
                    )
                }
                return null
            }

            val uploadTotalBytes = uploadableFiles.sumOf { it.length().coerceAtLeast(0L) }
            val ready = ApkMirrorSubmitState.ReadyToSubmit(
                appName = target.appName,
                fileCount = uploadableFiles.size,
                totalBytes = uploadTotalBytes,
                uploadableFiles = uploadableFiles,
                uploadableMd5s = uploadableMd5s,
                tempDir = bundle.tempDir,
            )
            handedOff = true
            onState(ready)
            return ready
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            onState(
                ApkMirrorSubmitState.Error(
                    appName = target.appName,
                    message = t.message ?: "Unexpected error",
                )
            )
            return null
        } finally {
            if (!handedOff) {
                ApkMirrorPackager.cleanup(prepared?.tempDir)
            }
        }
    }

    suspend fun uploadPrepared(
        service: ApkMirrorService,
        ready: ApkMirrorSubmitState.ReadyToSubmit,
        fullName: String,
        email: String,
        changes: String? = null,
        onState: (ApkMirrorSubmitState) -> Unit,
        context: Context? = null,
    ) {
        try {
            onState(
                ApkMirrorSubmitState.Uploading(
                    appName = ready.appName,
                    bytesSent = 0L,
                    totalBytes = ready.totalBytes,
                )
            )

            val uploadResult = service.uploadApks(
                apkFiles = ready.uploadableFiles,
                fullName = fullName,
                email = email,
                changes = changes,
                onProgress = { sent, total ->
                    onState(
                        ApkMirrorSubmitState.Uploading(
                            appName = ready.appName,
                            bytesSent = sent,
                            totalBytes = total,
                        )
                    )
                },
            )

            val finalResult = uploadResult.getOrElse { err ->
                if (err is CancellationException) throw err
                onState(
                    ApkMirrorSubmitState.Error(
                        appName = ready.appName,
                        message = err.message ?: context?.getString(app.pwhs.core.R.string.apkmirror_err_upload_failed) ?: "Upload failed",
                    )
                )
                return
            }

            if (finalResult.success) {
                if (context != null) {
                    ApkMirrorSubmissionHistory.recordSubmitted(
                        context = context,
                        md5s = ready.uploadableMd5s,
                        appName = ready.appName,
                        likelyReceivedOnTimeout = finalResult.likelyReceivedOnTimeout,
                        link = finalResult.link,
                    )
                }
                val localizedMsg = if (finalResult.likelyReceivedOnTimeout && context != null) {
                    context.getString(app.pwhs.core.R.string.apkmirror_upload_timeout_likely_received)
                } else {
                    finalResult.message
                }
                onState(
                    ApkMirrorSubmitState.Success(
                        appName = ready.appName,
                        message = localizedMsg,
                        link = finalResult.link,
                    )
                )
            } else {
                onState(
                    ApkMirrorSubmitState.Error(
                        appName = ready.appName,
                        message = finalResult.message,
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            onState(
                ApkMirrorSubmitState.Error(
                    appName = ready.appName,
                    message = t.message ?: "Unexpected error",
                )
            )
        } finally {
            ApkMirrorPackager.cleanup(ready.tempDir)
        }
    }

    suspend fun submit(
        context: Context,
        service: ApkMirrorService,
        target: ApkMirrorTarget,
        fullName: String,
        email: String,
        changes: String? = null,
        onState: (ApkMirrorSubmitState) -> Unit,
    ) {
        val ready = prepareAndCheck(context, service, target, onState) ?: return
        uploadPrepared(service, ready, fullName, email, changes, onState)
    }
}
