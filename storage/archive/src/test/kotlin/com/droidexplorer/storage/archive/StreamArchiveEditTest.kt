package com.droidexplorer.storage.archive

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Changing 7z and tar archives from the inside: they are rewritten, and the result must read back with everything else intact. */
class StreamArchiveEditTest {
    private lateinit var dir: File
    private lateinit var src: File

    @Before fun setUp() {
        dir = Files.createTempDirectory("de-edit").toFile()
        src = File(dir, "src").apply { mkdirs() }
        File(src, "keep.txt").writeText("keep")
        File(src, "old.txt").writeText("old")
        File(src, "sub").mkdirs()
        File(src, "sub/in.txt").writeText("inner")
        File(src, "sub/\u05d3\u05d5\u05d7.txt").writeText("hebrew")
    }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun make(format: ArchiveFormat, password: String? = null): File {
        val target = File(dir, "a" + format.extension)
        ArchiveWriter.create(src.listFiles()!!.toList(), target, format, password = password)
        return target
    }

    private fun names(a: File, password: String? = null) = StreamArchive.list(a, "", password).map { it.name }.sorted()

    private fun read(a: File, inner: String, password: String? = null): String {
        val out = File(dir, "out-" + System.nanoTime()).apply { mkdirs() }
        StreamArchive.extract(a, out, select = listOf(inner), password = password)
        return File(out, inner.substringAfterLast('/')).readText()
    }

    private fun formats() = listOf(ArchiveFormat.SEVEN_Z, ArchiveFormat.TAR_GZ, ArchiveFormat.TAR_XZ)

    @Test fun removeRenameAndAddWorkInEveryFormat() {
        for (f in formats()) {
            val a = make(f)
            Archives.modify(a, remove = listOf("old.txt"))
            assertEquals(f.name, listOf("keep.txt", "sub"), names(a))
            Archives.modify(a, rename = "keep.txt" to "kept.txt")
            assertEquals(f.name, listOf("kept.txt", "sub"), names(a))
            assertEquals("keep", read(a, "kept.txt"))
            val extra = File(dir, "extra.txt").apply { writeText("extra") }
            Archives.modify(a, add = listOf(extra), into = "sub")
            assertEquals(f.name, listOf("extra.txt", "in.txt", "\u05d3\u05d5\u05d7.txt"), Archives.list(a, "sub").map { c -> c.name }.sorted())
            assertEquals("extra", read(a, "sub/extra.txt"))
            assertEquals("inner", read(a, "sub/in.txt"))
            assertEquals("hebrew", read(a, "sub/\u05d3\u05d5\u05d7.txt"))
            File(a.path).delete()
        }
    }

    @Test fun anAddedFileReplacesOneWithTheSameName() {
        for (f in formats()) {
            val a = make(f)
            Archives.modify(a, add = listOf(File(dir, "n.txt").apply { writeText("new") }), into = "")
            val repl = File(dir, "old.txt").apply { writeText("replaced") }
            Archives.modify(a, add = listOf(repl))
            assertEquals(f.name, "replaced", read(a, "old.txt"))
            assertEquals(f.name, 1, Archives.list(a, "").count { it.name == "old.txt" })
            a.delete()
        }
    }

    @Test fun foldersCanBeAddedRenamedAndRemoved() {
        for (f in formats()) {
            val a = make(f)
            Archives.modify(a, addFolders = listOf("empty"))
            assertTrue(f.name, Archives.list(a, "").any { it.name == "empty" && it.isDirectory })
            Archives.modify(a, rename = "sub" to "moved")
            assertEquals(f.name, "inner", read(a, "moved/in.txt"))
            Archives.modify(a, remove = listOf("moved"))
            assertFalse(f.name, Archives.list(a, "").any { it.name == "moved" })
            a.delete()
        }
    }

    @Test fun aPasswordProtected7zStaysProtected() {
        val a = make(ArchiveFormat.SEVEN_Z, "pw")
        StreamArchive.modify(a, remove = listOf("old.txt"), password = "pw")
        assertTrue(StreamArchive.isEncrypted7z(a))
        assertEquals(listOf("keep.txt", "sub"), names(a, "pw"))
        assertEquals("keep", read(a, "keep.txt", "pw"))
    }

    @Test fun withoutThePasswordNothingChanges() {
        val a = make(ArchiveFormat.SEVEN_Z, "pw")
        val before = a.readBytes()
        try { StreamArchive.modify(a, remove = listOf("old.txt")); fail() } catch (e: ArchiveException) { /* encrypted */ }
        assertTrue(before.contentEquals(a.readBytes()))
        assertTrue(dir.listFiles()!!.none { it.name.startsWith(".part") })
    }

    @Test fun aCancelledRunLeavesTheArchiveAsItWas() {
        val a = make(ArchiveFormat.TAR_GZ)
        val before = a.readBytes()
        val big = File(dir, "big.bin").apply { writeBytes(ByteArray(2_000_000)) }
        val cancel = object : com.droidexplorer.storage.api.TransferListener { override fun isCancelled() = true }
        val r = Archives.modify(a, add = listOf(big), listener = cancel)
        assertTrue(r.cancelled)
        assertTrue(before.contentEquals(a.readBytes()))
        assertTrue(dir.listFiles()!!.none { it.name.startsWith(".part") })
    }

    @Test fun tarFilesWithLinksAreRefusedInsteadOfLosingThem() {
        val a = File(dir, "l.tar")
        a.outputStream().use { o ->
            org.apache.commons.compress.archivers.tar.TarArchiveOutputStream(o).use { t ->
                val link = org.apache.commons.compress.archivers.tar.TarArchiveEntry("ln", org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK).apply { linkName = "target" }
                t.putArchiveEntry(link); t.closeArchiveEntry()
            }
        }
        val before = a.readBytes()
        try { Archives.modify(a, addFolders = listOf("x")); fail() } catch (e: ArchiveException) { assertEquals(ArchiveError.UNSUPPORTED, e.error) }
        assertTrue(before.contentEquals(a.readBytes()))
    }

    @Test fun rarAndIsoAreNotEditable() {
        assertFalse(Archives.isEditable("a.rar")); assertFalse(Archives.isEditable("a.iso"))
        assertTrue(Archives.isEditable("a.7z")); assertTrue(Archives.isEditable("a.tar.bz2")); assertTrue(Archives.isEditable("a.zip"))
    }
}
