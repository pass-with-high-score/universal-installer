package app.pwhs.universalinstaller.data.remote.apkmirror

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ApkMirrorTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun computeMd5Hex_matchesKnownVector() {
        val input = ByteArrayInputStream("hello world".toByteArray(Charsets.UTF_8))
        assertEquals("5eb63bbbe01eeed093cb22bb8f5acdc3", ApkHashUtils.computeMd5Hex(input))
    }

    @Test
    fun extractBundleApks_ordersBaseFirstAndSkipsObbAndNonApk() {
        val archive = tempFolder.newFile("sample.xapk")
        ZipOutputStream(archive.outputStream()).use { zos ->
            fun addEntry(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray())
                zos.closeEntry()
            }
            addEntry("manifest.json", "{}")
            addEntry("Android/obb/com.example/main.1.com.example.obb", "obb-bytes")
            addEntry("split_config.arm64_v8a.apk", "arm64")
            addEntry("config.en.apk", "en")
            addEntry("base.apk", "base")
        }

        val workRoot = tempFolder.newFolder("cache")
        val bundle = ApkMirrorPackager.extractBundleApks(archive, workRoot)
        try {
            assertEquals(3, bundle.files.size)
            assertEquals("base.apk", bundle.files.first().name)
            assertTrue(bundle.files.all { it.extension == "apk" })
            assertTrue(bundle.files.none { it.name.endsWith(".obb") })
            assertTrue(bundle.tempDir?.exists() == true)
        } finally {
            ApkMirrorPackager.cleanup(bundle.tempDir)
            assertFalse(bundle.tempDir?.exists() == true)
        }
    }

    @Test
    fun parseCheckResponse_handlesAllStatuses() {
        val md5Uploadable = "0123456789abcdef0123456789abcdef"
        val md5Dupe = "fedcba9876543210fedcba9876543210"
        val md5Similar = "11111111111111111111111111111111"
        val md5Blacklisted = "22222222222222222222222222222222"

        val json = """
            {
              "data": {
                "$md5Uploadable": "uploadable",
                "$md5Dupe": {
                  "status": "dupe",
                  "link": "https://www.apkmirror.com/apk/example/app/"
                },
                "$md5Similar": {
                  "result": "similar",
                  "url": "https://www.apkmirror.com/apk/example/similar/"
                },
                "$md5Blacklisted": {
                  "status": "blacklisted",
                  "reason": "Paid app not allowed"
                }
              }
            }
        """.trimIndent()

        val parsed = ApkMirrorService.parseCheckResponse(
            raw = json,
            requested = listOf(md5Uploadable, md5Dupe, md5Similar, md5Blacklisted),
        )

        val item1 = parsed.getValue(md5Uploadable)
        assertTrue(item1.uploadable)
        assertEquals("uploadable", item1.status)
        assertNull(item1.link)

        val item2 = parsed.getValue(md5Dupe)
        assertFalse(item2.uploadable)
        assertTrue(item2.isDupeOrSimilar)
        assertEquals("https://www.apkmirror.com/apk/example/app/", item2.link)

        val item3 = parsed.getValue(md5Similar)
        assertFalse(item3.uploadable)
        assertTrue(item3.isDupeOrSimilar)
        assertEquals("https://www.apkmirror.com/apk/example/similar/", item3.link)

        val item4 = parsed.getValue(md5Blacklisted)
        assertFalse(item4.uploadable)
        assertTrue(item4.isBlacklisted)
        assertEquals("Paid app not allowed", item4.reason)
    }

    @Test
    fun parseCheckResponse_handlesTopLevelJsonArrayFromLiveApi() {
        val md5 = "440fef6326df797633a5f35ed755b1eb"
        val json = """
            [
              {
                "md5": "$md5",
                "status": "dupe",
                "link": "https:\/\/www.apkmirror.com\/apk\/cloudflare\/1-1-1-1-faster-safer-internet\/",
                "title": "1.1.1.1 + WARP"
              }
            ]
        """.trimIndent()

        val parsed = ApkMirrorService.parseCheckResponse(raw = json, requested = listOf(md5))
        val item = parsed.getValue(md5)
        assertFalse(item.uploadable)
        assertTrue(item.isDupeOrSimilar)
        assertEquals("https://www.apkmirror.com/apk/cloudflare/1-1-1-1-faster-safer-internet/", item.link)
    }

    @Test
    fun parseUploadResponse_handlesSuccessAndFailure() {
        val ok = ApkMirrorService.parseUploadResponse(
            raw = """{"success": true, "data": "UPLOADOK"}""",
            isSuccessful = true,
            httpCode = 200,
        )
        assertTrue(ok.success)
        assertEquals("UPLOADOK", ok.message)

        val splitOk = ApkMirrorService.parseUploadResponse(
            raw = """{"success":true,"data":{"result":"UPLOADOK","files":[{"name":"base.apk","result":"UPLOADOK"}]}}""",
            isSuccessful = true,
            httpCode = 200,
        )
        assertTrue(splitOk.success)
        assertEquals("UPLOADOK", splitOk.message)

        val fail = ApkMirrorService.parseUploadResponse(
            raw = """{"success": false, "data": "Invalid APK signature"}""",
            isSuccessful = false,
            httpCode = 400,
        )
        assertFalse(fail.success)
        assertEquals("Invalid APK signature", fail.message)

        val htmlFail = ApkMirrorService.parseUploadResponse(
            raw = """{"success": false, "data": "Thanks, but we already have a similar APK on the website: <a href=\"https://www.apkmirror.com/apk/samsung/\">Samsung Accessibility 14.1</a>!"}""",
            isSuccessful = false,
            httpCode = 400,
        )
        assertFalse(htmlFail.success)
        assertEquals(
            "Thanks, but we already have a similar APK on the website: Samsung Accessibility 14.1!",
            htmlFail.message,
        )
        assertEquals("https://www.apkmirror.com/apk/samsung/", htmlFail.link)
    }
}
