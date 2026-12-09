package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FolderSyncTest {
    private lateinit var dir: File
    private lateinit var l: File
    private lateinit var r: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-sync").toFile(); l = File(dir, "L").also { it.mkdirs() }; r = File(dir, "R").also { it.mkdirs() } }
    @After fun tearDown() { dir.deleteRecursively() }
    private fun f(root: File, rel: String, text: String, time: Long = 1_000_000L) = File(root, rel).also { it.parentFile.mkdirs(); it.writeText(text); it.setLastModified(time) }

    private fun runIt(mode: SyncMode) = FolderSync.run(l, r, FolderSync.plan(l, r, mode)!!, "T")

    @Test fun backupCopiesNewAndChangedButNeverDeletes() {
        f(l, "new.txt", "n"); f(l, "chg.txt", "left"); f(r, "chg.txt", "old"); f(r, "extra.txt", "keep me"); f(l, "d/deep.txt", "x")
        val rep = runIt(SyncMode.BACKUP)
        assertTrue(rep.failed.isEmpty())
        assertEquals("n", File(r, "new.txt").readText()); assertEquals("left", File(r, "chg.txt").readText()); assertEquals("x", File(r, "d/deep.txt").readText())
        assertTrue(File(r, "extra.txt").exists())
        assertEquals("old", File(r, "${FolderSync.VERSIONS}/T/chg.txt").readText())
    }

    @Test fun mirrorRemovesExtrasIntoTheVersionsFolder() {
        f(l, "a.txt", "a"); f(r, "gone.txt", "bye"); f(r, "olddir/x.txt", "y")
        runIt(SyncMode.MIRROR)
        assertFalse(File(r, "gone.txt").exists()); assertFalse(File(r, "olddir").exists())
        assertEquals("bye", File(r, "${FolderSync.VERSIONS}/T/gone.txt").readText())
        assertEquals("y", File(r, "${FolderSync.VERSIONS}/T/olddir/x.txt").readText())
        // a second run has nothing left to do, even though the versions folder exists on the right
        assertTrue(FolderSync.plan(l, r, SyncMode.MIRROR)!!.isEmpty)
    }

    @Test fun twoWayCopiesBothWaysAndTheNewerFileWins() {
        f(l, "onlyL.txt", "1"); f(r, "onlyR.txt", "2")
        f(l, "both.txt", "older", 1_000_000L); f(r, "both.txt", "newer", 2_000_000L)
        f(l, "tie.txt", "aaa", 5_000_000L); f(r, "tie.txt", "bbb", 5_000_000L)
        val plan = FolderSync.plan(l, r, SyncMode.TWO_WAY)!!
        assertEquals(1, plan.count(SyncOp.SKIP_CONFLICT))
        FolderSync.run(l, r, plan, "T")
        assertEquals("1", File(r, "onlyL.txt").readText()); assertEquals("2", File(l, "onlyR.txt").readText())
        assertEquals("newer", File(l, "both.txt").readText())
        assertEquals("aaa", File(l, "tie.txt").readText()); assertEquals("bbb", File(r, "tie.txt").readText())
    }

    @Test fun planIsReviewableAndCancelReturnsNull() {
        f(l, "a.txt", "a")
        val p = FolderSync.plan(l, r, SyncMode.BACKUP)!!
        assertEquals(listOf(SyncOp.COPY_TO_RIGHT), p.actions.map { it.op })
        assertFalse(File(r, "a.txt").exists())
        assertEquals(null, FolderSync.plan(l, r, SyncMode.BACKUP) { false })
        assertNotNull(p)
    }

    @Test fun copiesKeepTheModifiedTimeSoTheNextRunSeesThemAsSame() {
        f(l, "a.txt", "same", 3_000_000L)
        runIt(SyncMode.BACKUP)
        assertEquals(3_000_000L, File(r, "a.txt").lastModified())
        assertTrue(FolderSync.plan(l, r, SyncMode.BACKUP)!!.isEmpty)
    }
}
