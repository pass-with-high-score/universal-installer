package app.pwhs.core.install

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BaseApkExtractorTest {

    @Test
    fun `returns single density split when only one is present`() {
        val names = listOf("base.apk", "split_config.vi.apk", "split_config.xxhdpi.apk", "split_config.arm64_v8a.apk")
        assertEquals("split_config.xxhdpi.apk", BaseApkExtractor.selectBestDensitySplitName(names, 420))
    }

    @Test
    fun `picks smallest density at or above device dpi`() {
        val names = listOf(
            "split_config.mdpi.apk",
            "split_config.hdpi.apk",
            "split_config.xhdpi.apk",
            "split_config.xxhdpi.apk",
            "split_config.xxxhdpi.apk",
        )
        assertEquals("split_config.xxhdpi.apk", BaseApkExtractor.selectBestDensitySplitName(names, 420))
        assertEquals("split_config.xxxhdpi.apk", BaseApkExtractor.selectBestDensitySplitName(names, 560))
        assertEquals("split_config.xhdpi.apk", BaseApkExtractor.selectBestDensitySplitName(names, 320))
    }

    @Test
    fun `falls back to highest available density when all are below device dpi`() {
        val names = listOf("config.hdpi.apk", "config.xhdpi.apk")
        assertEquals("config.xhdpi.apk", BaseApkExtractor.selectBestDensitySplitName(names, 480))
    }

    @Test
    fun `returns null when no density split is present`() {
        val names = listOf("base.apk", "split_config.en.apk", "split_config.arm64_v8a.apk")
        assertNull(BaseApkExtractor.selectBestDensitySplitName(names, 420))
    }
}
