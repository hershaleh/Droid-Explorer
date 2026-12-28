package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Test

class NavGroupsTest {
    @Test fun unknownAndMissingGroupsAreFixed() {
        assertEquals(listOf("device", "quick"), NavGroups.order(listOf("device", "zzz")))
        assertEquals(listOf("quick", "device"), NavGroups.order(emptyList()))
    }

    @Test fun groupsMoveButStayInRange() {
        val o = NavGroups.all
        assertEquals(listOf("device", "quick"), NavGroups.move(o, "quick", 1))
        assertEquals(o, NavGroups.move(o, "quick", -1))
        assertEquals(o, NavGroups.move(o, "nope", 1))
    }

    @Test fun oneGroupAlwaysStaysVisible() {
        val o = NavGroups.all
        val h = NavGroups.hide(emptySet(), "quick", o)
        assertEquals(setOf("quick"), h)
        assertEquals(h, NavGroups.hide(h, "device", o))
        assertEquals(listOf("device"), NavGroups.visible(o, h))
        assertEquals(emptySet<String>(), NavGroups.show(h, "quick"))
    }
}
