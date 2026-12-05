package app.pwhs.core.network.drop

import app.pwhs.core.domain.model.SignatureIntel
import app.pwhs.core.domain.model.Verdict
import app.pwhs.core.network.VirusDetecJsonParser
import app.pwhs.core.network.optNullableString
import app.pwhs.core.network.optSafeString
import org.json.JSONArray
import org.json.JSONObject

data class DropPartUrl(
    val partNumber: Int,
    val url: String,
)

data class DropMultipartInfo(
    val uploadId: String = "",
    val partUrls: List<DropPartUrl> = emptyList(),
)

data class CompletedPart(
    val partNumber: Int,
    val etag: String,
)

data class DropPartSlice(
    val partNumber: Int,
    val offset: Long,
    val length: Long,
)

data class DropInitRequest(
    val fileName: String,
    val fileSize: Long,
    val sha256: String,
    val packageName: String = "",
    val appName: String = "",
    val versionName: String = "",
    val senderLabel: String = "",
)

data class DropInitResponse(
    val dropId: String,
    val pinCode: String,
    val uploadMode: String = UPLOAD_MODE_SINGLE_PUT,
    val partSizeBytes: Long = 0L,
    val uploadUrl: String = "",
    val multipart: DropMultipartInfo? = null,
    val expiresInSeconds: Int = 900,
) {
    val isMultipart: Boolean
        get() = uploadMode.equals(UPLOAD_MODE_MULTIPART, ignoreCase = true)

    companion object {
        const val UPLOAD_MODE_SINGLE_PUT = "SINGLE_PUT"
        const val UPLOAD_MODE_MULTIPART = "MULTIPART"
    }
}

data class DropResolveResponse(
    val dropId: String,
    val fileName: String,
    val fileSize: Long,
    val sha256: String,
    val packageName: String = "",
    val appName: String = "",
    val versionName: String = "",
    val downloadUrl: String,
    val expiresInSeconds: Int = 900,
    val verdict: Verdict? = null,
    val signatureIntel: SignatureIntel? = null,
)

object QuickDropJsonParser {
    fun parseInitResponse(json: JSONObject): DropInitResponse {
        val multipartObj = json.optJSONObject("multipart")
        val multipart = multipartObj?.let { mp ->
            val partsArr = mp.optJSONArray("part_urls") ?: JSONArray()
            val partUrls = buildList {
                for (i in 0 until partsArr.length()) {
                    val p = partsArr.optJSONObject(i) ?: continue
                    val partNumber = p.optInt("part_number", 0)
                    val url = p.optSafeString("url")
                    if (partNumber > 0 && url.isNotBlank()) {
                        add(DropPartUrl(partNumber = partNumber, url = url))
                    }
                }
            }
            DropMultipartInfo(
                uploadId = mp.optSafeString("upload_id"),
                partUrls = partUrls,
            )
        }
        return DropInitResponse(
            dropId = json.optSafeString("drop_id"),
            pinCode = json.optSafeString("pin_code"),
            uploadMode = json.optSafeString("upload_mode", DropInitResponse.UPLOAD_MODE_SINGLE_PUT),
            partSizeBytes = json.optLong("part_size_bytes", 0L),
            uploadUrl = json.optSafeString("upload_url"),
            multipart = multipart,
            expiresInSeconds = json.optInt("expires_in_seconds", 900),
        )
    }

    fun parseResolveResponse(json: JSONObject): DropResolveResponse {
        val verdictStr = json.optNullableString("verdict")
        return DropResolveResponse(
            dropId = json.optSafeString("drop_id"),
            fileName = json.optSafeString("file_name"),
            fileSize = json.optLong("file_size", 0L),
            sha256 = json.optSafeString("sha256"),
            packageName = json.optSafeString("package_name"),
            appName = json.optSafeString("app_name"),
            versionName = json.optSafeString("version_name"),
            downloadUrl = json.optSafeString("download_url"),
            expiresInSeconds = json.optInt("expires_in_seconds", 900),
            verdict = verdictStr?.let { Verdict.fromString(it) },
            signatureIntel = json.optJSONObject("signature_intel")?.let(VirusDetecJsonParser::parseSignatureIntel),
        )
    }

    /**
     * Computes the exact byte slice `(offset, length)` for a 1-indexed multipart chunk.
     */
    fun computePartSlice(
        totalBytes: Long,
        partSizeBytes: Long,
        partNumber: Int,
    ): DropPartSlice {
        require(totalBytes >= 0L) { "totalBytes must be >= 0 (was $totalBytes)" }
        require(partSizeBytes > 0L) { "partSizeBytes must be > 0 (was $partSizeBytes)" }
        require(partNumber >= 1) { "partNumber must be >= 1 (was $partNumber)" }
        val offset = (partNumber - 1).toLong() * partSizeBytes
        val remaining = (totalBytes - offset).coerceAtLeast(0L)
        val length = remaining.coerceAtMost(partSizeBytes)
        return DropPartSlice(partNumber = partNumber, offset = offset, length = length)
    }
}
