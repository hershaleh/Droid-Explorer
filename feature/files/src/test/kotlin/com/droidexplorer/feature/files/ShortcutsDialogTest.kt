package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
class ShortcutsDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theListShowsEveryShortcutOnce() {
        val keys = ShortcutList.all.map { it.keys }
        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.contains("F1") && keys.contains("Ctrl+S"))
        rule.setContent { DroidExplorerTheme { ShortcutsDialog { } } }
        rule.onNodeWithTag("shortcuts-list").assertExists()
    }
}
