package com.droidexplorer.feature.files

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.api.StorageItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NameIndexTest {
    private fun item(path: String, dir: Boolean = false) =
        StorageItem(path, path.substringAfterLast('/'), dir, 10, 1000, false)

    private fun index(max: Long = 300_000) =
        SqliteNameIndex(ApplicationProvider.getApplicationContext(), max).also { it.clear() }

    @Test fun findsItemsBelowTheRootOnly() {
        val ix = index()
        ix.replaceFolder("/s/a", listOf(item("/s/a/cat.txt"), item("/s/a/b", true)))
        ix.replaceFolder("/s/a/b", listOf(item("/s/a/b/cat2.txt")))
        ix.replaceFolder("/s/ab", listOf(item("/s/ab/cat3.txt")))
        val hits = ix.search("/s/a", SearchQuery.parse("cat"), 100).map { it.path }.sorted()
        assertEquals(listOf("/s/a/b/cat2.txt", "/s/a/cat.txt"), hits)
        assertEquals(1, ix.search("/s/a", SearchQuery.parse("cat"), 1).size)
    }

    @Test fun replacingAFolderDropsItsOldEntries() {
        val ix = index()
        ix.replaceFolder("/s", listOf(item("/s/old.txt"), item("/s/keep.txt")))
        ix.replaceFolder("/s", listOf(item("/s/keep.txt")))
        assertEquals(1L, ix.size())
        assertTrue(ix.search("/s", SearchQuery.parse("old"), 10).isEmpty())
    }

    @Test fun clearAndSizeLimitStartOver() {
        val ix = index(max = 2)
        ix.replaceFolder("/s", listOf(item("/s/1"), item("/s/2"), item("/s/3")))
        ix.replaceFolder("/t", listOf(item("/t/x")))
        assertEquals(1L, ix.size())
        ix.clear()
        assertEquals(0L, ix.size())
    }

    @Test fun coverageReportsOnlyWhatWasScannedAndHowOld() {
        var clock = 1_000L
        val ix = SqliteNameIndex(ApplicationProvider.getApplicationContext(), 300_000) { clock }.also { it.clear() }
        assertEquals(IndexCoverage(), ix.coverage("/s"))
        ix.replaceFolder("/s/a", listOf(item("/s/a/1")))
        clock = 5_000L
        ix.replaceFolder("/s/a/b", listOf(item("/s/a/b/2")))
        ix.replaceFolder("/s/ab", listOf(item("/s/ab/3")))
        assertEquals(IndexCoverage(2, 1_000L, 5_000L), ix.coverage("/s/a"))
        // Scanning the same folder again refreshes its time instead of adding a second row.
        clock = 9_000L
        ix.replaceFolder("/s/a", listOf(item("/s/a/1")))
        assertEquals(IndexCoverage(2, 5_000L, 9_000L), ix.coverage("/s/a"))
        assertEquals(IndexCoverage(), ix.coverage("/other"))
        ix.clear()
        assertEquals(IndexCoverage(), ix.coverage("/s/a"))
    }
}
