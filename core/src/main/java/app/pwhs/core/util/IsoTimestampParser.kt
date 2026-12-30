package app.pwhs.core.util

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * API-24-compatible ISO-8601 timestamp parser (avoids `java.time.Instant` which requires API 26
 * without core library desugaring).
 */
object IsoTimestampParser {
    private val FRACTIONAL_SECONDS = Regex("\\.\\d+(?=[Z+-])")
    private val OFFSET_COLON = Regex("([+-]\\d{2}):(\\d{2})$")

    fun parseToEpochMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val trimmed = iso.trim()
            .replace(FRACTIONAL_SECONDS, "")
            .replace(OFFSET_COLON, "$1$2")
        val pattern = when {
            trimmed.endsWith("Z") -> "yyyy-MM-dd'T'HH:mm:ss'Z'"
            trimmed.contains('+') || trimmed.lastIndexOf('-') > 10 -> "yyyy-MM-dd'T'HH:mm:ssZ"
            else -> "yyyy-MM-dd'T'HH:mm:ss"
        }
        return runCatching {
            SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }.parse(trimmed)?.time
        }.getOrNull()
    }
}
