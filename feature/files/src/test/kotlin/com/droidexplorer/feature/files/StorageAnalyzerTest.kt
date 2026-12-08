package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class StorageAnalyzerTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-an").toFile() }
    @After fun tearDown() { dir.setReadable(true); dir.walkTopDown().forEach { it.setReadable(true) }; dir.deleteRecursively() }

    private fun file(rel: String, bytes: Int) = File(dir, rel).apply { parentFile.mkdirs(); writeBytes(ByteArray(bytes)) }

    @Test fun totalsTypesChildrenAndLargestFiles() {
        file("a.jpg", 100); file("b.mp4", 5000); file("sub/c.pdf", 300); file("sub/deep/d.zip", 700); file("e.bin", 10)
        val a = StorageAnalyzer.scan(dir)!!
        assertEquals(6110L, a.totalBytes)
        assertEquals(5, a.fileCount)
        assertEquals(2, a.folderCount)
        assertEquals(100L, a.byKind.getValue(AnalysisKind.IMAGES).bytes)
        assertEquals(5000L, a.byKind.getValue(AnalysisKind.VIDEO).bytes)
        assertEquals(300L, a.byKind.getValue(AnalysisKind.DOCUMENTS).bytes)
        assertEquals(700L, a.byKind.getValue(AnalysisKind.ARCHIVES).bytes)
        assertEquals(10L, a.byKind.getValue(AnalysisKind.OTHER).bytes)
        assertEquals(listOf("b.mp4", "sub", "a.jpg", "e.bin"), a.children.map { it.name })
        assertEquals(1000L, a.children.first { it.name == "sub" }.bytes)
        assertEquals(listOf(5000L, 700L, 300L, 100L, 10L), a.largest.map { it.bytes })
        assertEquals(0, a.unreadable)
    }

    @Test fun onlyTheTwentyBiggestFilesAreKept() {
        for (i in 1..30) file("f$i.bin", i * 10)
        val a = StorageAnalyzer.scan(dir)!!
        assertEquals(20, a.largest.size)
        assertEquals(300L, a.largest.first().bytes)
        assertEquals(110L, a.largest.last().bytes)
    }

    @Test fun shortcutsAreNotFollowed() {
        file("real/x.bin", 1000)
        Files.createSymbolicLink(File(dir, "link").toPath(), File(dir, "real").toPath())
        assertEquals(1000L, StorageAnalyzer.scan(dir)!!.totalBytes)
    }

    @Test fun anUnreadableFolderIsReportedNotHidden() {
        file("ok/a.bin", 10); file("locked/b.bin", 99)
        val locked = File(dir, "locked")
        locked.setReadable(false); locked.setExecutable(false)
        val a = StorageAnalyzer.scan(dir)!!
        // when tests run as root the folder stays readable; only check the rule when it was really locked
        if (locked.listFiles() == null) {
            assertEquals(1, a.unreadable)
            assertEquals(10L, a.totalBytes)
        } else {
            assertEquals(0, a.unreadable)
        }
    }

    @Test fun cancellingGivesNull() {
        file("a.bin", 10)
        assertNull(StorageAnalyzer.scan(dir, isActive = { false }))
    }

    @Test fun treemapCellsFillTheBoxInProportion() {
        val values = listOf(600L, 300L, 100L, 0L, 400L)
        val cells = Treemap.layout(values, 200f, 100f)
        assertEquals(4, cells.size) // zero-sized values get no cell
        assertEquals(20000f, cells.sumOf { (it.w * it.h).toDouble() }.toFloat(), 5f)
        val area = cells.associate { it.index to it.w * it.h }
        assertEquals(20000f * 600 / 1400, area.getValue(0), 5f)
        assertEquals(20000f * 100 / 1400, area.getValue(2), 5f)
        assertTrue(cells.all { it.x >= -0.01f && it.y >= -0.01f && it.x + it.w <= 200.01f && it.y + it.h <= 100.01f })
        assertTrue(Treemap.layout(emptyList(), 10f, 10f).isEmpty())
    }
}
