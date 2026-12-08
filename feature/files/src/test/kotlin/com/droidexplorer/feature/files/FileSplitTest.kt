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
}
