package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.droidexplorer.feature.files.MediaTags.Field

class Id3TagsTest {
    private lateinit var dir: File
    private val audio = ByteArray(500) { (it % 251).toByte() }
    @Before fun setUp() { dir = Files.createTempDirectory("de-id3").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun frame(id: String, body: ByteArray) =
        id.toByteArray() + byteArrayOf(0, 0, (body.size shr 8).toByte(), body.size.toByte(), 0, 0) + body

    private fun mp3(name: String, vararg frames: ByteArray): File {
        val body = frames.fold(ByteArray(0)) { a, b -> a + b }
        val h = byteArrayOf(73, 68, 51, 3, 0, 0, (body.size shr 21 and 127).toByte(), (body.size shr 14 and 127).toByte(), (body.size shr 7 and 127).toByte(), (body.size and 127).toByte())
        return File(dir, name).apply { writeBytes(h + body + audio) }
    }

    @Test fun readsExistingTextFrames() {
        val f = mp3("a.mp3", frame("TIT2", byteArrayOf(0) + "Old title".toByteArray()), frame("TPE1", byteArrayOf(0) + "Band".toByteArray()))
        val r = Id3Tags.read(f)!!
        assertEquals("Old title", r[Field.TITLE]); assertEquals("Band", r[Field.ARTIST]); assertEquals("", r[Field.ALBUM])
    }

    @Test fun writingKeepsOtherFramesAndTheAudioAndMakesABackup() {
        val cover = byteArrayOf(0, 1, 2, 3, 4, 5)
        val f = mp3("b.mp3", frame("TIT2", byteArrayOf(0) + "x".toByteArray()), frame("APIC", cover))
        assertTrue(Id3Tags.write(f, mapOf(Field.TITLE to "שיר חדש", Field.ALBUM to "Album")))
        assertTrue(File(dir, "b (original).mp3").exists())
        val r = Id3Tags.read(f)!!
        assertEquals("שיר חדש", r[Field.TITLE]); assertEquals("Album", r[Field.ALBUM])
        val bytes = f.readBytes()
        assertArrayEquals(audio, bytes.copyOfRange(bytes.size - audio.size, bytes.size))
        assertTrue(String(bytes, Charsets.ISO_8859_1).contains("APIC"))
    }

    @Test fun anMp3WithoutATagGetsOne() {
        val f = File(dir, "c.mp3").apply { writeBytes(audio) }
        assertEquals("", Id3Tags.read(f)!![Field.TITLE])
        assertTrue(Id3Tags.write(f, mapOf(Field.ARTIST to "Me")))
        assertEquals("Me", Id3Tags.read(f)!![Field.ARTIST])
        val bytes = f.readBytes()
        assertArrayEquals(audio, bytes.copyOfRange(bytes.size - audio.size, bytes.size))
    }

    @Test fun otherFormatsAreLeftAlone() {
        val f = File(dir, "d.flac").apply { writeBytes(audio) }
        assertNull(Id3Tags.read(f))
        assertFalse(Id3Tags.write(f, mapOf(Field.TITLE to "x")))
    }
}
