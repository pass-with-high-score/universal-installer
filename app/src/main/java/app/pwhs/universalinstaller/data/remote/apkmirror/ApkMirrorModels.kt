package app.pwhs.universalinstaller.data.remote.apkmirror

import android.net.Uri
import java.io.File

/**
 * Source target for an APKMirror submission flow.
 */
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
 * in `finally` / `onDispose`. Installed app APK paths in `/data/app` are never marked as temp.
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
