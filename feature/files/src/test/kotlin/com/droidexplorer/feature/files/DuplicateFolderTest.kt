package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateFolderTest {
    private fun g(vararg p: String) = DupGroup(10, p.map { DupFile(it, 10, 1) })

    @Test fun underMatchesTheFolderAndItsChildrenOnly() {
        assertTrue(DuplicateFinder.isUnder("/a/keep/x.jpg", "/a/keep"))
        assertTrue(DuplicateFinder.isUnder("/a/keep/x.jpg", "/a/keep/"))
        assertFalse(DuplicateFinder.isUnder("/a/keeper/x.jpg", "/a/keep"))
    }

    @Test fun picksCopiesOutsideTheFolderAndAlwaysKeepsOne() {
        val groups = listOf(
            g("/a/keep/1.jpg", "/b/1.jpg", "/c/1.jpg"),   // keep inside, remove two
            g("/b/2.jpg", "/c/2.jpg"),                    // none inside: untouched
            g("/a/keep/3.jpg", "/a/keep/sub/3.jpg"),      // both inside: nothing removed
        )
        assertEquals(setOf("/b/1.jpg", "/c/1.jpg"), DuplicateFinder.allOutside(groups, "/a/keep"))
    }
}
