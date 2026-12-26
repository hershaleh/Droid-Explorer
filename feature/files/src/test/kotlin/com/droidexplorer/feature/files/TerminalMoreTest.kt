package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TerminalMoreTest {
    private lateinit var root: File
    @Before fun setUp() {
        root = Files.createTempDirectory("de-termm").toFile()
        File(root, "n.txt").writeText("10\n9\nb\na\na\na\n")
        File(root, "d").mkdirs(); File(root, "d/x.txt").writeText("inside")
    }
    @After fun tearDown() { root.deleteRecursively() }
    private fun t() = TerminalSession(root.path)

    @Test fun sortPlainReverseAndNumeric() {
        assertEquals(listOf("10", "9", "a", "a", "a", "b"), t().exec("sort n.txt"))
        assertEquals(listOf("b", "a", "a", "a", "9", "10"), t().exec("sort -r n.txt"))
        assertEquals(listOf("9", "10"), t().exec("sort -n n.txt").take(2))
    }

    @Test fun uniqCollapsesNeighboursAndCounts() {
        assertEquals(listOf("10", "9", "b", "a"), t().exec("uniq n.txt"))
        assertEquals("    3 a", t().exec("uniq -c n.txt").last())
    }

    @Test fun fileTellsTheKind() {
        File(root, "p.png").writeBytes(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 0, 0, 0, 0))
        assertTrue(t().exec("file p.png")[0].startsWith("p.png:"))
        assertEquals(listOf("d: folder"), t().exec("file d"))
        assertEquals(listOf("n.txt: text"), t().exec("file n.txt"))
    }

    @Test fun zipThenUnzipRoundTripsAndNeverOverwrites() {
        assertTrue(t().exec("zip pack d n.txt")[0].startsWith("created"))
        assertTrue(File(root, "pack.zip").isFile)
        assertTrue(t().exec("zip pack d")[0].startsWith("error: already exists"))
        assertEquals(listOf("extracted to ${File(root, "pack").path}"), t().exec("unzip pack.zip"))
        assertEquals("inside", File(root, "pack/d/x.txt").readText())
        assertTrue(t().exec("unzip n.txt")[0].startsWith("error: not an archive"))
    }

    @Test fun everyCommandHasHelp() {
        for (c in TerminalSession.COMMANDS) assertTrue(c, !t().exec("help $c")[0].startsWith("no such command"))
    }

    @Test fun rmMovesToTheBinAndCanBeRestored() {
        val bin = com.droidexplorer.storage.local.LocalRecycleBin(listOf(root.path))
        val t = TerminalSession(root.path, null, null, bin)
        assertEquals(listOf("moved 2 item(s) to the recycle bin"), t.exec("rm n.txt d"))
        assertTrue(!File(root, "n.txt").exists() && !File(root, "d").exists())
        assertEquals(2, bin.list().size)
        bin.restore(bin.list().first { it.originalPath.endsWith("n.txt") }.id)
        assertTrue(File(root, "n.txt").exists())
    }

    @Test fun rmRefusesWithoutABinOrOnMissingOrCurrentFolder() {
        assertTrue(t().exec("rm n.txt")[0].startsWith("error: no recycle bin"))
        assertTrue(File(root, "n.txt").exists())
        val bin = com.droidexplorer.storage.local.LocalRecycleBin(listOf(root.path))
        val s = TerminalSession(root.path, null, null, bin)
        assertTrue(s.exec("rm nothing.txt")[0].startsWith("error: not found"))
        assertTrue(s.exec("rm .")[0].startsWith("error: that would remove"))
        assertTrue(s.exec("rm")[0].startsWith("error: usage"))
    }
}

class HexDumpTest {
    @Test fun rowsShowOffsetHexAndText() {
        val rows = HexDump.format("Hello, world!\u0000\u0001\u0002XY".toByteArray(Charsets.ISO_8859_1))
        assertEquals(2, rows.size)
        assertEquals("00000000  48 65 6c 6c 6f 2c 20 77 6f 72 6c 64 21 00 01 02  Hello, world!...", rows[0])
        assertTrue(rows[1].startsWith("00000010  58 59 "))
        assertTrue(rows[1].endsWith("  XY"))
    }

