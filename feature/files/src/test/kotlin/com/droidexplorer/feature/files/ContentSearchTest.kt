package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ContentSearchTest {
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("de-content").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun item(f: File) = StorageItem(f.path, f.name, f.isDirectory, f.length(), f.lastModified(), false)

    private fun zipWith(name: String, entry: String, xml: String): File {
        val f = File(dir, name)
        ZipOutputStream(f.outputStream()).use { z -> z.putNextEntry(ZipEntry(entry)); z.write(xml.toByteArray()); z.closeEntry() }
        return f
    }

    @Test fun textFilesAreSearchedCaseInsensitively() {
        val f = File(dir, "n.txt").apply { writeText("Quarterly Budget, שלום עולם") }
        assertTrue(ContentSearch.containsAll(item(f), listOf("budget", "quarterly")))
        assertTrue(ContentSearch.containsAll(item(f), listOf("עולם")))
        assertFalse(ContentSearch.containsAll(item(f), listOf("budget", "missing")))
    }

    @Test fun docxAndOdtTextIsFoundButTagsAreNot() {
        val docx = zipWith("a.docx", "word/document.xml", "<w:document><w:p><w:r><w:t>Hello &amp; welcome</w:t></w:r></w:p></w:document>")
        assertTrue(ContentSearch.containsAll(item(docx), listOf("hello & welcome")))
        assertFalse(ContentSearch.containsAll(item(docx), listOf("w:document")))
        val odt = zipWith("a.odt", "content.xml", "<office:text><text:p>Invoice 42</text:p></office:text>")
        assertTrue(ContentSearch.containsAll(item(odt), listOf("invoice")))
    }

    @Test fun unsupportedLargeOrBrokenFilesDoNotMatch() {
        val png = File(dir, "x.png").apply { writeText("budget") }
        assertFalse(ContentSearch.containsAll(item(png), listOf("budget")))
        val bad = File(dir, "bad.docx").apply { writeText("budget") }
        assertFalse(ContentSearch.containsAll(item(bad), listOf("budget")))
        val big = File(dir, "big.txt").apply { RandomAccessFileLength(this) }
        assertFalse(ContentSearch.containsAll(item(big), listOf("a")))
        assertFalse(ContentSearch.containsAll(item(dir), listOf("a")))
    }

    @Test fun cancellingStopsTheScan() {
        val f = File(dir, "n.txt").apply { writeText("budget") }
        assertFalse(ContentSearch.containsAll(item(f), listOf("budget")) { false })
    }

    @Suppress("FunctionName")
    private fun RandomAccessFileLength(f: File) { java.io.RandomAccessFile(f, "rw").use { it.setLength(ContentSearch.MAX_TEXT_BYTES + 1) } }
}
