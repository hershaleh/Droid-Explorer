package com.droidexplorer.storage.archive

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ArchiveWriterTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("arc-write").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun source() = File(dir, "docs").apply {
        mkdirs(); File(this, "a.txt").writeText("alpha ".repeat(500)); File(this, "sub").mkdirs(); File(this, "sub/b.bin").writeBytes(ByteArray(5000) { (it % 7).toByte() }); File(this, "empty").mkdirs()
    }

    private fun roundTrip(format: ArchiveFormat, level: Int) {
        val target = File(dir, "out" + format.extension)
        val r = ArchiveWriter.create(listOf(source()), target, format, level)
        assertFalse(r.cancelled); assertTrue(target.isFile); assertFalse(File(dir, target.name + ".part").exists())
        assertTrue(Archives.isArchive(target.name))
        val check = ArchiveCheck.test(target)
        assertTrue(check.ok); assertEquals(2, check.entries)
        val out = File(dir, "x-" + level + format.name); Archives.extract(target, out)
        assertEquals("alpha ".repeat(500), File(out, "docs/a.txt").readText())
        assertEquals(5000, File(out, "docs/sub/b.bin").length())
        assertTrue(File(out, "docs/empty").isDirectory)
    }

    @Test fun sevenZip() = roundTrip(ArchiveFormat.SEVEN_Z, 5)
    @Test fun sevenZipStored() = roundTrip(ArchiveFormat.SEVEN_Z, 0)
    @Test fun tarGz() = roundTrip(ArchiveFormat.TAR_GZ, 6)
    @Test fun tarXz() = roundTrip(ArchiveFormat.TAR_XZ, 3)

    @Test fun refusesToOverwrite() {
        val t = File(dir, "x.7z").apply { writeText("old") }
        try { ArchiveWriter.create(listOf(source()), t, ArchiveFormat.SEVEN_Z); throw AssertionError() } catch (e: ArchiveException) { assertEquals(ArchiveError.TARGET_EXISTS, e.error) }
        assertEquals("old", t.readText())
    }

    @Test fun namesGetTheRightExtension() {
        assertEquals("a.7z", ArchiveFormat.SEVEN_Z.nameFor("a"))
        assertEquals("a.tar.gz", ArchiveFormat.TAR_GZ.nameFor("a.zip"))
        assertEquals("my.report.tar.xz", ArchiveFormat.TAR_XZ.nameFor("my.report"))
        assertEquals("a.zip", ArchiveFormat.ZIP.nameFor("a.7z"))
    }
}
