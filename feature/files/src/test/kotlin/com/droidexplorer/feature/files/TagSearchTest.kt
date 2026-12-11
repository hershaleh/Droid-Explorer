package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.local.LocalStorageProvider
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagSearchTest {
    private fun item(p: String) = StorageItem(p, p.substringAfterLast('/'), false, 1, 0, false)

    @Test fun theTagWordFindsItemsWithAllTheLabels() {
        val tags = mapOf("/a/x.txt" to listOf("Work", "Urgent"), "/a/y.txt" to listOf("work"))
        val q = SearchQuery.parse("tag:work tag:urgent", tagsOf = { tags[it].orEmpty() })
        assertTrue(q.matches(item("/a/x.txt"))); assertFalse(q.matches(item("/a/y.txt"))); assertFalse(q.matches(item("/a/z.txt")))
        assertFalse(q.isEmpty)
        assertTrue(SearchQuery.parse("תגית:work", tagsOf = { tags[it].orEmpty() }).matches(item("/a/y.txt")))
        assertTrue(SearchQuery.parse("tag:\"big job\"", tagsOf = { listOf("Big Job") }).matches(item("/q")))
    }

    @Test fun searchingByTagInAFolderAndRenameKeepsTheLabels() {
        val root = Files.createTempDirectory("de-tag").toFile()
        try {
            File(root, "a.txt").writeText("1"); File(root, "sub").mkdirs(); File(root, "sub/b.txt").writeText("2"); File(root, "c.txt").writeText("3")
            val s = InMemorySettings(); val store = TagStore(s)
            store.add(listOf(File(root, "a.txt").path, File(root, "sub/b.txt").path), "Trip")
            val c = ExplorerController(LocalStorageProvider(), root.path, settings = s)
            c.load()
            c.updateQuery("tag:trip")
            assertEquals(setOf("a.txt", "b.txt"), c.searchNow().map { it.name }.toSet())
            c.updateQuery("")
            assertEquals(null, c.renameTo(File(root, "a.txt").path, "renamed.txt"))
            assertEquals(listOf("Trip"), store.tagsOf(File(root, "renamed.txt").path))
            assertEquals(emptyList<String>(), store.tagsOf(File(root, "a.txt").path))
        } finally { root.deleteRecursively() }
    }

    @Test fun twoStoresOnTheSameSettingsAgree() {
        val s = InMemorySettings(); val a = TagStore(s); val b = TagStore(s)
        a.add(listOf("/p"), "x")
        assertEquals(listOf("x"), b.tagsOf("/p"))
        assertEquals(mapOf("/p" to listOf("x")), b.snapshot())
    }
}