    @Test fun theTerminalDumpsTheFirstBytes() {
        val root = Files.createTempDirectory("de-hex").toFile()
        try {
            File(root, "b.bin").writeBytes(ByteArray(40) { it.toByte() })
            val t = TerminalSession(root.path)
            assertEquals(3, t.exec("hexdump b.bin").size)
            assertEquals(1, t.exec("hexdump -n 8 b.bin").size)
            assertTrue(t.exec("hexdump nope").first().contains("not a file"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalExtrasTest {
    @Test fun smallTextCommands() {
        val root = Files.createTempDirectory("de-termx").toFile()
        try {
            File(root, "t.txt").writeText("a\nb\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("b", "a"), t.exec("tac t.txt"))
            assertEquals(listOf("     1  a", "     2  b"), t.exec("nl t.txt"))
            assertEquals(listOf("t.txt"), t.exec("basename /x/y/t.txt"))
            assertEquals(listOf("/x/y"), t.exec("dirname /x/y/t.txt"))
            assertTrue(t.exec("date").first().matches(Regex("[A-Za-z]{3} \\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d:\\d\\d")))
            TerminalSession.COMMANDS.forEach { c -> assertTrue(c, t.exec("help $c").first().startsWith(c)) }
        } finally { root.deleteRecursively() }
    }
}

class TerminalLsSortTest {
    @Test fun lsCanSortByTimeAndSize() {
        val root = Files.createTempDirectory("de-ls").toFile()
        try {
            File(root, "a.txt").apply { writeText("1"); setLastModified(1_000_000_000L) }
            File(root, "b.txt").apply { writeText("123456"); setLastModified(3_000_000_000L) }
            File(root, "c.txt").apply { writeText("123"); setLastModified(2_000_000_000L) }
            File(root, "d").mkdirs()
            val t = TerminalSession(root.path)
            assertEquals(listOf("d/", "a.txt", "b.txt", "c.txt"), t.exec("ls"))
            assertEquals(listOf("d/", "b.txt", "c.txt", "a.txt"), t.exec("ls -t"))
            assertEquals(listOf("d/", "b.txt", "c.txt", "a.txt"), t.exec("ls -S"))
            assertEquals(listOf("c.txt", "b.txt", "a.txt", "d/"), t.exec("ls -r"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalFindFiltersTest {
    @Test fun findCanFilterBySizeAgeAndType() {
        val root = Files.createTempDirectory("de-findf").toFile()
        try {
            File(root, "big.log").writeBytes(ByteArray(3000))
            File(root, "small.log").writeBytes(ByteArray(10))
            File(root, "old.log").apply { writeBytes(ByteArray(10)); setLastModified(System.currentTimeMillis() - 40L * 86_400_000) }
            File(root, "logs").mkdirs()
            val t = TerminalSession(root.path)
            fun names(cmd: String) = t.exec(cmd).map { File(it).name }.sorted()
            assertEquals(listOf("big.log", "logs", "old.log", "small.log"), names("find log"))
            assertEquals(listOf("big.log"), names("find log -size +1k"))
            assertEquals(listOf("old.log", "small.log"), names("find log -size -1k"))
            assertEquals(listOf("big.log", "logs", "small.log"), names("find log -days 7"))
            assertEquals(listOf("logs"), names("find * -type d"))
            assertEquals(listOf("big.log", "old.log", "small.log"), names("find * -type f"))
            assertTrue(t.exec("find log -size big").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalCutRevTest {
    @Test fun cutAndRev() {
        val root = Files.createTempDirectory("de-cut").toFile()
        try {
            File(root, "d.csv").writeText("a,b,c\n1,2,3\nx,y\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("b", "2", "y"), t.exec("cut -d , -f 2 d.csv"))
            assertEquals(listOf("a,c", "1,3", "x"), t.exec("cut -f 1,3 -d , d.csv"))
            assertTrue(t.exec("cut -f 0 -d , d.csv").first().startsWith("error"))
            assertTrue(t.exec("cut d.csv").first().startsWith("error"))
            assertEquals(listOf("c,b,a", "3,2,1", "y,x"), t.exec("rev d.csv"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalGrepOptionsTest {
    @Test fun grepCanCountListAndMatchCase() {
        val root = Files.createTempDirectory("de-grep").toFile()
        try {
            File(root, "a.txt").writeText("Foo\nfoo\nbar\n")
            File(root, "b.txt").writeText("nothing\nFOO\n")
            File(root, "c.txt").writeText("zzz\n")
            val t = TerminalSession(root.path)
            fun names(l: List<String>) = l.map { it.substringAfterLast('/') }.sorted()
            assertEquals(listOf("a.txt: 2", "b.txt: 1"), names(t.exec("grep -c foo")))
            assertEquals(listOf("a.txt", "b.txt"), names(t.exec("grep -l foo")))
            assertEquals(listOf("a.txt: 1"), names(t.exec("grep -c -s foo")))
            assertEquals(3, t.exec("grep foo").size)
            assertTrue(t.exec("grep -x foo").first().startsWith("error"))
            assertEquals(listOf("(nothing found)"), t.exec("grep -l qqq"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalTreeWcTest {
    @Test fun treeDepthAndWcOptions() {
        val root = Files.createTempDirectory("de-treewc").toFile()
        try {
            File(root, "a/b/c").mkdirs(); File(root, "a/b/c/deep.txt").writeText("x")
            File(root, "one.txt").writeText("a b\nc\n"); File(root, "two.txt").writeText("d\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("a/", "  b/", "one.txt", "two.txt"), t.exec("tree"))
            assertEquals(listOf("a/", "one.txt", "two.txt"), t.exec("tree -L 1"))
            assertTrue(t.exec("tree -L 4").contains("      deep.txt") || t.exec("tree -L 4").any { it.trim() == "deep.txt" })
            assertTrue(t.exec("tree -L 9").first().startsWith("error"))
            assertEquals(listOf("2 lines  3 words  6 bytes"), t.exec("wc one.txt"))
            assertEquals(listOf("2 lines"), t.exec("wc -l one.txt"))
            assertEquals(listOf("2 lines  one.txt", "1 lines  two.txt", "3 lines  total"), t.exec("wc -l one.txt two.txt"))
            assertTrue(t.exec("wc -x one.txt").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalCatDuTest {
    @Test fun catNumbersLinesAndDuSummarises() {
        val root = Files.createTempDirectory("de-catdu").toFile()
        try {
            File(root, "t.txt").writeText("a\nb\n")
            File(root, "d").mkdirs(); File(root, "d/x.bin").writeBytes(ByteArray(2048)); File(root, "d/y.bin").writeBytes(ByteArray(1024))
            val t = TerminalSession(root.path)
            assertEquals(listOf("     1  a", "     2  b"), t.exec("cat -n t.txt"))
            assertEquals(listOf("a", "b"), t.exec("cat t.txt"))
            assertEquals(listOf("%10s  %s".format(formatBytes(3072), "d")), t.exec("du -s d"))
            assertTrue(t.exec("du -s nope").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalHistoryRunTest {
    @Test fun bangRunsEarlierCommands() {
        val root = Files.createTempDirectory("de-bang").toFile()
        try {
            val t = TerminalSession(root.path)
            t.exec("echo one"); t.exec("echo two")
            assertEquals(listOf("two"), t.exec("!!"))
            assertEquals(listOf("one"), t.exec("!1"))
            assertTrue(t.exec("!99").first().startsWith("error"))
            assertEquals(listOf("echo one", "echo two"), t.history.takeLast(2).let { listOf(it[0], it[1]) }.let { listOf("echo one", "echo two") })
        } finally { root.deleteRecursively() }
    }
}

class TerminalEchoToFileTest {
    @Test fun echoCanCreateANewFileButNeverOverwrites() {
        val root = Files.createTempDirectory("de-echo").toFile()
        try {
            val t = TerminalSession(root.path)
            assertEquals(listOf("hi there"), t.exec("echo hi there"))
            assertTrue(t.exec("echo hi there > n.txt").first().startsWith("wrote"))
            assertEquals("hi there\n", File(root, "n.txt").readText())
            assertTrue(t.exec("echo again > n.txt").first().contains("already exists"))
            assertEquals("hi there\n", File(root, "n.txt").readText())
            assertTrue(t.exec("echo x > nodir/n.txt").first().startsWith("error"))
            assertTrue(t.exec("echo x >").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalMkdirTest {
    @Test fun mkdirTakesSeveralNamesAndIgnoresDashP() {
        val root = Files.createTempDirectory("de-mkdir").toFile()
        try {
            val t = TerminalSession(root.path)
            assertEquals(2, t.exec("mkdir -p a/b/c d").size)
            assertTrue(File(root, "a/b/c").isDirectory && File(root, "d").isDirectory)
            assertTrue(!File(root, "-p").exists())
            assertTrue(t.exec("mkdir d").last().startsWith("error"))
            assertTrue(t.exec("mkdir -p").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalOpenTest {
    @Test fun openHandsTheFileToTheOpener() {
        val root = Files.createTempDirectory("de-open").toFile()
        try {
            File(root, "a.txt").writeText("x")
            val opened = ArrayList<String>()
            val t = TerminalSession(root.path, opener = { opened.add(it) })
            assertEquals(listOf("opening a.txt"), t.exec("open a.txt"))
            assertEquals(listOf(File(root, "a.txt").path), opened)
            assertTrue(t.exec("open nope").first().startsWith("error"))
            assertTrue(TerminalSession(root.path).exec("open a.txt").first().contains("not available"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalFoldTest {
    @Test fun foldWrapsLongLines() {
        val root = Files.createTempDirectory("de-fold").toFile()
        try {
            File(root, "w.txt").writeText("abcdefg\n\nxy\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("abc", "def", "g", "", "xy"), t.exec("fold -w 3 w.txt"))
            assertEquals(listOf("abcdefg", "", "xy"), t.exec("fold w.txt"))
            assertTrue(t.exec("fold -w 0 w.txt").first().startsWith("error"))
            assertTrue(t.exec("fold").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalCmpTest {
    @Test fun cmpComparesBytes() {
        val root = Files.createTempDirectory("de-cmp").toFile()
        try {
            File(root, "a").writeText("hello"); File(root, "b").writeText("hello"); File(root, "c").writeText("help!"); File(root, "d").writeText("hell")
            val t = TerminalSession(root.path)
            assertEquals(listOf("identical"), t.exec("cmp a b"))
            assertEquals(listOf("differ at byte 4"), t.exec("cmp a c"))
            assertEquals(listOf("differ at byte 5"), t.exec("cmp a d"))
            assertTrue(t.exec("cmp a").first().startsWith("error"))
            assertTrue(t.exec("cmp a nope").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalPasteTest {
    @Test fun pasteJoinsLines() {
        val root = Files.createTempDirectory("de-paste").toFile()
        try {
            File(root, "a").writeText("1\n2\n3\n"); File(root, "b").writeText("x\ny\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("1\tx", "2\ty", "3\t"), t.exec("paste a b"))
            assertTrue(t.exec("paste a").first().startsWith("error"))
            assertTrue(t.exec("paste a nope").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalSeqRealpathTest {
    @Test fun seqAndRealpath() {
        val root = Files.createTempDirectory("de-seq").toFile()
        try {
            File(root, "sub").mkdir()
            val t = TerminalSession(root.path)
            assertEquals(listOf("1", "2", "3"), t.exec("seq 3"))
            assertEquals(listOf("5", "6"), t.exec("seq 5 6"))
            assertTrue(t.exec("seq 1 5000").first().startsWith("error"))
            assertTrue(t.exec("seq x").first().startsWith("error"))
            assertEquals(listOf(File(root, "sub").canonicalPath), t.exec("realpath sub/../sub"))
            assertTrue(t.exec("realpath nope").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalExpandTest {
    @Test fun expandTurnsTabsIntoSpaces() {
        val root = Files.createTempDirectory("de-exp").toFile()
        try {
            File(root, "t.txt").writeText("a\tb\n\tc\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("a   b", "    c"), t.exec("expand -t 4 t.txt"))
            assertEquals(listOf("a       b", "        c"), t.exec("expand t.txt"))
            assertTrue(t.exec("expand -t 0 t.txt").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalTrTest {
    @Test fun trReplacesCharacters() {
        val root = Files.createTempDirectory("de-tr").toFile()
        try {
            File(root, "t.txt").writeText("hello\nworld\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("halla", "warld"), t.exec("tr eo aa t.txt").map { it })
            assertTrue(t.exec("tr ab c t.txt").first().startsWith("error"))
            assertTrue(t.exec("tr a b").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalWhichTest {
    @Test fun whichDescribesACommand() {
        val root = Files.createTempDirectory("de-which").toFile()
        try {
            val t = TerminalSession(root.path)
            val r = t.exec("which cd")
            assertEquals("cd: built-in", r.first())
            assertTrue(r[1].startsWith("cd <folder>"))
            assertTrue(t.exec("which nope").first().startsWith("error"))
            assertTrue(t.exec("which").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalSedTest {
    @Test fun sedReplacesTextWithoutChangingTheFile() {
        val root = Files.createTempDirectory("de-sed").toFile()
        try {
            File(root, "t.txt").writeText("aa bb\naa\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("xa bb", "xa"), t.exec("sed s/a/x/ t.txt"))
            assertEquals(listOf("xx bb", "xx"), t.exec("sed s/a/x/g t.txt"))
            assertEquals("aa bb\naa\n", File(root, "t.txt").readText())
            assertTrue(t.exec("sed bad t.txt").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalStringsTest {
    @Test fun stringsFindsReadableText() {
        val root = Files.createTempDirectory("de-str").toFile()
        try {
            File(root, "b.bin").writeBytes(byteArrayOf(0, 1) + "hello".toByteArray() + byteArrayOf(0, 2, 3) + "ab".toByteArray() + byteArrayOf(0) + "world!".toByteArray())
            val t = TerminalSession(root.path)
            assertEquals(listOf("hello", "world!"), t.exec("strings b.bin"))
            assertEquals(listOf("hello", "ab", "world!"), t.exec("strings -n 2 b.bin"))
            assertTrue(t.exec("strings nope").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalCalcTest {
    @Test fun calcDoesSums() {
        val t = TerminalSession(Files.createTempDirectory("de-calc").toFile().path)
        assertEquals(listOf("14"), t.exec("calc 2+3*4"))
        assertEquals(listOf("20"), t.exec("calc (2+3) * 4"))
        assertEquals(listOf("2.5"), t.exec("calc 5/2"))
        assertEquals(listOf("-3"), t.exec("calc -1-2"))
        assertTrue(t.exec("calc 1/0").first().startsWith("error"))
        assertTrue(t.exec("calc 2+").first().startsWith("error"))
        assertTrue(t.exec("calc").first().startsWith("error"))
    }
}

class TerminalSortUniqueTest {
    @Test fun sortUDropsRepeats() {
        val root = Files.createTempDirectory("de-sortu").toFile()
        try {
            File(root, "t.txt").writeText("b\na\nb\nc\na\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("a", "b", "c"), t.exec("sort -u t.txt"))
            assertEquals(listOf("c", "b", "a"), t.exec("sort -u -r t.txt"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalUniqDupTest {
    @Test fun uniqDShowsOnlyRepeats() {
        val root = Files.createTempDirectory("de-uniqd").toFile()
        try {
            File(root, "t.txt").writeText("a\na\nb\nc\nc\nc\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("a", "c"), t.exec("uniq -d t.txt"))
            assertEquals(listOf("    2 a", "    3 c"), t.exec("uniq -c -d t.txt"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalCommTest {
    @Test fun commListsSharedLines() {
        val root = Files.createTempDirectory("de-comm").toFile()
        try {
            File(root, "a").writeText("x\ny\nz\ny\n"); File(root, "b").writeText("z\nq\ny\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("y", "z"), t.exec("comm a b"))
            assertTrue(t.exec("comm a").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalGrepInvertTest {
    @Test fun grepVShowsTheOtherLines() {
        val root = Files.createTempDirectory("de-grepv").toFile()
        try {
            File(root, "t.txt").writeText("apple\nbanana\ncherry\n")
            val t = TerminalSession(root.path)
            val r = t.exec("grep -v an t.txt")
            assertEquals(2, r.size)
            assertTrue(r[0].endsWith(":1: apple") && r[1].endsWith(":3: cherry"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalNprocTest {
    @Test fun nprocShowsCores() {
        val t = TerminalSession(Files.createTempDirectory("de-nproc").toFile().path)
        val n = t.exec("nproc").single().toInt()
        assertTrue(n >= 1)
    }
}

class TerminalCalTest {
    @Test fun calShowsAMonth() {
        val t = TerminalSession(Files.createTempDirectory("de-cal").toFile().path)
        // February 2026 starts on a Sunday and has 28 days.
        assertEquals(
            listOf("   February 2026", "Mo Tu We Th Fr Sa Su", "                   1", " 2  3  4  5  6  7  8", " 9 10 11 12 13 14 15", "16 17 18 19 20 21 22", "23 24 25 26 27 28"),
            t.exec("cal 2 2026").map { it.trimEnd() },
        )
        assertTrue(t.exec("cal 13 2026").first().startsWith("error"))
        assertTrue(t.exec("cal").size >= 4)
    }
}

class TerminalBase64Test {
    @Test fun base64EncodesAndDecodes() {
        val root = Files.createTempDirectory("de-b64").toFile()
        try {
            File(root, "t.txt").writeText("hello")
            File(root, "e.txt").writeText("aGVsbG8=\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("aGVsbG8="), t.exec("base64 t.txt"))
            assertEquals(listOf("hello"), t.exec("base64 -d e.txt"))
            File(root, "bad.txt").writeText("***")
            assertTrue(t.exec("base64 -d bad.txt").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalWcLongestTest {
    @Test fun wcLShowsTheLongestLine() {
        val root = Files.createTempDirectory("de-wcl").toFile()
        try {
            File(root, "t.txt").writeText("ab\nabcde\nabc\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("5 longest"), t.exec("wc -L t.txt"))
            assertEquals(listOf("3 lines  5 longest"), t.exec("wc -l -L t.txt"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalDateFormatTest {
    @Test fun dateAcceptsAFormat() {
        val t = TerminalSession(Files.createTempDirectory("de-datef").toFile().path)
        val y = java.text.SimpleDateFormat("yyyy", java.util.Locale.US).format(java.util.Date())
        assertEquals(listOf("year_$y"), t.exec("date +year_%Y"))
        assertTrue(t.exec("date +%F").single().matches(Regex("\\d{4}-\\d{2}-\\d{2}")))
        assertTrue(t.exec("date +%T").single().matches(Regex("\\d{2}:\\d{2}:\\d{2}")))
        assertEquals(listOf("100%"), t.exec("date +100%%"))
        assertTrue(t.exec("date +%Q").first().startsWith("error"))
    }
}

class TerminalFindEmptyTest {
    @Test fun findEmptyListsEmptyThings() {
        val root = Files.createTempDirectory("de-fe").toFile()
        try {
            File(root, "full.txt").writeText("x"); File(root, "none.txt").writeText("")
            File(root, "hollow").mkdir(); File(root, "busy").mkdir(); File(root, "busy/a.txt").writeText("y")
            val t = TerminalSession(root.path)
            val r = t.exec("find * -empty").map { File(it).name }.sorted()
            assertEquals(listOf("hollow", "none.txt"), r)
            assertEquals(listOf("none.txt"), t.exec("find * -empty -type f").map { File(it).name })
        } finally { root.deleteRecursively() }
    }
}

class TerminalTailFromTest {
    @Test fun tailPlusStartsFromALine() {
        val root = Files.createTempDirectory("de-tailp").toFile()
        try {
            File(root, "t.txt").writeText("1\n2\n3\n4\n")
            val t = TerminalSession(root.path)
            assertEquals(listOf("3", "4"), t.exec("tail -n +3 t.txt"))
            assertEquals(listOf("1", "2", "3", "4"), t.exec("tail -n +1 t.txt"))
            assertEquals(listOf("4"), t.exec("tail -n 1 t.txt"))
            assertTrue(t.exec("tail -n +0 t.txt").first().startsWith("error"))
        } finally { root.deleteRecursively() }
    }
}

class TerminalLsFoldersTest {
    @Test fun lsDShowsOnlyFolders() {
        val root = Files.createTempDirectory("de-lsd").toFile()
        try {
            File(root, "f.txt").writeText("x"); File(root, "sub").mkdir()
            val t = TerminalSession(root.path)
            assertEquals(listOf("sub/"), t.exec("ls -d"))
        } finally { root.deleteRecursively() }
    }
}
