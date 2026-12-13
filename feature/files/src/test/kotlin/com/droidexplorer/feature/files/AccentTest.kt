package com.droidexplorer.feature.files

import androidx.compose.ui.graphics.Color
import com.droidexplorer.ui.design.AccentPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AccentTest {
    @Test fun knownKeysGiveColoursUnknownGiveNull() {
        assertEquals(Color(0xFF0067C0), AccentPalette.color("blue"))
        assertNull(AccentPalette.color(null)); assertNull(AccentPalette.color("nope"))
        assertEquals(9, AccentPalette.colors.size)
    }

    @Test fun textColourIsLighterOnDarkAndDarkerOnLight() {
        val a = AccentPalette.colors.getValue("teal")
        val light = AccentPalette.textFor(a, false); val dark = AccentPalette.textFor(a, true)
        assertNotEquals(light, dark)
        assert(light.red + light.green + light.blue < a.red + a.green + a.blue)
        assert(dark.red + dark.green + dark.blue > a.red + a.green + a.blue)
    }

    @Test fun choiceIsKeptInSettings() {
        val s = InMemorySettings()
        s.putText("accent", "green"); assertEquals("green", s.text("accent"))
        s.putText("accent", null); assertNull(s.text("accent"))
    }
}
