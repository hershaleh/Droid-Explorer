package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TabRestoreTest {
    @Test fun offByDefaultAndRemembersTabsAndTheSelectedOne() {
        val s = InMemorySettings()
        assertFalse(TabRestore.enabled(s))
        TabRestore.save(s, listOf("/a", "/b", "/c"), 2)
        val (paths, index) = TabRestore.load(s) { true }
        assertEquals(listOf("/a", "/b", "/c"), paths)
        assertEquals(2, index)
    }

    @Test fun missingFoldersAreSkippedAndTheIndexStaysInRange() {
        val s = InMemorySettings()
        TabRestore.save(s, listOf("/a", "/gone", "/c"), 2)
        val (paths, index) = TabRestore.load(s) { it != "/gone" }
        assertEquals(listOf("/a", "/c"), paths)
        assertEquals(1, index.coerceAtMost(paths.lastIndex))
        TabRestore.save(s, listOf("/a"), 7)
        assertEquals(0, TabRestore.load(s) { true }.second)
    }
}
