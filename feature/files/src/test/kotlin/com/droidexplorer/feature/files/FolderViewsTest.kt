package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.SortKey
import com.droidexplorer.storage.api.SortOrder
import com.droidexplorer.storage.local.LocalStorageProvider
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class FolderViewsTest {
    private lateinit var root: File

    @Before fun setUp() { root = Files.createTempDirectory("de-fv").toFile(); File(root, "a").mkdirs(); File(root, "b").mkdirs() }

    @After fun tearDown() { root.deleteRecursively() }

    @Test fun storeRoundTripsAndKeepsPathsWithSpecialCharacters() {
        val fv = FolderViews(InMemorySettings())
        val v = FolderView(ViewMode.Tiles, SortOrder(SortKey.SIZE, false))
        fv.put("/sdcard/My folder/שלום", v)
        assertEquals(v, fv.get("/sdcard/My folder/שלום"))
        assertNull(fv.get("/other"))
    }

    @Test fun oldestEntriesDropWhenOverTheLimit() {
        val fv = FolderViews(InMemorySettings(), limit = 3)
        (1..5).forEach { fv.put("/f$it", FolderView(ViewMode.List, SortOrder())) }
        assertNull(fv.get("/f1")); assertNull(fv.get("/f2"))
        assertEquals(ViewMode.List, fv.get("/f5")!!.viewMode)
    }

    @Test fun damagedStoredLinesAreIgnored() {
        val s = InMemorySettings()
        s.putList("folderViews", listOf("garbage", "Nope\tNAME\ttrue\t/x", "Tiles\tNAME\ttrue\t/ok"))
        assertEquals(ViewMode.Tiles, FolderViews(s).get("/ok")!!.viewMode)
        assertNull(FolderViews(s).get("/x"))
    }

    @Test fun eachFolderRemembersItsOwnViewAndSort() {
        val s = InMemorySettings()
        val c = ExplorerController(LocalStorageProvider(), root.path, settings = s)
        val a = File(root, "a").path; val b = File(root, "b").path
        c.navigate(a)
        c.chooseViewMode(ViewMode.Tiles)
        c.changeSort(SortOrder(SortKey.SIZE, false))
        c.navigate(b)
        assertEquals(ViewMode.Details, c.viewMode)
        assertEquals(SortOrder(SortKey.NAME, true), c.sort)
        c.navigate(a)
        assertEquals(ViewMode.Tiles, c.viewMode)
        assertEquals(SortOrder(SortKey.SIZE, false), c.sort)
        // A new controller (a new tab or the next launch) sees the same folder the same way.
        val c2 = ExplorerController(LocalStorageProvider(), a, settings = s)
        assertEquals(ViewMode.Tiles, c2.viewMode)
    }
}
