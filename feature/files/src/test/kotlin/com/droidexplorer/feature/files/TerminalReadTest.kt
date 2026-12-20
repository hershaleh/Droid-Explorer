package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TerminalReadTest {
    private lateinit var root: File
    @Before fun setUp() {
        root = Files.createTempDirectory("de-termr").toFile()
        File(root, "notes").mkdirs()
        File(root, "notes/a.txt").writeText("one\nTwo Apples\nthree\n")
        File(root, "notes/b.txt").writeText("nothing here\n")
        File(root, "big.bin").writeBytes(ByteArray(3000) { if (it == 10) 0 else 65 })
        File(root, "small.txt").writeText("x")
    }
    @After fun tearDown() { root.deleteRecursively() }
    private fun t() = TerminalSession(root.path)

    @Test fun grepFindsMatchingLinesWithPathAndLineNumber() {
        val out = t().exec("grep apples")
        assertEquals(1, out.size)
        assertTrue(out[0].endsWith("a.txt:2: Two Apples"))
        assertEquals(listOf("(nothing found)"), t().exec("grep zzz"))
    }

    @Test fun grepSkipsBinaryFiles() {
        File(root, "big.bin").writeBytes(ByteArray(100) { if (it == 5) 0 else 'k'.code.toByte() })
        assertEquals(listOf("(nothing found)"), t().exec("grep kkk"))
    }

    @Test fun duListsBiggestFirst() {
        val out = t().exec("du")
        assertTrue(out.first().endsWith("big.bin"))
        assertTrue(out.any { it.endsWith("notes/") })
    }

    @Test fun catShowsTextAndRefusesBinary() {
        assertEquals(listOf("one", "Two Apples", "three"), t().exec("cat notes/a.txt"))
        assertEquals("error: not a text file", t().exec("cat big.bin").single())
        assertTrue(t().exec("cat missing").single().startsWith("error: not a file"))
        assertTrue("grep" in TerminalSession.COMMANDS && "du" in TerminalSession.COMMANDS && "cat" in TerminalSession.COMMANDS)
    }

    @Test fun headTailAndWcReadTextFiles() {
        File(root, "n.txt").writeText((1..30).joinToString("\n") { "line$it" } + "\n")
        assertEquals((1..10).map { "line$it" }, t().exec("head n.txt"))
        assertEquals(listOf("line1", "line2"), t().exec("head -n 2 n.txt"))
        assertEquals(listOf("line29", "line30"), t().exec("tail -n 2 n.txt"))
        assertEquals(listOf("30 lines  30 words  " + File(root, "n.txt").length() + " bytes"), t().exec("wc n.txt"))
        assertTrue(t().exec("head big.bin")[0].startsWith("error"))
    }

    @Test fun touchCreatesAnEmptyFileButNeverOverwrites() {
        val term = t()
        assertTrue(term.exec("touch fresh.txt")[0].startsWith("created"))
        assertEquals(0L, File(root, "fresh.txt").length())
        assertEquals(listOf("error: already exists"), term.exec("touch small.txt"))
        assertEquals("x", File(root, "small.txt").readText())
        assertTrue(term.exec("touch nodir/a.txt")[0].startsWith("error"))
    }

    @Test fun treeListsFoldersFirstTwoLevelsDeep() {
        File(root, "notes/deep/deeper").mkdirs()
        File(root, "notes/deep/deeper/x.txt").writeText("x")
        val out = t().exec("tree")
        assertEquals("notes/", out[0])
        assertTrue(out.contains("  a.txt"))
        assertTrue(out.contains("  deep/"))
        assertTrue(out.none { it.trim() == "deeper/" })
        assertTrue(out.contains("small.txt"))
    }

    @Test fun statShowsTypeSizeAndRights() {
        val out = t().exec("stat small.txt")
        assertEquals(5, out.size)
        assertTrue(out[1].endsWith("file"))
        assertTrue(out[2].contains("(1 bytes)"))
        assertTrue(out[4].contains("r"))
        assertTrue(t().exec("stat notes")[1].endsWith("folder"))
        assertTrue(t().exec("stat nothing")[0].startsWith("error"))
    }

    @Test fun diffShowsChangedLinesAndDfShowsSpace() {
        File(root, "d1.txt").writeText("a\nb\nc\n"); File(root, "d2.txt").writeText("a\nB\nc\nd\n")
        assertEquals(listOf("2< b", "2> B", "4> d"), t().exec("diff d1.txt d2.txt"))
        assertEquals(listOf("(the files are the same)"), t().exec("diff d1.txt d1.txt"))
        assertTrue(t().exec("diff d1.txt big.bin")[0].startsWith("error"))
        val df = t().exec("df")
        assertEquals(3, df.size)
        assertTrue(df[0].startsWith("total:"))
    }
}
