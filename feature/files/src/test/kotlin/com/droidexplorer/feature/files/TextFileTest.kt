package com.droidexplorer.feature.files

import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TextFileTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-text").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun utf8WithBomAndCrlfRoundTripsUnchangedExceptTheEdit() {
        val f = File(dir, "a.txt")
        val original = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "שלום\r\nworld\r\n".toByteArray()
        f.writeBytes(original)
        val doc = TextFile.read(f)
        assertEquals("שלום\nworld\n", doc.text)
        assertTrue(doc.bom && doc.crlf); assertEquals("UTF-8", doc.charsetName)
        TextFile.write(f, doc.text, doc)
        assertArrayEquals(original, f.readBytes())
        TextFile.write(f, "שלום\nשם\n", doc)
        assertEquals("שלום\r\nשם\r\n", String(f.readBytes().copyOfRange(3, f.readBytes().size)))
        assertFalse(File(dir, "a.txt.saving").exists())
    }

    @Test fun hebrewWindows1255FilesAreReadAndWrittenInTheSameCode() {
        val f = File(dir, "old.txt")
        val cp = Charset.forName("windows-1255")
        f.writeBytes("שלום עולם\n".toByteArray(cp))
        val doc = TextFile.read(f)
        assertEquals("windows-1255", doc.charsetName)
        assertEquals("שלום עולם\n", doc.text)
        TextFile.write(f, doc.text + "x", doc)
        assertArrayEquals("שלום עולם\nx".toByteArray(cp), f.readBytes())
    }

    @Test fun findNextWrapsAndReplaceAllCountsIgnoringCase() {
        assertEquals(3, TextFile.findNext("ab Ab ab", "ab", 1))
        assertEquals(0, TextFile.findNext("ab Ab ab", "ab", 7))
        assertEquals(-1, TextFile.findNext("abc", "x", 0))
        assertEquals("x x x" to 3, TextFile.replaceAll("ab Ab AB", "ab", "x"))
        assertEquals("abc" to 0, TextFile.replaceAll("abc", "", "x"))
    }

    @Test fun onlySmallTextFilesAreEditable() {
        assertTrue(TextFile.canEdit(File(dir, "a.txt").apply { writeText("x") }))
        assertFalse(TextFile.canEdit(File(dir, "a.png").apply { writeText("x") }))
        assertFalse(TextFile.canEdit(File(dir, "big.txt").apply { java.io.RandomAccessFile(this, "rw").use { it.setLength(TextFile.MAX_BYTES + 1) } }))
    }
}
