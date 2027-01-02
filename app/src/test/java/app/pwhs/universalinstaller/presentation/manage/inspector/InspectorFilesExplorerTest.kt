package app.pwhs.universalinstaller.presentation.manage.inspector

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class InspectorFilesExplorerTest {

    private fun createTempZip(entries: Map<String, ByteArray>, includeDirs: Boolean = false): File {
        val file = File.createTempFile("inspector_files_test_", ".apk")
        file.deleteOnExit()
        ZipOutputStream(FileOutputStream(file)).use { zos ->
            if (includeDirs) {
                zos.putNextEntry(ZipEntry("assets/"))
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("res/drawable/"))
                zos.closeEntry()
            }
            for ((name, bytes) in entries) {
                val entry = ZipEntry(name)
                zos.putNextEntry(entry)
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return file
    }

    @Test
    fun loadEntries_skipsDirectoriesAndTraversal_andSortsByPath() {
        val zip = createTempZip(
            entries = linkedMapOf(
                "res/drawable/ic_logo.png" to byteArrayOf(1, 2, 3),
                "assets/config.json" to "{}".toByteArray(Charsets.UTF_8),
                "../evil.txt" to "bad".toByteArray(Charsets.UTF_8),
                "foo/../bar.txt" to "bad".toByteArray(Charsets.UTF_8),
                "classes.dex" to byteArrayOf(0x64, 0x65, 0x78),
            ),
            includeDirs = true,
        )
        try {
            val loaded = InspectorFilesExplorer.loadEntries(zip)
            assertEquals(
                listOf("assets/config.json", "classes.dex", "res/drawable/ic_logo.png"),
                loaded.map { it.path },
            )
            assertEquals("assets", loaded[0].parentDir)
            assertEquals("config.json", loaded[0].name)
            assertEquals("", loaded[1].parentDir)
            assertEquals("res/drawable", loaded[2].parentDir)
        } finally {
            zip.delete()
        }
    }

    @Test
    fun buildDirectoryNodes_accumulatesRecursiveCountsAndOrdersFoldersFirst() {
        val zip = createTempZip(
            mapOf(
                "zebra.txt" to ByteArray(10),
                "alpha.txt" to ByteArray(5),
                "res/drawable/a.png" to ByteArray(20),
                "res/drawable/b.png" to ByteArray(30),
                "res/layout/main.xml" to ByteArray(40),
                "assets/info.json" to ByteArray(15),
            )
        )
        try {
            val entries = InspectorFilesExplorer.loadEntries(zip)
            val rootNodes = InspectorFilesExplorer.buildDirectoryNodes(entries, "")
            assertEquals(4, rootNodes.size)

            val assetsFolder = rootNodes[0] as ArchiveTreeNode.Folder
            assertEquals("assets", assetsFolder.name)
            assertEquals(1, assetsFolder.fileCount)
            assertEquals(15L, assetsFolder.totalBytes)

            val resFolder = rootNodes[1] as ArchiveTreeNode.Folder
            assertEquals("res", resFolder.name)
            assertEquals(3, resFolder.fileCount)
            assertEquals(90L, resFolder.totalBytes)

            assertEquals("alpha.txt", (rootNodes[2] as ArchiveTreeNode.FileEntry).entry.name)
            assertEquals("zebra.txt", (rootNodes[3] as ArchiveTreeNode.FileEntry).entry.name)

            val resChildren = InspectorFilesExplorer.buildDirectoryNodes(entries, "res")
            assertEquals(2, resChildren.size)
            assertEquals("drawable", (resChildren[0] as ArchiveTreeNode.Folder).name)
            assertEquals("layout", (resChildren[1] as ArchiveTreeNode.Folder).name)
        } finally {
            zip.delete()
        }
    }

    @Test
    fun filterEntries_andBreadcrumbs_workAsExpected() {
        val zip = createTempZip(
            mapOf(
                "assets/hello.txt" to ByteArray(4),
                "res/raw/hello_world.json" to ByteArray(8),
                "classes.dex" to ByteArray(12),
            )
        )
        try {
            val entries = InspectorFilesExplorer.loadEntries(zip)
            assertTrue(InspectorFilesExplorer.filterEntries(entries, "   ").isEmpty())
            val matches = InspectorFilesExplorer.filterEntries(entries, "HELLO")
            assertEquals(listOf("assets/hello.txt", "res/raw/hello_world.json"), matches.map { it.path })

            assertEquals(listOf("" to "/"), InspectorFilesExplorer.breadcrumbs(""))
            assertEquals(
                listOf("" to "/", "res" to "res", "res/drawable" to "drawable"),
                InspectorFilesExplorer.breadcrumbs("res/drawable/"),
            )
        } finally {
            zip.delete()
        }
    }

    @Test
    fun classifyPreview_identifiesKnownTypes() {
        assertEquals(EntryPreviewKind.Image, InspectorFilesExplorer.classifyPreview("res/drawable/ic.PNG"))
        assertEquals(EntryPreviewKind.Image, InspectorFilesExplorer.classifyPreview("res/mipmap/icon.webp"))
        assertEquals(EntryPreviewKind.BinaryXml, InspectorFilesExplorer.classifyPreview("AndroidManifest.xml"))
        assertEquals(EntryPreviewKind.Text, InspectorFilesExplorer.classifyPreview("assets/data.json"))
        assertEquals(EntryPreviewKind.Text, InspectorFilesExplorer.classifyPreview("META-INF/MANIFEST.MF"))
        assertEquals(EntryPreviewKind.Text, InspectorFilesExplorer.classifyPreview("META-INF/services/com.example.Foo"))
        assertEquals(EntryPreviewKind.Binary, InspectorFilesExplorer.classifyPreview("lib/arm64-v8a/libapp.so"))
        assertEquals(EntryPreviewKind.Binary, InspectorFilesExplorer.classifyPreview("classes.dex"))
    }

    @Test
    fun readPreview_handlesUtf8TruncationPlainXmlAndBinaryHexDump() {
        val largeText = "A".repeat(InspectorFilesExplorer.MAX_TEXT_PREVIEW_BYTES + 128)
        val plainXml = "<?xml version=\"1.0\"?><root><item/></root>"
        val binaryBytes = byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 0x02, 0x01)
        val zip = createTempZip(
            mapOf(
                "assets/small.txt" to "hello world".toByteArray(Charsets.UTF_8),
                "assets/large.txt" to largeText.toByteArray(Charsets.UTF_8),
                "assets/plain.xml" to plainXml.toByteArray(Charsets.UTF_8),
                "lib/arm64-v8a/libtest.so" to binaryBytes,
            )
        )
        try {
            val small = InspectorFilesExplorer.readPreview(zip, "assets/small.txt") as EntryPreviewResult.TextContent
            assertEquals("hello world", small.text)
            assertFalse(small.truncated)
            assertFalse(small.decodedFromBinaryXml)

            val large = InspectorFilesExplorer.readPreview(zip, "assets/large.txt") as EntryPreviewResult.TextContent
            assertTrue(large.truncated)
            assertEquals(InspectorFilesExplorer.MAX_TEXT_PREVIEW_CHARS, large.text.length)

            val xml = InspectorFilesExplorer.readPreview(zip, "assets/plain.xml") as EntryPreviewResult.TextContent
            assertEquals(plainXml, xml.text)
            assertFalse(xml.decodedFromBinaryXml)

            val bin = InspectorFilesExplorer.readPreview(zip, "lib/arm64-v8a/libtest.so") as EntryPreviewResult.BinarySummary
            assertTrue(bin.hexPreview.contains("7F 45 4C 46 02 01"))
            assertTrue(bin.hexPreview.contains("|.ELF..|"))
        } finally {
            zip.delete()
        }
    }

    @Test
    fun extractEntryToStream_copiesExactBytes() {
        val payload = ByteArray(1024 * 100) { idx -> (idx % 251).toByte() }
        val zip = createTempZip(mapOf("assets/blob.bin" to payload))
        try {
            val out = ByteArrayOutputStream()
            val written = InspectorFilesExplorer.extractEntryToStream(zip, "assets/blob.bin", out)
            assertEquals(payload.size.toLong(), written)
            assertArrayEquals(payload, out.toByteArray())
        } finally {
            zip.delete()
        }
    }
}
