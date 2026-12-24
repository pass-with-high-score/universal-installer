package app.pwhs.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import timber.log.Timber
import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * Direct OkHttp streaming uploader for presigned R2 PUT URLs (both single-PUT and multipart slices).
 * Streams in 128 KB chunks straight from [File] / [RandomAccessFile] to Okio's [BufferedSink]
 * with zero full-file buffering in memory, reporting progress and honoring coroutine cancellation.
 */
internal object BinaryUploadClient {
    private const val BUFFER_SIZE_BYTES = 128 * 1024
    private const val DEFAULT_CONTENT_TYPE = "application/vnd.android.package-archive"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.MINUTES)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    suspend fun putFile(
        uploadUrl: String,
        file: File,
        contentType: String = DEFAULT_CONTENT_TYPE,
        headers: Map<String, String> = emptyMap(),
        onProgress: (Int) -> Unit = {},
    ): Result<Unit> {
        val totalLength = file.length()
        var lastReportedPct = -1
        return putFileSlice(
            uploadUrl = uploadUrl,
            file = file,
            offset = 0L,
            length = totalLength,
            contentType = contentType,
            headers = headers,
            onBytesTransferred = { uploaded ->
                if (totalLength > 0L) {
                    val pct = ((uploaded * 100L) / totalLength).toInt().coerceIn(0, 100)
                    if (pct != lastReportedPct) {
                        lastReportedPct = pct
                        if (pct % 20 == 0 || pct == 1) {
                            Timber.d("BinaryUpload: progress=$pct% ($uploaded/${totalLength}B)")
                        }
                        onProgress(pct)
                    }
                }
            },
        ).map { }
    }

    /**
     * Streams a bounded `[offset, offset + length)` byte slice of [file] to [uploadUrl] via HTTP PUT
     * and returns the `ETag` response header (trimmed, or empty string if absent).
     */
    suspend fun putFileSlice(
        uploadUrl: String,
        file: File,
        offset: Long,
        length: Long,
        contentType: String = DEFAULT_CONTENT_TYPE,
        headers: Map<String, String> = emptyMap(),
        onBytesTransferred: (Long) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(offset >= 0L) { "Upload slice offset must be >= 0 (was $offset)" }
            require(length >= 0L) { "Upload slice length must be >= 0 (was $length)" }
            val startMs = System.currentTimeMillis()
            Timber.d(
                "BinaryUpload: starting PUT slice offset=$offset length=${length}B to ${uploadUrl.substringBefore('?')}"
            )
            val mediaType = contentType.ifBlank { DEFAULT_CONTENT_TYPE }.toMediaType()
            val body = object : RequestBody() {
                override fun contentType() = mediaType
                override fun contentLength() = length
                override fun writeTo(sink: BufferedSink) {
                    if (length == 0L) {
                        onBytesTransferred(0L)
                        return
                    }
                    val buffer = ByteArray(BUFFER_SIZE_BYTES)
                    var remaining = length
                    var uploaded = 0L
                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(offset)
                        while (remaining > 0L) {
                            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = raf.read(buffer, 0, toRead)
                            if (read <= 0) {
                                throw EOFException(
                                    "Unexpected EOF while streaming slice offset=$offset remaining=$remaining"
                                )
                            }
                            sink.write(buffer, 0, read)
                            remaining -= read
                            uploaded += read
                            onBytesTransferred(uploaded)
                        }
                    }
                }
            }
            val request = Request.Builder()
                .url(uploadUrl)
                .apply {
                    headers.forEach { (key, value) -> header(key, value) }
                }
                .put(body)
                .build()
            val call = client.newCall(request)
            val cancelHandle = coroutineContext[Job]?.invokeOnCompletion { cause ->
                if (cause != null) {
                    Timber.d("BinaryUpload: cancelled (${cause.javaClass.simpleName})")
                    call.cancel()
                }
            }
            try {
                call.execute().use { response ->
                    val elapsedMs = System.currentTimeMillis() - startMs
                    Timber.d("BinaryUpload: HTTP ${response.code} in ${elapsedMs}ms")
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Binary upload failed with HTTP ${response.code}")
                    }
                    response.header("ETag")?.trim().orEmpty()
                }
            } finally {
                cancelHandle?.dispose()
            }
        }.onFailure { err ->
            Timber.w(err, "BinaryUpload: slice failed")
        }
    }
}
