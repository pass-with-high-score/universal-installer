package app.pwhs.tv.presentation.receive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExternalApkIntakeTest {

    private fun createTempZip(entryNames: List<String>): File {
        val file = File.createTempFile("tv_intake_test_", ".zip")
        file.deleteOnExit()
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            for (name in entryNames) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(byteArrayOf(1, 2, 3))
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun isSupportedScheme_acceptsContentFileHttpHttps() {
        assertTrue(ExternalApkIntake.isSupportedScheme("content"))
        assertTrue(ExternalApkIntake.isSupportedScheme("file"))
        assertTrue(ExternalApkIntake.isSupportedScheme("http"))
        assertTrue(ExternalApkIntake.isSupportedScheme("https"))
        assertFalse(ExternalApkIntake.isSupportedScheme("ftp"))
        assertFalse(ExternalApkIntake.isSupportedScheme("smb"))
        assertFalse(ExternalApkIntake.isSupportedScheme(null))
    }

    @Test
    fun isLocalProxyHost_matchesLoopbackAddressesOnly() {
        assertTrue(ExternalApkIntake.isLocalProxyHost("127.0.0.1"))
        assertTrue(ExternalApkIntake.isLocalProxyHost("localhost"))
        assertTrue(ExternalApkIntake.isLocalProxyHost("::1"))
        assertTrue(ExternalApkIntake.isLocalProxyHost("[::1]"))
        assertFalse(ExternalApkIntake.isLocalProxyHost("192.168.1.5"))
        assertFalse(ExternalApkIntake.isLocalProxyHost("example.com"))
        assertFalse(ExternalApkIntake.isLocalProxyHost(null))
    }

    @Test
    fun containsNestedApkEntries_distinguishesZipBundlesFromApksAndPlainZips() {
        val bundleZip = createTempZip(listOf("base.apk", "split_config.arm64_v8a.apk"))
        val normalApk = createTempZip(listOf("AndroidManifest.xml", "classes.dex", "assets/helper.apk"))
        val plainZip = createTempZip(listOf("readme.txt", "notes/info.json"))
        try {
            assertTrue(ExternalApkIntake.containsNestedApkEntries(bundleZip))
            assertFalse(ExternalApkIntake.containsNestedApkEntries(normalApk))
            assertFalse(ExternalApkIntake.containsNestedApkEntries(plainZip))
        } finally {
            bundleZip.delete()
            normalApk.delete()
            plainZip.delete()
        }
    }
}
