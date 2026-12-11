package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w600dp-h900dp-xhdpi")
class FontTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-font").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun bytes(f: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).f() }.toByteArray()

    /** A tiny but structurally valid TrueType font: name, OS/2, head, maxp and a format-4 character map. */
    private fun makeFont(family: String, style: String, weight: Int, italic: Boolean, ranges: List<IntRange>, collection: Boolean = false): ByteArray {
        fun utf16(s: String) = s.toByteArray(Charsets.UTF_16BE)
        val strings = listOf(1 to family, 2 to style, 4 to "$family $style", 5 to "Version 1.5", 13 to "Free to use")
        val name = bytes {
            writeShort(0); writeShort(strings.size); writeShort(6 + strings.size * 12)
            var off = 0
            strings.forEach { (id, s) -> val u = utf16(s); writeShort(3); writeShort(1); writeShort(0x409); writeShort(id); writeShort(u.size); writeShort(off); off += u.size }
            strings.forEach { write(utf16(it.second)) }
        }
        val os2 = bytes { writeShort(4); writeShort(0); writeShort(weight); repeat(29) { writeShort(0) }; writeShort(if (italic) 1 else 0); repeat(10) { writeShort(0) } }
        val head = bytes { repeat(44) { writeByte(0) }; writeShort(if (italic) 2 else 0); repeat(6) { writeByte(0) } }
        val maxp = bytes { writeInt(0x00010000); writeShort(321); repeat(26) { writeByte(0) } }
        val segs = ranges + listOf(0xFFFF..0xFFFF)
        val sub = bytes {
            writeShort(4); writeShort(16 + segs.size * 8); writeShort(0); writeShort(segs.size * 2); writeShort(0); writeShort(0); writeShort(0)
            segs.forEach { writeShort(it.last) }; writeShort(0)
            segs.forEach { writeShort(it.first) }
            segs.forEach { writeShort(if (it.first == 0xFFFF) 1 else (1 - it.first) and 0xFFFF) }
            segs.forEach { writeShort(0) }
        }
        val cmap = bytes { writeShort(0); writeShort(1); writeShort(3); writeShort(1); writeInt(12); write(sub) }
        val tables = listOf("OS/2" to os2, "cmap" to cmap, "head" to head, "maxp" to maxp, "name" to name)
        val headerSize = 12 + tables.size * 16 + (if (collection) 20 else 0)
        val shift = if (collection) 20 else 0
        return bytes {
            if (collection) { write("ttcf".toByteArray()); writeInt(0x00010000); writeInt(2); writeInt(20); writeInt(20) }
            writeInt(0x00010000); writeShort(tables.size); writeShort(0); writeShort(0); writeShort(0)
            var off = headerSize
            tables.forEach { (tag, d) -> write(tag.toByteArray()); writeInt(0); writeInt(off); writeInt(d.size); off += (d.size + 3) / 4 * 4 }
            tables.forEach { (_, d) -> write(d); repeat((4 - d.size % 4) % 4) { writeByte(0) } }
        }.also { check(shift == 0 || collection) }
    }

    private fun write(name: String, data: ByteArray) = File(dir, name).also { it.writeBytes(data) }

    @Test fun readsNamesStyleWeightAndScripts() {
        val f = write("a.ttf", makeFont("Test Sans", "Bold Italic", 700, true, listOf(0x20..0x7E, 0x410..0x44F, 0x5D0..0x5EA)))
        val i = FontInfo.read(f)!!
        assertEquals("Test Sans", i.family); assertEquals("Bold Italic", i.style); assertEquals("Test Sans Bold Italic", i.fullName)
        assertEquals(700, i.weight); assertTrue(i.italic); assertEquals(321, i.glyphs); assertEquals("Version 1.5", i.version); assertEquals("Free to use", i.license)
        assertEquals(listOf("Latin", "Hebrew", "Cyrillic").sorted(), i.scripts.sorted()); assertEquals("TrueType", i.format)
    }

    @Test fun aFontWithoutHebrewDoesNotClaimIt() {
        val i = FontInfo.read(write("b.ttf", makeFont("Latin Only", "Regular", 400, false, listOf(0x20..0x7E))))!!
        assertEquals(listOf("Latin"), i.scripts); assertFalse(i.italic)
    }

    @Test fun aCollectionIsReadFromItsFirstFace() {
        val i = FontInfo.read(write("c.ttc", makeFont("Pair", "Regular", 400, false, listOf(0x20..0x7E), collection = true)))
        assertNotNull(i); assertEquals("Pair", i!!.family); assertEquals(2, i.faces)
    }

    @Test fun garbageAndTruncatedFilesAreNotFonts() {
        assertNull(FontInfo.read(write("d.ttf", ByteArray(500) { it.toByte() })))
        assertNull(FontInfo.read(write("e.ttf", makeFont("X", "Y", 400, false, listOf(0x20..0x7E)).copyOf(80))))
        assertNull(FontInfo.read(File(dir, "missing.ttf")))
        assertTrue(FontInfo.isFont("X.OTF")); assertFalse(FontInfo.isFont("x.woff2"))
    }

    @Test fun theCollectionAddsOnlyRealFontsWithoutOverwriting() {
        val c = FontCollection(File(dir, "coll"))
        val f = write("a.ttf", makeFont("A", "Regular", 400, false, listOf(0x20..0x7E)))
        val one = c.add(f)!!; val two = c.add(f)!!
        assertEquals("a.ttf", one.name); assertEquals("a (2).ttf", two.name)
        assertNull(c.add(write("junk.ttf", ByteArray(200))))
        assertEquals(2, c.list().size); assertTrue(c.contains(f))
        assertTrue(c.remove(one)); assertEquals(1, c.list().size)
        assertFalse(c.remove(f)) // only files inside the collection can be removed
    }

    @Test fun theDialogShowsTheDetails() {
        val f = write("a.ttf", makeFont("Test Sans", "Regular", 400, false, listOf(0x20..0x7E, 0x5D0..0x5EA)))
        rule.setContent { DroidExplorerTheme { FontDialog(f.path, FontCollection(File(dir, "coll")), {}, {}) } }
        rule.onNodeWithTag("ft-family").assertExists(); rule.onNodeWithTag("ft-scripts").assertExists(); rule.onNodeWithTag("ft-preview").assertExists()
        rule.onNodeWithTag("ft-collection").assertExists()
    }

    @Test fun theDialogSaysWhenTheFileIsNotAFont() {
        val f = write("bad.ttf", ByteArray(300))
        rule.setContent { DroidExplorerTheme { FontDialog(f.path, FontCollection(File(dir, "coll")), {}, {}) } }
        rule.onNodeWithTag("ft-unreadable").assertExists()
    }
}
