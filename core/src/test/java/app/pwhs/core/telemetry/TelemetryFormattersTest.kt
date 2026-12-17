package app.pwhs.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Test

class TelemetryFormattersTest {

    @Test
    fun normalizeFileType_handlesStandardExtensions() {
        assertEquals("apk", TelemetryFormatters.normalizeFileType("apk"))
        assertEquals("apk", TelemetryFormatters.normalizeFileType("MyApp.APK"))
        assertEquals("xapk", TelemetryFormatters.normalizeFileType("game_v2.xapk"))
        assertEquals("apks", TelemetryFormatters.normalizeFileType("bundle.apks"))
        assertEquals("apkm", TelemetryFormatters.normalizeFileType("split.apkm"))
        assertEquals("zip", TelemetryFormatters.normalizeFileType("archive.zip"))
        assertEquals("aab", TelemetryFormatters.normalizeFileType("release.aab"))
        assertEquals("obb", TelemetryFormatters.normalizeFileType("main.1.obb"))
    }

    @Test
    fun normalizeFileType_stripsBrowserDuplicateSuffixes() {
        assertEquals("apk", TelemetryFormatters.normalizeFileType("app.apk (1)"))
        assertEquals("apk", TelemetryFormatters.normalizeFileType("apk (1)"))
        assertEquals("apk", TelemetryFormatters.normalizeFileType("apk (2)"))
        assertEquals("xapk", TelemetryFormatters.normalizeFileType("game.XAPK (1) (2)"))
        assertEquals("apks", TelemetryFormatters.normalizeFileType("bundle.apks [1]"))
    }

    @Test
    fun normalizeFileType_mapsGarbageAndUnknownToOther() {
        assertEquals("other", TelemetryFormatters.normalizeFileType("1"))
        assertEquals("other", TelemetryFormatters.normalizeFileType("0"))
        assertEquals("other", TelemetryFormatters.normalizeFileType("6"))
        assertEquals("other", TelemetryFormatters.normalizeFileType("app.v1.2"))
        assertEquals("other", TelemetryFormatters.normalizeFileType(""))
        assertEquals("other", TelemetryFormatters.normalizeFileType("   "))
    }

    @Test
    fun formatBillingErrorCode_mapsKnownAndUnknownCodes() {
        assertEquals("BILLING_SERVICE_DISCONNECTED", TelemetryFormatters.formatBillingErrorCode(-1))
        assertEquals("BILLING_USER_CANCELED", TelemetryFormatters.formatBillingErrorCode(1))
        assertEquals("BILLING_UNAVAILABLE", TelemetryFormatters.formatBillingErrorCode(3))
        assertEquals("BILLING_ITEM_UNAVAILABLE", TelemetryFormatters.formatBillingErrorCode(4))
        assertEquals("BILLING_ERROR", TelemetryFormatters.formatBillingErrorCode(6))
        assertEquals("BILLING_NETWORK_ERROR", TelemetryFormatters.formatBillingErrorCode(12))
        assertEquals("BILLING_CODE_99", TelemetryFormatters.formatBillingErrorCode(99))
    }
}
