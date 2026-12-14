package app.pwhs.universalinstaller.data.remote.apkmirror

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Live state of a user-initiated APKMirror upload tracked at process scope.
 */
sealed interface ApkMirrorUploadJobState {
    data class Running(
        val bytesSent: Long,
        val totalBytes: Long,
    ) : ApkMirrorUploadJobState

    data class Succeeded(
        val message: String,
        val likelyReceivedOnTimeout: Boolean = false,
    ) : ApkMirrorUploadJobState

    data class Failed(
        val message: String,
        val link: String? = null,
    ) : ApkMirrorUploadJobState
}

/**
 * Process-scoped coordinator for user-initiated APKMirror uploads.
 *
 * Keeps an explicitly confirmed upload alive in [appScope] even after the user dismisses
 * the submit bottom sheet or switches apps, reporting progress and completion via
 * [ApkMirrorUploadNotifier] and cleaning up temporary `apkm_*` folders in `finally`.
 */
class ApkMirrorUploadManager(
    private val service: ApkMirrorService,
    private val notifier: ApkMirrorUploadNotifier,
    private val appScope: CoroutineScope,
) {
    private val _uploads = MutableStateFlow<Map<String, ApkMirrorUploadJobState>>(emptyMap())
    val uploads: StateFlow<Map<String, ApkMirrorUploadJobState>> = _uploads.asStateFlow()

    private val runningJobs = ConcurrentHashMap<String, Job>()
    private val knownTargets = ConcurrentHashMap<String, ApkMirrorTarget>()
    private val openSheetKeys = ConcurrentHashMap.newKeySet<String>()

    private val _pendingOpenTarget = MutableStateFlow<ApkMirrorTarget?>(null)
    val pendingOpenTarget: StateFlow<ApkMirrorTarget?> = _pendingOpenTarget.asStateFlow()

    fun onSheetOpened(targetKey: String) {
        openSheetKeys.add(targetKey)
    }

    fun onSheetClosed(targetKey: String) {
        openSheetKeys.remove(targetKey)
    }

    fun requestOpenSheet(targetKey: String) {
        // Do not stack a second sheet if any APKMirror sheet is already visible,
        // and do not reopen the form if the finished result was already dismissed.
        if (openSheetKeys.isNotEmpty()) return
        if (_uploads.value[targetKey] == null) return
        knownTargets[targetKey]?.let { target ->
            _pendingOpenTarget.value = target
        }
    }

    fun consumePendingOpenTarget() {
        _pendingOpenTarget.value = null
    }

    fun targetKey(target: ApkMirrorTarget): String = when (target) {
        is ApkMirrorTarget.InstalledAppTarget -> "pkg:${target.packageName}"
        is ApkMirrorTarget.UriTarget -> "uri:${target.uri}"
    }

    fun isUploading(targetKey: String): Boolean =
        _uploads.value[targetKey] is ApkMirrorUploadJobState.Running

    /**
     * Starts an upload in [appScope]. Ownership of [tempDir] transfers to this manager,
     * which deletes [tempDir] in `finally` after the upload completes or is cancelled.
     */
    fun startUpload(
        target: ApkMirrorTarget,
        apkFiles: List<File>,
        tempDir: File?,
        fullName: String,
        email: String,
        changes: String?,
        uploadableMd5s: List<String> = emptyList(),
        context: android.content.Context? = null,
    ) {
        val targetKey = targetKey(target)
        val appName = target.appName
        knownTargets[targetKey] = target
        runningJobs.remove(targetKey)?.cancel()

        val totalBytes = apkFiles.sumOf { it.length().coerceAtLeast(0L) }
        val notifId = notifier.allocateProgressId()

        _uploads.update { it + (targetKey to ApkMirrorUploadJobState.Running(0L, totalBytes)) }
        notifier.notifyProgress(notifId, targetKey, target, 0L, totalBytes)

        val job = appScope.launch {
            try {
                val result = service.uploadApks(
                    apkFiles = apkFiles,
                    fullName = fullName,
                    email = email,
                    changes = changes,
                    onProgress = { sent, total ->
                        _uploads.update {
                            it + (targetKey to ApkMirrorUploadJobState.Running(sent, total))
                        }
                        notifier.notifyProgress(notifId, targetKey, target, sent, total)
                    },
                )

                result.fold(
                    onSuccess = { uploadRes ->
                        if (uploadRes.success) {
                            if (context != null && uploadableMd5s.isNotEmpty()) {
                                val pkgName = (target as? ApkMirrorTarget.InstalledAppTarget)?.packageName.orEmpty()
                                app.pwhs.core.network.apkmirror.ApkMirrorSubmissionHistory.recordSubmitted(
                                    context = context.applicationContext,
                                    md5s = uploadableMd5s,
                                    appName = target.appName,
                                    packageName = pkgName,
                                    versionName = target.versionName,
                                    likelyReceivedOnTimeout = uploadRes.likelyReceivedOnTimeout,
                                    link = uploadRes.link,
                                )
                            }
                            _uploads.update {
                                it + (targetKey to ApkMirrorUploadJobState.Succeeded(
                                    message = uploadRes.message,
                                    likelyReceivedOnTimeout = uploadRes.likelyReceivedOnTimeout,
                                ))
                            }
                            notifier.notifySuccess(
                                progressNotificationId = notifId,
                                targetKey = targetKey,
                                target = target,
                                message = uploadRes.message,
                                likelyReceivedOnTimeout = uploadRes.likelyReceivedOnTimeout,
                            )
                        } else {
                            _uploads.update {
                                it + (targetKey to ApkMirrorUploadJobState.Failed(uploadRes.message, uploadRes.link))
                            }
                            notifier.notifyError(notifId, targetKey, target, uploadRes.message, uploadRes.link)
                        }
                    },
                    onFailure = { err ->
                        if (err is CancellationException) throw err
                        Timber.w(err, "APKMirror background upload failed for %s", appName)
                        val msg = err.message ?: "Upload failed"
                        _uploads.update { it + (targetKey to ApkMirrorUploadJobState.Failed(msg)) }
                        notifier.notifyError(notifId, targetKey, target, msg)
                    },
                )
            } catch (ce: CancellationException) {
                notifier.cancelProgress(notifId)
                _uploads.update { it - targetKey }
                throw ce
            } finally {
                runningJobs.remove(targetKey)
                ApkMirrorPackager.cleanup(tempDir)
            }
        }
        runningJobs[targetKey] = job
    }

    fun cancelUpload(targetKey: String) {
        runningJobs.remove(targetKey)?.cancel()
    }

    fun clearFinished(targetKey: String) {
        val current = _uploads.value[targetKey]
        if (current !is ApkMirrorUploadJobState.Running) {
            _uploads.update { it - targetKey }
        }
    }
}
