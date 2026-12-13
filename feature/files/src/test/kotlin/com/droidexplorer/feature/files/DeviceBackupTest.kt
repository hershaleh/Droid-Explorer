package com.droidexplorer.feature.files

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceBackupTest {
    private fun tmp(): File = java.nio.file.Files.createTempDirectory("bkup").toFile()
    private fun app(dir: File, pkg: String, splits: Int = 0): AppEntry {
        val base = File(dir, "$pkg-base.apk").apply { writeText("base-$pkg") }
        val sp = (1..splits).map { File(dir, "$pkg-split$it.apk").apply { writeText("split$it") }.path }
        return AppEntry("App $pkg", pkg, "1.0", base.path, sp, 10, false, 0)
    }

    @Test fun backsUpListApksAndFolders() {
        val root = tmp(); val src = File(root, "Pictures").apply { mkdirs() }; File(src, "a.jpg").writeText("aaa")
        val apks = File(root, "apks").apply { mkdirs() }
        val target = File(root, "sd").apply { mkdirs() }
        val apps = listOf(app(apks, "com.one"), app(apks, "com.two", 2), app(apks, "sys.x").copy(isSystem = true))
        val r = DeviceBackup.backup(target, apps, listOf(src), true, true, now = 1000)
        assertEquals(3, r.appsListed); assertEquals(2, r.apksSaved); assertEquals(1, r.filesCopied); assertTrue(r.failed.isEmpty())
        val s = assertNotNull(DeviceBackup.summary(target))
        assertEquals(3, s.appsListed); assertEquals(4, s.apkCount); assertEquals(1000L, s.lastRun)
        assertEquals(listOf("Pictures" to 1), s.folders)
        val again = DeviceBackup.backup(target, apps, listOf(src), true, true, now = 2000)
        assertEquals(0, again.apksSaved); assertEquals(2, again.apksKept); assertEquals(0, again.filesCopied)
    }

    @Test fun refusesTargetInsideSource() {
        val root = tmp(); val src = File(root, "Docs").apply { mkdirs() }
        assertEquals("inside-source", DeviceBackup.refusal(src, listOf(src)))
        assertNull(DeviceBackup.refusal(File(root, "other").apply { mkdirs() }, listOf(src)))
        assertEquals("no-target", DeviceBackup.refusal(File(root, "x/y/z"), emptyList()))
    }

    @Test fun restoreBringsBackOnlyMissingFilesAndDeletesNothing() {
        val root = tmp(); val src = File(root, "Documents").apply { mkdirs() }
        File(src, "keep.txt").writeText("one"); File(src, "lost.txt").writeText("two")
        val target = File(root, "sd").apply { mkdirs() }
        DeviceBackup.backup(target, emptyList(), listOf(src), false, false, now = 1)
        File(src, "lost.txt").delete(); File(src, "new.txt").writeText("later")
        val plan = assertNotNull(DeviceBackup.restorePlan(target, "Documents", src))
        assertEquals(1, plan.count(SyncOp.COPY_TO_RIGHT))
        val r = assertNotNull(DeviceBackup.restore(target, "Documents", src))
        assertEquals(1, r.done)
        assertEquals("two", File(src, "lost.txt").readText()); assertTrue(File(src, "new.txt").exists())
    }

    @Test fun noBackupMeansNullSummary() { assertNull(DeviceBackup.summary(tmp())); assertTrue(DeviceBackup.savedApks(tmp()).isEmpty()) }
}
