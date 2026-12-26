package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TextDiffTest {
    @Test fun addedAndRemovedLinesAreFound() {
        val d = TextDiff.compute(listOf("a", "b", "c", "d"), listOf("a", "x", "c", "d", "e"))!!
        assertEquals(listOf("b"), d.filter { it.kind == LineKind.REMOVED }.map { it.text })
        assertEquals(listOf("x", "e"), d.filter { it.kind == LineKind.ADDED }.map { it.text })
        assertEquals(listOf("a", "c", "d"), d.filter { it.kind == LineKind.SAME }.map { it.text })
        assertEquals(2, d.first { it.kind == LineKind.REMOVED }.left)
        assertEquals(5, d.first { it.text == "e" }.right)
    }

    @Test fun identicalAndEmptyInputs() {
        assertEquals(emptyList<TextDiffLine>(), TextDiff.compute(emptyList(), emptyList()))
        assertEquals(3, TextDiff.compute(listOf("a", "b", "c"), listOf("a", "b", "c"))!!.size)
        assertEquals(2, TextDiff.compute(emptyList(), listOf("a", "b"))!!.count { it.kind == LineKind.ADDED })
    }

    @Test fun hunksKeepContextAndSummariseTheRest() {
        val a = (1..20).map { "l$it" }
        val b = a.toMutableList().also { it[9] = "changed" }
        val h = TextDiff.hunks(TextDiff.compute(a, b)!!, 1)
        assertEquals(listOf("GAP", "SAME", "REMOVED", "ADDED", "SAME", "GAP"), h.map { it.kind.name })
        assertEquals("8", h.first().text)
        assertEquals("9", h.last().text)
    }

    @Test fun tooBigOrBinaryFilesAreNotCompared() {
        assertNull(TextDiff.compute((1..4000).map { "a$it" }, (1..4000).map { "b$it" }))
        val root = Files.createTempDirectory("de-td").toFile()
        try {
            File(root, "a.txt").writeText("x\ny\n"); File(root, "b.txt").writeText("x\nz\n"); File(root, "c.bin").writeBytes(byteArrayOf(0, 1, 2))
            assertNotNull(TextDiff.ofFiles(File(root, "a.txt"), File(root, "b.txt")))
            assertNull(TextDiff.ofFiles(File(root, "a.txt"), File(root, "c.bin")))
        } finally { root.deleteRecursively() }
    }
}
