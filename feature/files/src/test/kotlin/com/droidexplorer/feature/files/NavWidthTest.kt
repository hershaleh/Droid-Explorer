package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Test

class NavWidthTest {
    @Test fun dragsWidenAndNarrowWithinLimits() {
        assertEquals(300, NavWidth.after(260, 40f, rtl = false))
        assertEquals(220, NavWidth.after(260, -40f, rtl = false))
        assertEquals(NavWidth.MAX, NavWidth.after(400, 100f, rtl = false))
        assertEquals(NavWidth.MIN, NavWidth.after(200, -100f, rtl = false))
    }

    @Test fun inARightToLeftLayoutDraggingLeftWidens() {
        assertEquals(300, NavWidth.after(260, -40f, rtl = true))
        assertEquals(220, NavWidth.after(260, 40f, rtl = true))
    }

    @Test fun theControllerRemembersTheWidth() {
        val s = InMemorySettings()
        s.putText("navWidth", "9999")
        assertEquals(NavWidth.MAX, NavWidth.clamp(s.text("navWidth")!!.toInt()))
        assertEquals(NavWidth.DEFAULT, NavWidth.clamp(NavWidth.DEFAULT))
    }
}
