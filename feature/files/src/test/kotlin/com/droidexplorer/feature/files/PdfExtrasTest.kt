package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Test

class PdfExtrasTest {
    @Test fun bookmarksToggleAndStaySortedPerFile() {
        val b = PdfBookmarks(InMemorySettings())
        assertEquals(listOf(3), b.toggle("/a.pdf", 3))
        assertEquals(listOf(1, 3), b.toggle("/a.pdf", 1))
        assertEquals(listOf(1), b.toggle("/a.pdf", 3))
        assertEquals(emptyList<Int>(), b.pages("/b.pdf"))
    }
    @Test fun withoutSettingsNothingIsKept() {
        assertEquals(emptyList<Int>(), PdfBookmarks(null).toggle("/a.pdf", 2))
    }
}
