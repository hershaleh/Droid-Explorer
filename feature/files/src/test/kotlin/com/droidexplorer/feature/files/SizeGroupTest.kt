package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Test

class SizeGroupTest {
    private fun item(name: String, kb: Long?) = ExplorerItem(name, if (kb == null) ItemKind.Folder else ItemKind.Text, "", kb, DateGroup.Today)

    @Test
    fun bucketsFollowTheWindowsSizeRanges() {
        assertEquals(SizeBucket.Folders, sizeBucketOf(null))
        assertEquals(SizeBucket.Empty, sizeBucketOf(0))
        assertEquals(SizeBucket.Tiny, sizeBucketOf(10))
        assertEquals(SizeBucket.Small, sizeBucketOf(11))
        assertEquals(SizeBucket.Medium, sizeBucketOf(1024))
        assertEquals(SizeBucket.Large, sizeBucketOf(1025))
        assertEquals(SizeBucket.Huge, sizeBucketOf(100 * 1024))
        assertEquals(SizeBucket.Gigantic, sizeBucketOf(200 * 1024))
    }

    @Test
    fun groupingBySizeOrdersGroupsFromFoldersToGigantic() {
        val items = listOf(item("big", 300_000), item("dir", null), item("tiny", 3), item("tiny2", 4))
        val groups = groupItems(items, GroupBy.Size)
        assertEquals(listOf("dir", "tiny", "big"), groups.map { it.first!!.name })
        assertEquals(2, groups[1].second.size)
    }

    @Test
    fun groupingByNameUsesTheFirstLetter() {
        assertEquals("A", nameGroupOf("apple.txt"))
        assertEquals("#", nameGroupOf("2024.pdf"))
        assertEquals("B", nameGroupOf(".bashrc"))
        assertEquals("#", nameGroupOf("..."))
        val groups = groupItems(listOf(item("beta", 1), item("Alpha", 1), item("avocado", 1), item("9lives", 1)), GroupBy.Name)
        assertEquals(listOf("9lives", "Alpha", "beta"), groups.map { it.first!!.name })
        assertEquals(2, groups[1].second.size)
    }
}
