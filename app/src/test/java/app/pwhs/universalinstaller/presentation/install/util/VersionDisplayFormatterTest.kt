package app.pwhs.universalinstaller.presentation.install.util

import org.junit.Assert.assertEquals
import org.junit.Test

class VersionDisplayFormatterTest {

    @Test
    fun `formats versionName with versionCode`() {
        assertEquals("2.3.4 (62)", VersionDisplayFormatter.format("2.3.4", 62L))
    }

    @Test
    fun `prefixes v when requested and not already present`() {
        assertEquals("v2.3.4 (62)", VersionDisplayFormatter.format("2.3.4", 62L, prefixV = true))
        assertEquals("v2.3.4 (62)", VersionDisplayFormatter.format("v2.3.4", 62L, prefixV = true))
        assertEquals("V2.3.4 (62)", VersionDisplayFormatter.format("V2.3.4", 62L, prefixV = true))
    }

    @Test
    fun `omits non-positive or null versionCode`() {
        assertEquals("2.3.4", VersionDisplayFormatter.format("2.3.4", 0L))
        assertEquals("2.3.4", VersionDisplayFormatter.format("2.3.4", null))
        assertEquals("2.3.4", VersionDisplayFormatter.format("2.3.4", -1L))
    }

    @Test
    fun `uses fallback when versionName is blank`() {
        assertEquals("? (62)", VersionDisplayFormatter.format("", 62L, fallbackWhenBlank = "?"))
        assertEquals("?", VersionDisplayFormatter.format("  ", null, fallbackWhenBlank = "?"))
        assertEquals("(62)", VersionDisplayFormatter.format("", 62L))
        assertEquals("", VersionDisplayFormatter.format(null, null))
    }

    @Test
    fun `does not duplicate versionCode suffix`() {
        assertEquals("2.3.4 (62)", VersionDisplayFormatter.format("2.3.4 (62)", 62L))
    }
}
