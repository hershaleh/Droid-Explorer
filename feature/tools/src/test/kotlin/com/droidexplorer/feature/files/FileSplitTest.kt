package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import java.util.Random
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FileSplitTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-split").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun splitThenJoinGivesTheSameBytes() {
        val data = ByteArray(2500).also { Random(1).nextBytes(it) }
        val f = File(dir, "big.bin").also { it.writeBytes(data) }
        val r = FileSplit.split(f, 1000)
        assertNull(r.error)
        assertEquals(listOf(1000L, 1000L, 500L), r.files!!.map { it.length() })
        assertEquals(listOf("big.bin.001", "big.bin.002", "big.bin.003"), r.files!!.map { it.name })
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".part") })
        f.delete()
        val j = FileSplit.join(File(dir, "big.bin.002"))
        assertNull(j.error)
        assertArrayEquals(data, File(dir, "big.bin").readBytes())
    }

    @Test fun joinNeverOverwritesAnExistingFile() {
        val f = File(dir, "a.txt").also { it.writeText("0123456789") }
        FileSplit.split(f, 4)
        val j = FileSplit.join(File(dir, "a.txt.001"))
        assertEquals("a (2).txt", j.files!!.single().name)
        assertEquals("0123456789", f.readText())
    }

    @Test fun refusesWhenTooSmallTooManyOrPartsExist() {
        val f = File(dir, "s.bin").also { it.writeBytes(ByteArray(10)) }
        assertEquals("TOO_SMALL", FileSplit.split(f, 100).error)
        assertEquals("TOO_MANY", FileSplit.split(File(dir, "s.bin").also { it.writeBytes(ByteArray(2000)) }, 1).error)
        File(dir, "s.bin.002").writeText("x")
        assertEquals("EXISTS", FileSplit.split(f.also { it.writeBytes(ByteArray(10)) }, 4).error)
        assertFalse(File(dir, "s.bin.001").exists())
    }

    @Test fun aMissingPartStopsTheJoinAtTheGap() {
        val f = File(dir, "m.bin").also { it.writeBytes(ByteArray(30)) }
        FileSplit.split(f, 10)
        File(dir, "m.bin.002").delete()
        assertEquals(1, FileSplit.partsOf(File(dir, "m.bin.001")).size)
        assertEquals("NO_PARTS", FileSplit.join(File(dir, "m.bin.001")).error)
        assertNull(FileSplit.baseOf(File(dir, "plain.txt")))
    }

    @Test fun cancelRemovesWhatWasWritten() {
        val f = File(dir, "c.bin").also { it.writeBytes(ByteArray(5000)) }
        assertEquals("CANCELLED", FileSplit.split(f, 1000) { false }.error)
        assertTrue(dir.listFiles()!!.map { it.name } == listOf("c.bin"))
    }

    @Test fun aSplitArchiveIsRecognisedAssembledAndExtracted() {
        val src = File(dir, "docs").apply { mkdirs(); File(this, "a.txt").writeText("alpha ".repeat(2000)) }
        val whole = File(dir, "pack.7z")
        com.droidexplorer.storage.archive.ArchiveWriter.create(listOf(src), whole, com.droidexplorer.storage.archive.ArchiveFormat.SEVEN_Z, 0)
        val size = whole.length()
        FileSplit.split(whole, size / 3 + 1)
        whole.delete()
        val part2 = File(dir, "pack.7z.002")
        assertTrue(FileSplit.isSplitArchive(part2))
        assertFalse(FileSplit.isSplitArchive(File(dir, "plain.bin.001")))
        val joined = FileSplit.assemble(part2, File(dir, "tmp"))!!
        assertEquals("pack.7z", joined.name)
        val out = File(dir, "out")
        com.droidexplorer.storage.archive.Archives.extract(joined, out)
        assertEquals("alpha ".repeat(2000), File(out, "docs/a.txt").readText())
        File(dir, "pack.7z.003").delete()
        assertEquals(2, FileSplit.partsOf(part2).size)
    }
}
