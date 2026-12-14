package app.pwhs.core.network.apkmirror

import android.net.Uri
import java.io.File

/** Source target for an APKMirror submission flow. */
sealed interface ApkMirrorTarget {
    val appName: String
    val versionName: String

    data class InstalledAppTarget(
        val packageName: String,
        override val appName: String,
        override val versionName: String,
    ) : ApkMirrorTarget

    data class UriTarget(
        val uri: Uri,
        override val appName: String,
        override val versionName: String,
        val fileFormat: String = "APK",
    ) : ApkMirrorTarget
}

/**
 * Prepared list of `.apk` files (base APK first, OBBs excluded) ready for MD5 hashing and upload.
 *
 * [tempDir] is non-null only when temporary files were created under app cache and must be deleted
 * in `finally`. Installed app APK paths in `/data/app` are never marked as temp.
 */
data class PreparedApkBundle(
    val files: List<File>,
    val tempDir: File? = null,
)

data class ApkFileWithHash(
    val file: File,
    val md5: String,
    val sizeBytes: Long = file.length(),
    val isBase: Boolean = false,
)

data class ApkMirrorCheckItem(
    val md5: String,
    val status: String, // "uploadable", "dupe", "similar", "blacklisted"
    val uploadable: Boolean,
    val link: String? = null,
    val reason: String? = null,
) {
    val isDupeOrSimilar: Boolean
        get() = status == "dupe" || status == "similar"

    val isBlacklisted: Boolean
        get() = status == "blacklisted"
}

data class ApkMirrorUploadResult(
    val success: Boolean,
    val message: String,
    val link: String? = null,
    val likelyReceivedOnTimeout: Boolean = false,
)

/** Shared UI state for one-tap APKMirror submission on TV and Wear OS. */
sealed interface ApkMirrorSubmitState {
    data object Idle : ApkMirrorSubmitState

    data class Preparing(val appName: String) : ApkMirrorSubmitState

    data class Checking(
        val appName: String,
        val fileCount: Int,
        val totalBytes: Long,
    ) : ApkMirrorSubmitState

    /** Check succeeded and files are uploadable; awaiting contributor info confirmation (TV). */
    data class ReadyToSubmit(
        val appName: String,
        val fileCount: Int,
        val totalBytes: Long,
        val uploadableFiles: List<File>,
        val uploadableMd5s: List<String> = emptyList(),
        val tempDir: File? = null,
    ) : ApkMirrorSubmitState

    data class Uploading(
        val appName: String,
        val bytesSent: Long,
        val totalBytes: Long,
    ) : ApkMirrorSubmitState {
        val isProcessing: Boolean
            get() = totalBytes > 0L && bytesSent >= totalBytes

        val progressFraction: Float
            get() = if (totalBytes > 0L) (bytesSent.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

        val progressPercent: Int
            get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
    }

    data class Success(
        val appName: String,
        val message: String,
        val link: String? = null,
    ) : ApkMirrorSubmitState

    data class AlreadyExists(
        val appName: String,
        val link: String? = null,
    ) : ApkMirrorSubmitState

    data class NotUploadable(
        val appName: String,
        val reason: String,
    ) : ApkMirrorSubmitState

    data class Error(
        val appName: String,
        val message: String,
    ) : ApkMirrorSubmitState
}
