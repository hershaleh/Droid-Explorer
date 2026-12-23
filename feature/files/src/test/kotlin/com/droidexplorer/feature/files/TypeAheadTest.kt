package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypeAheadTest {
    private fun item(n: String) = ExplorerItem(n, ItemKind.Text, "", 1, DateGroup.Today)
    private val items = listOf(item("alpha.txt"), item("Beta.txt"), item("bravo.txt"))

    @Test fun jumpsToFirstMatchIgnoringCase() {
        assertEquals("Beta.txt", TypeAhead.find(items, "be")?.name)
        assertEquals("alpha.txt", TypeAhead.find(items, "A")?.name)
        assertNull(TypeAhead.find(items, "z"))
    }

    @Test fun lettersAccumulateUntilThePauseThenStartOver() {
        var t = 0L
        val ta = TypeAhead({ t }, 1000)
        assertEquals("Beta.txt", ta.type('b', items)?.name)
        t = 500
        assertEquals("bravo.txt", ta.type('r', items)?.name)
        t = 3000
        assertEquals("alpha.txt", ta.type('a', items)?.name)
    }
}
