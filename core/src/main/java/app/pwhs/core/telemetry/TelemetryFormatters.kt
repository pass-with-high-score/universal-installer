package app.pwhs.core.telemetry

import java.util.Locale

/**
 * Pure formatting helpers for GA4 custom dimensions.
 *
 * GA4 custom dimensions only accept String values (numeric bundle values show up as `(not set)`),
 * and browser-downloaded duplicate filenames (e.g. `app.apk (1)`) must be normalized before logging.
 */
internal object TelemetryFormatters {

    private val DUPLICATE_SUFFIX_REGEX = Regex("""(\s*(\(\d+\)|\[\d+\]))+$""")
    private val KNOWN_FILE_TYPES = setOf("apk", "apks", "xapk", "apkm", "zip", "aab", "obb")

    fun normalizeFileType(raw: String): String {
        val cleaned = raw.trim()
            .replace(DUPLICATE_SUFFIX_REGEX, "")
            .trim()
            .lowercase(Locale.ROOT)
        if (cleaned.isEmpty()) return "other"

        val ext = cleaned
            .substringAfterLast('.', cleaned)
            .replace(DUPLICATE_SUFFIX_REGEX, "")
            .trim()
        return if (ext in KNOWN_FILE_TYPES) ext else "other"
    }

    /**
     * Maps Google Play Billing [com.android.billingclient.api.BillingClient.BillingResponseCode]
     * integer values to readable String tokens for the GA4 `error_code` custom dimension.
     */
    fun formatBillingErrorCode(code: Int): String = when (code) {
        -3 -> "BILLING_SERVICE_TIMEOUT"
        -2 -> "BILLING_FEATURE_NOT_SUPPORTED"
        -1 -> "BILLING_SERVICE_DISCONNECTED"
        0 -> "BILLING_OK"
        1 -> "BILLING_USER_CANCELED"
        2 -> "BILLING_SERVICE_UNAVAILABLE"
        3 -> "BILLING_UNAVAILABLE"
        4 -> "BILLING_ITEM_UNAVAILABLE"
        5 -> "BILLING_DEVELOPER_ERROR"
        6 -> "BILLING_ERROR"
        7 -> "BILLING_ITEM_ALREADY_OWNED"
        8 -> "BILLING_ITEM_NOT_OWNED"
        12 -> "BILLING_NETWORK_ERROR"
        else -> "BILLING_CODE_$code"
    }
}
