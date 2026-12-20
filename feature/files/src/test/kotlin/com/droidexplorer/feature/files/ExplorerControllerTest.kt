package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.local.LocalStorageProvider
import java.io.File
import java.nio.file.Files
import java.util.Calendar
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ExplorerControllerTest {
    private lateinit var root: File

    @Before fun setUp() {
        root = Files.createTempDirectory("de-ctl").toFile()
        File(root, "a/b").mkdirs()
        File(root, "a/f.txt").writeText("x")
    }

    @After fun tearDown() { root.deleteRecursively() }

    private fun controller() = ExplorerController(LocalStorageProvider(), root.path)

    @Test fun navigationHistoryAndUp() {
        val c = controller()
        assertFalse(c.canBack)
        // From a volume root, Up leads to the "This device" page, as C:\\ leads to This PC.
        assertTrue(c.canUp)
        c.navigate(File(root, "a").path)
        c.navigate(File(root, "a/b").path)
        assertTrue(c.canBack && c.canUp)
        c.goBack()
        assertEquals(File(root, "a").path, c.currentPath)
        assertTrue(c.canForward)
        c.goForward()
        assertEquals(File(root, "a/b").path, c.currentPath)
        c.goUp(); c.goUp()
        assertEquals(root.path, c.currentPath)
        c.goUp()
        assertEquals(THIS_DEVICE, c.currentPath)
        assertFalse(c.canUp)
        c.load()
        assertEquals(1, c.items.size)
    }

    @Test fun newNavigationClearsForwardAndSelection() {
        val c = controller()
        c.navigate(File(root, "a").path)
        c.toggleSelect("x")
        c.goBack()
        assertTrue(c.selection.isEmpty())
        c.navigate(File(root, "a/b").path)
        assertFalse(c.canForward)
    }

    @Test fun loadListsFoldersFirstAndReportsErrors() {
        val c = controller()
        c.navigate(File(root, "a").path)
        c.load()
        assertEquals(listOf("b", "f.txt"), c.items.map { it.name })
        c.navigate(File(root, "missing").path)
        c.load()
        assertTrue(c.items.isEmpty())
        assertTrue(c.error != null)
    }

    @Test fun crumbPathsFollowTheCurrentFolder() {
        val c = controller()
        c.navigate(File(root, "a/b").path)
        assertEquals(listOf(root.path, File(root, "a").path, File(root, "a/b").path), c.crumbPaths())
    }

    @Test fun kindsAndSizes() {
        fun item(n: String, dir: Boolean = false, size: Long = 0) = StorageItem("/x/$n", n, dir, size, 0, false)
        assertEquals(ItemKind.Folder, ItemMapping.kindOf(item("d", true)))
        assertEquals(ItemKind.Pdf, ItemMapping.kindOf(item("A.PDF")))
        assertEquals(ItemKind.Apk, ItemMapping.kindOf(item("x.apk")))
        assertEquals(1L, ItemMapping.toRow(item("t.txt", size = 1), 0, false).sizeKb)
        assertEquals(null, ItemMapping.toRow(item("d", true), 0, false).sizeKb)
    }

    @Test fun dateGroupsFollowWindowsRules() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 26, 12, 0, 0) }.timeInMillis
        fun at(y: Int, m: Int, d: Int) = Calendar.getInstance().apply { set(y, m, d, 9, 0, 0) }.timeInMillis
        assertEquals(DateGroup.Today, ItemMapping.groupOf(at(2026, Calendar.NOVEMBER, 26), now))
        assertEquals(DateGroup.Yesterday, ItemMapping.groupOf(at(2026, Calendar.NOVEMBER, 25), now))
        // 22 Nov 2026 is a Sunday, the start of the current week.
        assertEquals(DateGroup.EarlierThisWeek, ItemMapping.groupOf(at(2026, Calendar.NOVEMBER, 23), now))
        assertEquals(DateGroup.LastWeek, ItemMapping.groupOf(at(2026, Calendar.NOVEMBER, 18), now))
        assertEquals(DateGroup.EarlierThisMonth, ItemMapping.groupOf(at(2026, Calendar.NOVEMBER, 2), now))
        assertEquals(DateGroup.LastMonth, ItemMapping.groupOf(at(2026, Calendar.OCTOBER, 10), now))
        assertEquals(DateGroup.EarlierThisYear, ItemMapping.groupOf(at(2026, Calendar.MARCH, 1), now))
        assertEquals(DateGroup.LongAgo, ItemMapping.groupOf(at(2024, Calendar.MARCH, 1), now))
    }

    @Test fun cutPasteMovesAndCopyPasteCopies() {
        val c = controller()
        c.load()
        val f = File(root, "a/f.txt").path
        c.navigate(File(root, "a").path); c.load()
        c.toggleSelect(f); c.copySelection()
        c.navigate(File(root, "a/b").path)
        assertEquals(null, c.paste())
        assertTrue(File(root, "a/b/f.txt").exists() && File(root, "a/f.txt").exists())
        c.navigate(File(root, "a").path)
        c.toggleSelect(f); c.cutSelection()
        c.navigate(root.path)
        assertEquals(null, c.paste())
        assertTrue(File(root, "f.txt").exists() && !File(root, "a/f.txt").exists())
        assertTrue(c.clipboard.isEmpty())
    }

    @Test fun createRenameDeleteAndErrors() {
        val c = controller()
        assertEquals(null, c.createFolder("n"))
        assertTrue(c.createFolder("n") != null)
        c.load()
        c.toggleSelect(File(root, "n").path)
        assertEquals(null, c.renameSelected("m"))
        assertTrue(File(root, "m").isDirectory)
        c.clearSelection(); c.toggleSelect(File(root, "m").path)
        assertEquals(null, c.deleteSelected())
        assertFalse(File(root, "m").exists())
        assertTrue(c.renameSelected("z") != null)
    }

    @Test fun uniqueNameLikeWindows() {
        val c = controller()
        c.load()
        assertEquals("a (2)", c.uniqueName("a"))
        assertEquals("new", c.uniqueName("new"))
    }

    @Test fun uniqueFileNameKeepsTheExtensionAtTheEnd() {
        val c = controller()
        c.navigate(File(root, "a").path); c.load()
        assertEquals("New.txt", c.uniqueFileName("New", "txt"))
        File(root, "a/New.txt").writeText("")
        c.load()
        assertEquals("New (2).txt", c.uniqueFileName("New", "txt"))
    }

    @Test fun selectByPatternUsesSearchSyntaxAndCanAddToTheSelection() {
        val c = controller()
        c.navigate(File(root, "a").path)
        File(root, "a/p1.jpg").writeText("x"); File(root, "a/p2.JPG").writeText("x"); File(root, "a/n.txt").writeText("x")
        c.load()
        assertEquals(2, c.matching("*.jpg").size)
        assertEquals(0, c.matching("   ").size)
        assertEquals(2, c.selectMatching("*.jpg", add = false))
        assertEquals(2, c.selection.size)
        c.toggleSelect(File(root, "a/n.txt").path)
        assertEquals(3, c.selection.size)
        c.selectMatching("n.txt", add = false)
        assertEquals(setOf(File(root, "a/n.txt").path), c.selection)
        c.selectMatching("*.jpg", add = true)
        assertEquals(3, c.selection.size)
    }

    @Test fun undoRenameRestoresOldName() {
        val c = controller()
        val old = File(root, "a/f.txt").path
        c.navigate(File(root, "a").path); c.load()
        assertEquals(null, c.renameTo(old, "g.txt"))
        assertTrue(File(root, "a/g.txt").exists())
        assertEquals(null, c.undo())
        assertTrue(File(root, "a/f.txt").exists())
        assertFalse(File(root, "a/g.txt").exists())
        assertEquals(null, c.lastUndo)
    }

    @Test fun redoRepeatsWhatUndoReversedAndANewActionClearsIt() {
        val c = controller()
        val old = File(root, "a/f.txt").path
        c.navigate(File(root, "a").path); c.load()
        assertEquals(null, c.renameTo(old, "g.txt"))
        assertEquals(null, c.lastRedo)
        assertEquals(null, c.undo())
        assertTrue(c.lastRedo is UndoOp.Renamed)
        assertEquals(null, c.redo())
        assertTrue(File(root, "a/g.txt").exists()); assertFalse(File(root, "a/f.txt").exists())
        assertTrue(c.lastUndo is UndoOp.Renamed); assertEquals(null, c.lastRedo)
        // undo, then do something new: the redo history is gone
        c.undo()
        assertEquals(null, c.createFolder("fresh").also { c.recordUndo(UndoOp.CreatedFolder(File(root, "a/fresh").path)) })
        assertEquals(null, c.lastRedo)
        assertEquals(null, c.redo())
    }

    @Test fun redoCopyAndMoveAndNewFolder() {
        val c = controller()
        c.navigate(File(root, "a").path); c.load()
        val f = File(root, "a/f.txt").path
        c.toggleSelect(f); c.copySelection()
        c.navigate(File(root, "a/b").path); c.load()
        c.pasteWith(object : com.droidexplorer.storage.api.TransferListener {})
        c.undo(); assertFalse(File(root, "a/b/f.txt").exists())
        assertEquals(null, c.redo()); assertTrue(File(root, "a/b/f.txt").exists()); assertTrue(File(root, "a/f.txt").exists())
        c.undo(); assertFalse(File(root, "a/b/f.txt").exists())

        c.createFolder("nf"); c.recordUndo(UndoOp.CreatedFolder(File(root, "a/b/nf").path))
        c.undo(); assertFalse(File(root, "a/b/nf").exists())
        c.redo(); assertTrue(File(root, "a/b/nf").isDirectory)
    }

    @Test fun undoCopyDeletesCopiesAndUndoMoveBringsBack() {
        val c = controller()
        c.navigate(File(root, "a").path); c.load()
        val f = File(root, "a/f.txt").path
        c.toggleSelect(f); c.copySelection()
        c.navigate(File(root, "a/b").path); c.load()
        assertTrue(c.pasteWith(object : com.droidexplorer.storage.api.TransferListener {}).isSuccess)
        assertTrue(File(root, "a/b/f.txt").exists())
        c.undo()
        assertFalse(File(root, "a/b/f.txt").exists())
        assertTrue(File(root, "a/f.txt").exists())

        c.toggleSelect(f); c.cutSelection()
        c.pasteWith(object : com.droidexplorer.storage.api.TransferListener {})
        assertFalse(File(root, "a/f.txt").exists())
        c.undo()
        assertTrue(File(root, "a/f.txt").exists())
        assertFalse(File(root, "a/b/f.txt").exists())
    }

    @Test fun favoritesAndSettingsPersist() {
        val settings = InMemorySettings()
        val c1 = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
        val dir = File(root, "a").path
        c1.toggleFavorite(dir)
        c1.changeShowHidden(true)
        c1.chooseViewMode(ViewMode.Tiles)
        val c2 = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
        assertTrue(c2.isFavorite(dir))
        assertTrue(c2.showHidden)
        assertEquals(ViewMode.Tiles, c2.viewMode)
        c2.toggleFavorite(dir)
        assertFalse(c2.isFavorite(dir))
    }

    @Test fun contentSearchFindsOnlyFilesWithTheWords() {
        File(root, "a/b/notes.txt").writeText("the secret plan")
        File(root, "a/other.txt").writeText("nothing here")
        val c = controller()
        c.updateQuery("content:secret")
        val hits = c.searchNow()
        assertEquals(listOf("notes.txt"), hits.map { it.name })
    }

    @Test fun savedAndRecentSearchesPersist() {
        val settings = InMemorySettings()
        val c = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
        c.updateQuery("kind:image")
        c.rememberSearch(); c.rememberSearch()
        assertEquals(1, c.recentSearches.size)
        c.toggleSavedSearch()
        assertTrue(c.isCurrentSearchSaved)
        val c2 = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
        assertEquals(c.savedSearches, c2.savedSearches)
        assertEquals(c.recentSearches, c2.recentSearches)
        c2.navigate(File(root, "a").path)
        c2.applySearch(c2.savedSearches.first())
        assertEquals(root.path, c2.currentPath)
        assertEquals("kind:image", c2.query)
        c2.toggleSavedSearch()
        assertTrue(c2.savedSearches.isEmpty())
    }

    private class FakeIndex : NameIndex {
        val folders = mutableMapOf<String, List<StorageItem>>()
        var canned: List<StorageItem> = emptyList()
        override fun replaceFolder(folder: String, items: List<StorageItem>) { folders[folder] = items }
        override fun search(root: String, query: SearchQuery, limit: Int) = canned.filter { query.matches(it) }
        override fun clear() { folders.clear() }
        override fun size() = folders.values.sumOf { it.size }.toLong()
    }

    @Test fun listingsFeedTheIndexAndIndexedHitsAppearAtOnce() {
        val ix = FakeIndex()
        val c = ExplorerController(LocalStorageProvider(), root.path, nameIndex = ix)
        c.load()
        assertTrue(ix.folders.containsKey(root.path))
        // The index knows a file that exists; it is offered before the real scan, which then agrees.
        val real = File(root, "a/f.txt")
        ix.canned = listOf(StorageItem(real.path, real.name, false, 1, 1, false), StorageItem("/gone/f.txt", "f.txt", false, 1, 1, false))
        c.updateQuery("f.txt")
        c.load()
        assertEquals(listOf(real.path), c.items.map { it.path })
    }

    @Test fun indexCanBeSwitchedOffClearedAndRecentSearchesForgotten() {
        val ix = FakeIndex()
        val settings = InMemorySettings()
        val c = ExplorerController(LocalStorageProvider(), root.path, settings = settings, nameIndex = ix)
        c.changeUseIndex(false)
        c.load()
        assertTrue(ix.folders.isEmpty())
        assertFalse(ExplorerController(LocalStorageProvider(), root.path, settings = settings).useIndex)
        c.changeUseIndex(true)
        c.load()
        assertEquals(1, ix.folders.size)
        c.clearIndex()
        assertEquals(0, ix.folders.size)
        c.updateQuery("x"); c.rememberSearch()
        c.clearRecentSearches()
        assertTrue(c.recentSearches.isEmpty())
    }

    private fun binController() = ExplorerController(LocalStorageProvider(), root.path, bin = com.droidexplorer.storage.local.LocalRecycleBin(listOf(root.path)))

    @Test fun deleteGoesToTheBinAndUndoOrRestoreBringsItBack() {
        val f = File(root, "a/f.txt")
        val c = binController()
        c.navigate(File(root, "a").path); c.load()
        c.toggleSelect(f.path)
        assertTrue(c.canUseBin)
        assertEquals(null, c.deleteSelected())
        assertFalse(f.exists())
        assertTrue(c.lastUndo is UndoOp.Deleted)
        assertEquals(null, c.undo())
        assertTrue(f.exists())
        assertEquals(null, c.redo())
        assertFalse(f.exists())
        assertEquals(null, c.undo())
        assertTrue(f.exists())
        // delete again, then restore from the bin view
        c.toggleSelect(f.path); c.deleteSelected()
        c.navigate(RECYCLE_BIN); c.load()
        assertEquals(listOf("f.txt"), c.items.map { it.name })
        assertEquals(File(root, "a").path, c.originalFolderOf(c.items.single().path))
        c.toggleSelect(c.items.single().path)
        assertEquals(null, c.restoreSelected())
        assertTrue(f.exists())
    }

    @Test fun permanentDeleteAndEmptyBinRemoveForGood() {
        val f = File(root, "a/f.txt")
        val c = binController()
        c.navigate(File(root, "a").path); c.load()
        c.toggleSelect(f.path)
        assertEquals(null, c.deleteSelected(permanent = true))
        assertFalse(f.exists())
        c.navigate(RECYCLE_BIN); c.load()
        assertTrue(c.items.isEmpty())
        // a second file, binned and then emptied
        File(root, "a/g.txt").writeText("g")
        c.navigate(File(root, "a").path); c.load()
        c.toggleSelect(File(root, "a/g.txt").path); c.deleteSelected()
        c.navigate(RECYCLE_BIN); c.load()
        assertEquals(1, c.items.size)
        assertEquals(null, c.emptyBin()); c.load()
        assertTrue(c.items.isEmpty())
    }

    @Test fun hiddenColumnsPersistAndIgnoreUnknownIds() {
        val settings = InMemorySettings()
        val c1 = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
        c1.toggleColumn("size"); c1.toggleColumn("nonsense"); c1.toggleColumn("type")
        assertEquals(setOf("size", "type"), c1.hiddenColumns)
        c1.toggleColumn("size")
        val c2 = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
        assertEquals(setOf("type"), c2.hiddenColumns)
    }

    @Test fun showInFolderOpensTheParentAndSelectsTheItem() {
        val c = controller()
        val target = File(root, "a/f.txt").path
        assertTrue(c.showInFolder(target))
        assertEquals(File(root, "a").path, c.currentPath)
        assertEquals(setOf(target), c.selection)
        assertEquals("", c.query)
    }
}
