package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSplitterTest {
    @Test fun splitThenJoinGivesTheSameBytes() {
        val dir = Files.createTempDirectory("de-split").toFile()
        try {
            val data = ByteArray(2500) { (it * 7).toByte() }
            val f = File(dir, "big.bin").apply { writeBytes(data) }
            val parts = FileSplitter.split(f, 1000)
            assertEquals(listOf("big.bin.001", "big.bin.002", "big.bin.003"), parts.map { it.name })
            assertEquals(listOf(1000L, 1000L, 500L), parts.map { it.length() })
            f.delete()
            val joined = FileSplitter.join(parts.first())
            assertArrayEquals(data, joined.readBytes())
        } finally { dir.deleteRecursively() }
    }

    @Test fun refusesToOverwriteAndToMakeTooManyParts() {
        val dir = Files.createTempDirectory("de-split2").toFile()
        try {
            val f = File(dir, "a.bin").apply { writeBytes(ByteArray(5000)) }
            File(dir, "a.bin.001").writeText("x")
            val t = TerminalSession(dir.path)
            assertTrue(t.exec("split a.bin 1k").first().contains("already exists"))
            File(dir, "a.bin.001").delete()
            assertTrue(t.exec("split a.bin 1").first().contains("999"))
            assertEquals(listOf("5 parts: a.bin.001 … a.bin.005"), t.exec("split a.bin 1k"))
            f.delete()
            assertEquals(listOf("created a.bin"), t.exec("join a.bin.001"))
            assertEquals(5000L, File(dir, "a.bin").length())
            assertTrue(t.exec("join a.bin.001").first().contains("already exists"))
        } finally { dir.deleteRecursively() }
    }
}
