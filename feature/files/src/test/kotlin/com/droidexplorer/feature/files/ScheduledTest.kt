package com.droidexplorer.feature.files

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ScheduledTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-sch").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun task(kind: String, left: File, right: File = File(dir, "none"), mode: SyncMode = SyncMode.BACKUP, id: String = "t1") =
        ScheduledTask(id, kind, "n|a me", left.path, right.path, mode, 24, true, 1000)

    @Test fun storeRoundTripsAwkwardTextAndUpdates() {
        val s = ScheduledStore(InMemorySettings())
        s.put(task(TaskKind.SYNC, File("/a b|c"), File("/d\ne")).copy(lastResult = "x|y\nz", lastRun = 5, lastOk = false))
        val t = s.get("t1")!!
        assertEquals("n|a me", t.name); assertEquals("/a b|c", t.left); assertEquals("/d\ne", t.right); assertEquals("x|y\nz", t.lastResult); assertFalse(t.lastOk)
        s.put(t.copy(enabled = false)); assertEquals(1, s.all().size); assertFalse(s.get("t1")!!.enabled)
        s.remove("t1"); assertNull(s.get("t1"))
    }

    @Test fun nextRunIsOneIntervalAfterTheLastOne() {
        val t = task(TaskKind.SYNC, dir)
        assertEquals(1000 + 24 * 3600_000L, t.nextRun)
        assertEquals(5000 + 24 * 3600_000L, t.copy(lastRun = 5000).nextRun)
    }

    @Test fun aBackupCopiesNewFilesAndTheNextRunHasNothingToDo() {
        val src = File(dir, "src").also { it.mkdirs() }; File(src, "a.txt").writeText("hello")
        val dst = File(dir, "dst")
        val r = TaskRunner.run(task(TaskKind.SYNC, src, dst))
        assertTrue(r.text, r.ok); assertEquals("hello", File(dst, "a.txt").readText())
        assertEquals("Nothing to do", TaskRunner.run(task(TaskKind.SYNC, src, dst)).text)
    }

    @Test fun aMirrorWithAnEmptySourceIsRefusedAndKeepsTheTarget() {
        val src = File(dir, "src").also { it.mkdirs() }
        val dst = File(dir, "dst").also { it.mkdirs() }; File(dst, "keep.txt").writeText("k")
        val r = TaskRunner.run(task(TaskKind.SYNC, src, dst, SyncMode.MIRROR))
        assertFalse(r.ok); assertTrue(File(dst, "keep.txt").exists())
    }

    @Test fun missingFoldersFailWithoutCrashing() {
        assertFalse(TaskRunner.run(task(TaskKind.SYNC, File(dir, "nope"), File(dir, "x"))).ok)
        assertFalse(TaskRunner.run(task(TaskKind.CLEANUP, File(dir, "nope"))).ok)
        assertFalse(TaskRunner.run(task("other", dir)).ok)
        assertFalse(TaskRunner.run(task(TaskKind.SYNC, dir, dir)).ok)
    }

    @Test fun cleanupRemovesOnlyTemporaryFiles() {
        File(dir, "keep.txt").writeText("k"); File(dir, "empty.txt").writeText(""); File(dir, "d").mkdirs()
        File(dir, "junk.tmp").writeText("zzz"); File(dir, "movie.mp4.part").writeText("p")
        val r = TaskRunner.run(task(TaskKind.CLEANUP, dir))
        assertTrue(r.text, r.ok)
        assertTrue(File(dir, "keep.txt").exists() && File(dir, "empty.txt").exists() && File(dir, "d").exists())
        assertFalse(File(dir, "junk.tmp").exists()); assertFalse(File(dir, "movie.mp4.part").exists())
        assertEquals("Nothing to remove", TaskRunner.run(task(TaskKind.CLEANUP, dir)).text)
    }

    @Test fun theScheduleIsHandedToWorkManagerAndCancelledWhenOffOrRemoved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
        val wm = WorkManager.getInstance(context)
        fun count(id: String) = wm.getWorkInfosForUniqueWork("scheduled-$id").get().count { !it.state.isFinished }
        val a = task(TaskKind.CLEANUP, dir, id = "a"); val b = task(TaskKind.CLEANUP, dir, id = "b")
        TaskScheduler.sync(context, listOf(a, b))
        assertEquals(1, count("a")); assertEquals(1, count("b"))
        TaskScheduler.sync(context, listOf(a.copy(enabled = false)), previous = listOf("a", "b"))
        assertEquals(0, count("a")); assertEquals(0, count("b"))
    }
}
