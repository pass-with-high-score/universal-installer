package app.pwhs.universalinstaller.data.remote.apkmirror

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Official APKMirror REST API client.
 *
 * Policy compliance:
 * - Always attaches `User-Agent: UniversalInstaller/<versionName>`.
 * - Uses HTTP Basic Auth from build-time secrets (never logged).
 * - Only accesses `/wp-json/apkm/v1/apk_uploadable/` and `/wp-json/apkm/v1/upload/`.
 */
class ApkMirrorService(
    private val username: String,
    private val password: String,
    appVersionName: String,
    baseClient: OkHttpClient = OkHttpClient(),
) {
    private val userAgent = "UniversalInstaller/$appVersionName"
    private val basicAuth: String by lazy { Credentials.basic(username, password) }

    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(600, TimeUnit.SECONDS)
        .writeTimeout(600, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .addInterceptor { chain ->
            val req = chain.request().newBuilder()
                .header("User-Agent", userAgent)
                .header("Authorization", basicAuth)
                .header("Accept", "application/json")
                .build()
            chain.proceed(req)
        }
        .build()

    fun isConfigured(): Boolean = username.isNotBlank() && password.isNotBlank()

    suspend fun checkUploadable(md5s: List<String>): Result<Map<String, ApkMirrorCheckItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                check(isConfigured()) { "APKMirror API credentials are not configured" }
                val clean = md5s.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()
                require(clean.isNotEmpty()) { "At least one MD5 hash is required" }

                val combined = mutableMapOf<String, ApkMirrorCheckItem>()
                // APKMirror accepts at most 100 MD5 hashes per request.
                clean.chunked(MAX_MD5S_PER_REQUEST).forEach { chunk ->
                    val bodyJson = JSONObject().put("md5s", JSONArray(chunk)).toString()
                    val req = Request.Builder()
                        .url(URL_APK_UPLOADABLE)
                        .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
                        .build()

                    client.newCall(req).execute().use { resp ->
                        val raw = resp.body.string()
                        if (!resp.isSuccessful) {
                            val serverMsg = extractErrorMessage(raw)
                            error(serverMsg ?: "APKMirror HTTP ${resp.code}")
                        }
                        combined.putAll(parseCheckResponse(raw, chunk))
                    }
                }
                combined
            }
        }

    suspend fun uploadApks(
        apkFiles: List<File>,
        fullName: String,
        email: String,
        changes: String? = null,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<ApkMirrorUploadResult> = withContext(Dispatchers.IO) {
        runCatching {
            check(isConfigured()) { "APKMirror API credentials are not configured" }
            val trimmedName = fullName.trim()
            val trimmedEmail = email.trim()
            require(trimmedName.isNotEmpty()) { "Uploader name is required" }
            require(isValidEmail(trimmedEmail)) { "A valid uploader email address is required" }
            require(apkFiles.isNotEmpty()) { "At least one .apk file is required" }
            require(apkFiles.all { it.exists() && it.extension.equals("apk", ignoreCase = true) }) {
                "Only .apk files are supported by APKMirror"
            }

            val fieldName = if (apkFiles.size > 1) "file[]" else "file"
            val totalBytes = apkFiles.sumOf { it.length().coerceAtLeast(0L) }
            val sentCounter = AtomicLong(0L)

            val multipart = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
                apkFiles.forEach { file ->
                    val body = ProgressFileRequestBody(
                        file = file,
                        mediaType = APK_MEDIA_TYPE,
                        onBytesWritten = { delta ->
                            val current = sentCounter.addAndGet(delta).coerceAtMost(totalBytes)
                            onProgress(current, totalBytes)
                        },
                    )
                    addFormDataPart(fieldName, file.name, body)
                }
                addFormDataPart("fullname", fullName.trim())
                addFormDataPart("email", email.trim())
                if (!changes.isNullOrBlank()) {
                    addFormDataPart("changes", changes.trim())
                }
            }.build()

            val req = Request.Builder()
                .url(URL_UPLOAD)
                .post(multipart)
                .build()

            val call = client.newCall(req)
            try {
                val (raw, isSuccessful, code) = suspendCancellableCoroutine<Triple<String, Boolean, Int>> { cont ->
                    cont.invokeOnCancellation { call.cancel() }
                    call.enqueue(object : Callback {
                        override fun onFailure(call: Call, e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                        }

                        override fun onResponse(call: Call, response: Response) {
                            try {
                                response.use { resp ->
                                    val body = resp.body.string()
                                    if (cont.isActive) {
                                        cont.resume(Triple(body, resp.isSuccessful, resp.code))
                                    }
                                }
                            } catch (t: Throwable) {
                                if (cont.isActive) cont.resumeWithException(t)
                            }
                        }
                    })
                }
                parseUploadResponse(raw = raw, isSuccessful = isSuccessful, httpCode = code)
            } catch (e: SocketTimeoutException) {
                if (totalBytes > 0L && sentCounter.get() >= totalBytes) {
                    ApkMirrorUploadResult(
                        success = true,
                        message = "",
                        likelyReceivedOnTimeout = true,
                    )
                } else {
                    throw e
                }
            }
        }
    }

    private class ProgressFileRequestBody(
        private val file: File,
        private val mediaType: MediaType,
        private val onBytesWritten: (Long) -> Unit,
    ) : RequestBody() {
        override fun contentType(): MediaType = mediaType

        override fun contentLength(): Long = file.length()

        override fun writeTo(sink: BufferedSink) {
            val buffer = ByteArray(STREAM_BUFFER_SIZE)
            file.inputStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    sink.write(buffer, 0, read)
                    onBytesWritten(read.toLong())
                }
            }
        }
    }

    companion object {
        const val URL_APK_UPLOADABLE = "https://www.apkmirror.com/wp-json/apkm/v1/apk_uploadable/"
        const val URL_UPLOAD = "https://www.apkmirror.com/wp-json/apkm/v1/upload/"
        const val MAX_MD5S_PER_REQUEST = 100
        private const val STREAM_BUFFER_SIZE = 64 * 1024

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val APK_MEDIA_TYPE = "application/vnd.android.package-archive".toMediaType()

        internal fun parseCheckResponse(
            raw: String,
            requested: List<String>,
        ): Map<String, ApkMirrorCheckItem> {
            val out = mutableMapOf<String, ApkMirrorCheckItem>()
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return out

            fun parseObjectItem(md5: String, value: JSONObject) {
                val st = value.optString("status")
                    .ifBlank { value.optString("result") }
                    .lowercase()
                    .trim()
                val link = value.optString("link")
                    .ifBlank { value.optString("url") }
                    .ifBlank { null }
                val reason = value.optString("reason")
                    .ifBlank { value.optString("message") }
                    .ifBlank { null }
                out[md5] = ApkMirrorCheckItem(
                    md5 = md5,
                    status = st,
                    uploadable = st == "uploadable",
                    link = link,
                    reason = reason,
                )
            }

            fun parseArray(arr: JSONArray) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val md5 = item.optString("md5").trim().lowercase()
                    if (md5.isNotEmpty()) {
                        parseObjectItem(md5, item)
                    }
                }
            }

            if (trimmed.startsWith("[")) {
                parseArray(JSONArray(trimmed))
                return out
            }

            val root = JSONObject(trimmed)
            val dataArray = root.optJSONArray("data")
            if (dataArray != null) {
                parseArray(dataArray)
                return out
            }

            val obj = root.optJSONObject("data") ?: root
            for (md5 in requested) {
                if (!obj.has(md5)) continue
                val value = obj.get(md5)
                if (value is String) {
                    val st = value.lowercase().trim()
                    out[md5] = ApkMirrorCheckItem(
                        md5 = md5,
                        status = st,
                        uploadable = st == "uploadable",
                    )
                } else if (value is JSONObject) {
                    parseObjectItem(md5, value)
                }
            }
            return out
        }

        internal fun parseUploadResponse(
            raw: String,
            isSuccessful: Boolean,
            httpCode: Int,
        ): ApkMirrorUploadResult {
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            return if (obj != null) {
                val ok = obj.optBoolean("success", false)
                val rawDataStr = obj.optString("data").trim()
                val dataObj = obj.optJSONObject("data")
                    ?: rawDataStr.takeIf { it.startsWith("{") }?.let { runCatching { JSONObject(it) }.getOrNull() }
                val dataMsg = if (dataObj != null) {
                    val primary = dataObj.optString("result")
                        .ifBlank { dataObj.optString("message") }
                        .ifBlank { dataObj.optString("error") }
                    val filesArr = dataObj.optJSONArray("files")
                    val fileDetails = if (filesArr != null && filesArr.length() > 0) {
                        buildList {
                            for (i in 0 until filesArr.length()) {
                                val fObj = filesArr.optJSONObject(i) ?: continue
                                val fName = fObj.optString("name").trim()
                                val fRes = fObj.optString("result").trim()
                                if (fRes.isNotEmpty() && !fRes.equals("UPLOADOK", ignoreCase = true) && fRes != primary) {
                                    add(if (fName.isNotEmpty()) "$fName: $fRes" else fRes)
                                }
                            }
                        }
                    } else emptyList()
                    when {
                        primary.isNotBlank() && fileDetails.isNotEmpty() -> "$primary\n${fileDetails.joinToString("\n")}"
                        primary.isNotBlank() -> primary
                        fileDetails.isNotEmpty() -> fileDetails.joinToString("\n")
                        else -> ""
                    }
                } else {
                    rawDataStr
                }
                val rawMsg = obj.optString("message")
                    .ifBlank { dataMsg }
                    .ifBlank { obj.optString("error") }
                    .ifBlank { if (ok) "UPLOADOK" else "Upload failed (HTTP $httpCode)" }
                val (cleanText, extractedLink) = sanitizeHtmlMessage(rawMsg)
                ApkMirrorUploadResult(
                    success = ok,
                    message = cleanText.ifBlank { if (ok) "UPLOADOK" else "Upload failed (HTTP $httpCode)" },
                    link = extractedLink,
                )
            } else {
                val ok = isSuccessful && raw.contains("UPLOADOK")
                ApkMirrorUploadResult(
                    success = ok,
                    message = if (ok) "UPLOADOK" else "Upload failed (HTTP $httpCode)",
                )
            }
        }

        private val EMAIL_REGEX = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")
        fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(email.trim())

        private val HREF_REGEX = Regex("""href\s*=\s*["'](https?://[^"']+)["']""", RegexOption.IGNORE_CASE)
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val WHITESPACE_REGEX = Regex("""\s+""")

        /**
         * Strips HTML tags (e.g., `<a href="...">Title</a>`) from APKMirror server messages
         * and extracts the first HTTP(S) link so the UI can show clean prose + a clickable button.
         */
        internal fun sanitizeHtmlMessage(raw: String): Pair<String, String?> {
            val link = HREF_REGEX.find(raw)?.groupValues?.getOrNull(1)
                ?.replace("&amp;", "&")
            val stripped = raw
                .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
                .replace(HTML_TAG_REGEX, "")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#039;", "'")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&#8217;", "'")
                .replace("&nbsp;", " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            return stripped to link
        }

        private fun extractErrorMessage(raw: String): String? {
            val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            return obj.optString("message")
                .ifBlank { obj.optString("data") }
                .ifBlank { obj.optString("error") }
                .ifBlank { null }
        }
    }
}
