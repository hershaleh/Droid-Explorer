package com.droidexplorer.storage.local

import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferProgress
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FileTransferTest {
    private lateinit var root: File
    private val p = LocalStorageProvider()

    @Before fun setUp() {
        root = Files.createTempDirectory("de-tr").toFile()
        File(root, "dst").mkdirs()
    }

    @After fun tearDown() { root.deleteRecursively() }

    private fun file(rel: String, text: String) = File(root, rel).also { it.parentFile.mkdirs(); it.writeText(text) }

    private class Ask(val answer: ConflictDecision?) : TransferListener {
        var asked = 0
        var last: TransferProgress? = null
        override fun onConflict(conflict: Conflict): ConflictDecision? { asked++; return answer }
        override fun onProgress(progress: TransferProgress) { last = progress }
    }

    @Test fun conflictReplaceOverwritesWithNewContent() {
        val src = file("a.txt", "new"); file("dst/a.txt", "old")
        val l = Ask(ConflictDecision(ConflictChoice.REPLACE))
        val r = p.transfer(listOf(src.path), File(root, "dst").path, false, l)
        assertEquals("new", File(root, "dst/a.txt").readText())
        assertEquals(1, l.asked)
        assertEquals(listOf(File(root, "dst/a.txt").path), r.created)
        assertTrue(src.exists())
    }

    @Test fun conflictSkipKeepsOldAndCountsSkipped() {
        val src = file("a.txt", "new"); file("dst/a.txt", "old")
        val r = p.transfer(listOf(src.path), File(root, "dst").path, false, Ask(ConflictDecision(ConflictChoice.SKIP)))
        assertEquals("old", File(root, "dst/a.txt").readText())
        assertEquals(1, r.skipped)
        assertTrue(r.created.isEmpty())
    }

    @Test fun conflictKeepBothAddsNumber() {
        val src = file("a.txt", "new"); file("dst/a.txt", "old")
        p.transfer(listOf(src.path), File(root, "dst").path, false, Ask(ConflictDecision(ConflictChoice.KEEP_BOTH)))
        assertEquals("old", File(root, "dst/a.txt").readText())
        assertEquals("new", File(root, "dst/a (1).txt").readText())
    }

    @Test fun skipIdenticalSkipsSameSizeAndDateWithoutAsking() {
        val a = file("a.txt", "same"); val b = file("b.txt", "bbb")
        val da = file("dst/a.txt", "same"); file("dst/b.txt", "different size")
        da.setLastModified(a.lastModified())
        val l = Ask(ConflictDecision(ConflictChoice.SKIP, skipIdentical = true))
        val r = p.transfer(listOf(b.path, a.path), File(root, "dst").path, false, l)
        assertEquals(1, l.asked)
        assertEquals(2, r.skipped)
    }

    @Test fun pausedTransferWaitsUntilResumed() {
        val src = file("big.txt", "x".repeat(1000))
        val started = System.nanoTime()
        val l = object : TransferListener {
            override fun isPaused() = System.nanoTime() - started < 300_000_000L
        }
        p.transfer(listOf(src.path), File(root, "dst2").also { it.mkdirs() }.path, false, l)
        assertTrue((System.nanoTime() - started) >= 250_000_000L)
        assertTrue(File(root, "dst2/big.txt").exists())
    }

    @Test fun applyToAllAsksOnlyOnce() {
        val a = file("a.txt", "A2"); val b = file("b.txt", "B2")
        file("dst/a.txt", "A"); file("dst/b.txt", "B")
        val l = Ask(ConflictDecision(ConflictChoice.REPLACE, applyToAll = true))
        p.transfer(listOf(a.path, b.path), File(root, "dst").path, false, l)
        assertEquals(1, l.asked)
        assertEquals("A2", File(root, "dst/a.txt").readText())
        assertEquals("B2", File(root, "dst/b.txt").readText())
    }

    @Test fun cancellingTheQuestionCancelsAndLeavesFilesAlone() {
        val src = file("a.txt", "new"); file("dst/a.txt", "old")
        val r = p.transfer(listOf(src.path), File(root, "dst").path, false, Ask(null))
        assertTrue(r.cancelled)
        assertEquals("old", File(root, "dst/a.txt").readText())
    }

    @Test fun foldersMergeAndOnlyConflictingFilesAsk() {
        file("d/x.txt", "x"); file("d/y.txt", "y2")
        file("dst/d/y.txt", "y"); file("dst/d/z.txt", "z")
        val l = Ask(ConflictDecision(ConflictChoice.SKIP))
        p.transfer(listOf(File(root, "d").path), File(root, "dst").path, false, l)
        assertEquals(1, l.asked)
        assertEquals("x", File(root, "dst/d/x.txt").readText())
        assertEquals("y", File(root, "dst/d/y.txt").readText())
        assertEquals("z", File(root, "dst/d/z.txt").readText())
    }

    @Test fun sameFolderCopyNeverAsksAndUsesWindowsName() {
        val src = file("a.txt", "hi")
        val l = Ask(null)
        val r = p.transfer(listOf(src.path), root.path, false, l)
        assertEquals(0, l.asked)
        assertEquals(listOf(File(root, "a - עותק.txt").path), r.created)
    }

    @Test fun moveRemovesSourceAndMergesFolders() {
        file("d/x.txt", "x"); file("dst/d/y.txt", "y")
        p.transfer(listOf(File(root, "d").path), File(root, "dst").path, true, Ask(null))
        assertFalse(File(root, "d").exists())
        assertEquals("x", File(root, "dst/d/x.txt").readText())
        assertEquals("y", File(root, "dst/d/y.txt").readText())
    }

    @Test fun progressReachesTotals() {
        val big = File(root, "big.bin").also { it.writeBytes(ByteArray(1_000_000)) }
        val l = Ask(null)
        p.transfer(listOf(big.path), File(root, "dst").path, false, l)
        val last = l.last!!
        assertEquals(1_000_000L, last.doneBytes)
        assertEquals(1_000_000L, last.totalBytes)
        assertEquals(1, last.doneItems)
    }

    @Test fun cancelStopsAndRemovesPartialFile() {
        val big = File(root, "big.bin").also { it.writeBytes(ByteArray(3_000_000)) }
        var calls = 0
        val l = object : TransferListener {
            override fun isCancelled(): Boolean = ++calls > 3
        }
        val r = p.transfer(listOf(big.path), File(root, "dst").path, false, l)
        assertTrue(r.cancelled)
        assertEquals(emptyList<String>(), File(root, "dst").list()!!.toList())
    }

    @Test fun folderIntoItselfIsRefused() {
        file("d/x.txt", "x")
        val sub = File(root, "d/sub").also { it.mkdirs() }
        try {
            p.transfer(listOf(File(root, "d").path), sub.path, false, Ask(null))
            org.junit.Assert.fail()
        } catch (_: com.droidexplorer.storage.api.StorageException) {}
    }

    @Test fun copyReportsVerifiedOutcomeAndLeavesNoTemporaryFile() {
        val src = file("a.txt", "hello")
        val r = p.transfer(listOf(src.path), File(root, "dst").path, false, object : TransferListener {})
        val dst = File(root, "dst/a.txt")
        assertEquals(listOf(com.droidexplorer.storage.api.ItemOutcome(dst.path, com.droidexplorer.storage.api.ItemState.VERIFIED)), r.outcomes)
        assertEquals(listOf("a.txt"), File(root, "dst").list()!!.toList())
    }

    @Test fun moveAcrossCopyRemovesSourceOnlyAfterVerifiedCopy() {
        val src = file("b.txt", "data")
        val r = p.transfer(listOf(src.path), File(root, "dst").path, true, object : TransferListener {})
        assertFalse(src.exists())
        assertEquals("data", File(root, "dst/b.txt").readText())
        assertTrue(r.outcomes.all { it.state == com.droidexplorer.storage.api.ItemState.VERIFIED })
    }

    @Test fun staleTemporaryFilesFromACrashAreRemoved() {
        val stale = File(root, "dst/.old.txt.part").also { it.writeText("junk"); it.setLastModified(System.currentTimeMillis() - 3_600_000L) }
        val fresh = File(root, "dst/.new.txt.part").also { it.writeText("in use") }
        val src = file("c.txt", "x")
        p.transfer(listOf(src.path), File(root, "dst").path, false, object : TransferListener {})
        assertFalse(stale.exists())
        assertTrue(fresh.exists())
    }

    private fun bigSource(): File {
        val f = File(root, "big.bin")
        f.writeBytes(ByteArray(3 * 1024 * 1024) { (it % 251).toByte() })
        f.setLastModified(1_700_000_000_000L)
        return f
    }

    private fun leaveCrashedCopy(src: File, withMatchingNote: Boolean, tail: ByteArray): File {
        val dstDir = File(root, "dst").also { it.mkdirs() }
        val part = File(dstDir, ".big.bin.part")
        part.writeBytes(tail)
        val sig = "${src.canonicalPath}\n${src.length()}\n${if (withMatchingNote) src.lastModified() else 1L}"
        File(dstDir, ".big.bin.part.meta").writeText(sig)
        return part
    }

    @Test fun interruptedCopyContinuesWhenTheNoteMatchesTheSource() {
        val src = bigSource()
        val bytes = src.readBytes()
        // The first byte is altered on purpose: if the copy really continued, that earlier part is kept as is.
        val head = bytes.copyOf(2 * 1024 * 1024).also { it[0] = 99 }
        leaveCrashedCopy(src, true, head)
        p.transfer(listOf(src.path), File(root, "dst").path, false, object : TransferListener {})
        val out = File(root, "dst/big.bin").readBytes()
        assertEquals(bytes.size, out.size)
        assertEquals(99.toByte(), out[0])
        // The last megabyte before the crash point is rewound and rewritten from the source.
        assertTrue(out.copyOfRange(1024 * 1024 + 1, out.size).contentEquals(bytes.copyOfRange(1024 * 1024 + 1, bytes.size)))
        assertEquals(listOf("big.bin"), File(root, "dst").list()!!.toList())
    }

    @Test fun copyStartsOverWhenTheSourceChangedSinceTheCrash() {
        val src = bigSource()
        val bytes = src.readBytes()
        leaveCrashedCopy(src, false, bytes.copyOf(2 * 1024 * 1024).also { it[0] = 99 })
        p.transfer(listOf(src.path), File(root, "dst").path, false, object : TransferListener {})
        assertTrue(File(root, "dst/big.bin").readBytes().contentEquals(bytes))
    }

    @Test fun leftoverWithoutANoteNeverContinues() {
        val src = bigSource()
        val bytes = src.readBytes()
        val part = leaveCrashedCopy(src, true, bytes.copyOf(2 * 1024 * 1024).also { it[0] = 99 })
        File(root, "dst/.big.bin.part.meta").delete()
        assertTrue(part.exists())
        p.transfer(listOf(src.path), File(root, "dst").path, false, object : TransferListener {})
        assertTrue(File(root, "dst/big.bin").readBytes().contentEquals(bytes))
    }

    @Test fun oldNoteWithItsLeftoverIsRemovedAfterADay() {
        val src = file("small.txt", "x")
        val dir = File(root, "dst").also { it.mkdirs() }
        val part = File(dir, ".z.bin.part").also { it.writeText("old") }
        val note = File(dir, ".z.bin.part.meta").also { it.writeText("n"); it.setLastModified(System.currentTimeMillis() - 2 * 24 * 3_600_000L) }
        p.transfer(listOf(src.path), dir.path, false, object : TransferListener {})
        assertFalse(note.exists()); assertFalse(part.exists())
    }

    /** Makes copying "a.txt" fail: its temporary name is taken by a folder that cannot be removed. */
    private fun blockCopyOf(name: String, into: File): File {
        val blocker = File(into, ".$name.part")
        File(blocker, "x").also { it.parentFile.mkdirs(); it.writeText("x") }
        return blocker
    }

    private fun failingSetup(): Pair<List<String>, File> {
        val dst = File(root, "dst").also { it.mkdirs() }
        val a = file("a.txt", "A"); val b = file("b.txt", "B")
        blockCopyOf("a.txt", dst)
        return listOf(a.path, b.path) to dst
    }

    @Test fun failedItemStopsTheOperationWhenNobodyDecides() {
        val (srcs, dst) = failingSetup()
        try { p.transfer(srcs, dst.path, false, object : TransferListener {}); org.junit.Assert.fail() } catch (_: com.droidexplorer.storage.api.StorageException) {}
    }

    @Test fun skipLeavesTheFailedItemAndContinues() {
        val (srcs, dst) = failingSetup()
        val asked = mutableListOf<String>()
        val r = p.transfer(srcs, dst.path, false, object : TransferListener {
            override fun onError(item: com.droidexplorer.storage.api.StorageItem, message: String) =
                com.droidexplorer.storage.api.ErrorChoice.SKIP.also { asked += item.name }
        })
        assertEquals(listOf("a.txt"), asked)
        assertEquals(1, r.skipped)
        assertFalse(File(dst, "a.txt").exists())
        assertEquals("B", File(dst, "b.txt").readText())
    }

    @Test fun tryAgainSucceedsOnceTheCauseIsGone() {
        val (srcs, dst) = failingSetup()
        val r = p.transfer(srcs, dst.path, false, object : TransferListener {
            override fun onError(item: com.droidexplorer.storage.api.StorageItem, message: String): com.droidexplorer.storage.api.ErrorChoice {
                File(dst, ".a.txt.part").deleteRecursively() // the user fixed the problem
                return com.droidexplorer.storage.api.ErrorChoice.TRY_AGAIN
            }
        })
        assertEquals(0, r.skipped)
        assertEquals("A", File(dst, "a.txt").readText())
        assertEquals("B", File(dst, "b.txt").readText())
    }

    @Test fun cancelFromTheErrorDialogStopsEverything() {
        val (srcs, dst) = failingSetup()
        val r = p.transfer(srcs, dst.path, false, object : TransferListener {
            override fun onError(item: com.droidexplorer.storage.api.StorageItem, message: String) = com.droidexplorer.storage.api.ErrorChoice.CANCEL
        })
        assertTrue(r.cancelled)
        assertFalse(File(dst, "b.txt").exists())
    }
}
