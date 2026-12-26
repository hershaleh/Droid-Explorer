package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class ShortcutCheckTest {
    @get:Rule val rule = createComposeRule()

    @Test fun brokenOnesAreThoseWhoseFolderIsGone() {
        val m = mapOf("open:/a" to "/a", "open:/b" to "/b", "open:/c" to "/c")
        assertEquals(listOf("open:/b", "open:/c"), Shortcuts.broken(m) { it == "/a" })
        assertEquals(emptyList<String>(), Shortcuts.broken(m) { true })
    }

    @Test fun theDialogListsBrokenFoldersAndOffersToSwitchThemOff() {
        var off = false
        rule.setContent { DroidExplorerTheme { ShortcutCheckDialog(3, listOf("/gone", "/lost"), onDisable = { off = true }, onClose = {}) } }
        rule.onNodeWithTag("sck-broken").assertExists()
        assertEquals(2, rule.onAllNodesWithTag("sck-row").fetchSemanticsNodes().size)
        rule.onNodeWithText("Switch them off").performClick()
        assertTrue(off)
    }

    @Test fun nothingPinnedAndAllFineAreSaidPlainly() {
        rule.setContent { DroidExplorerTheme { ShortcutCheckDialog(0, emptyList(), {}, {}) } }
        rule.onNodeWithTag("sck-none").assertExists()
    }
}
