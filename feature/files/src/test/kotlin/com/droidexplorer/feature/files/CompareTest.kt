package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CompareTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-cmp").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }
    private fun f(rel: String, text: String): File = File(dir, rel).also { it.parentFile.mkdirs(); it.writeText(text) }

    @Test fun twoFilesReportTheFirstDifference() {
        val d = Compare.files(f("a", "hello world"), f("b", "hello there"))
        assertFalse(d.identical); assertEquals(6L, d.firstDifference)
        assertTrue(Compare.files(f("c", "same"), f("d", "same")).identical)
        val p = Compare.files(f("e", "abc"), f("g", "abcd"))
        assertFalse(p.identical); assertEquals(3L, p.firstDifference)
    }

    @Test fun foldersListWhatIsOnlyOnOneSideAndWhatDiffers() {
        f("L/same.txt", "x"); f("R/same.txt", "x")
        f("L/diff.txt", "aaa"); f("R/diff.txt", "aab")
        f("L/onlyL.txt", "1"); f("R/onlyR.txt", "22")
        f("L/sub/inner.txt", "i"); f("R/sub/inner.txt", "i")
        f("L/newdir/deep.txt", "d")
        val r = Compare.folders(File(dir, "L"), File(dir, "R"))!!
        fun k(p: String) = r.entries.first { it.relPath == p }.kind
        assertEquals(DiffKind.SAME, k("same.txt"))
        assertEquals(DiffKind.DIFFERENT, k("diff.txt"))
        assertEquals(DiffKind.ONLY_LEFT, k("onlyL.txt"))
        assertEquals(DiffKind.ONLY_RIGHT, k("onlyR.txt"))
        assertEquals(DiffKind.SAME, k("sub/inner.txt"))
        assertEquals(DiffKind.ONLY_LEFT, k("newdir/deep.txt"))
        assertEquals(1, r.count(DiffKind.DIFFERENT))
        assertEquals(2, r.count(DiffKind.ONLY_LEFT))
    }

    @Test fun cancelReturnsNull() {
        f("L/a", "1"); f("R/a", "1")
        assertNull(Compare.folders(File(dir, "L"), File(dir, "R"), isActive = { false }))
    }
}
