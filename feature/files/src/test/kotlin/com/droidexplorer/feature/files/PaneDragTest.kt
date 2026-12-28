package com.droidexplorer.feature.files

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class PaneDragTest {
    @get:Rule val rule = createComposeRule()

    @Test fun filesDroppedOnTheOtherPaneAreHandedToIt() {
        val b = PaneBridge()
        b.bounds["a"] = Rect(0f, 0f, 100f, 100f)
        b.bounds["b"] = Rect(100f, 0f, 200f, 100f)
        var got: List<String>? = null
        b.onDrop["b"] = { got = it }
        assertFalse(b.drop(listOf("/x"), Offset(50f, 50f), "a"))
        assertTrue(b.drop(listOf("/x", "/y"), Offset(150f, 50f), "a"))
        assertEquals(listOf("/x", "/y"), got)
        assertFalse(b.drop(emptyList(), Offset(150f, 50f), "a"))
        assertEquals(null, b.targetAt(Offset(500f, 500f), "a"))
    }

    @Test fun draggingTheChipReportsWhereItWasReleased() {
        var dropped: Offset? = null
        rule.setContent { DroidExplorerTheme { PaneDragChip(2, onDropAt = { dropped = it; true }) } }
        rule.onNodeWithTag("pane-drag-chip").performTouchInput { swipe(center, center + Offset(120f, 0f)) }
        rule.waitForIdle()
        assertTrue(dropped != null)
    }
}
