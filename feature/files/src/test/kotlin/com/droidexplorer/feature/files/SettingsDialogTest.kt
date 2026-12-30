package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
class SettingsDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun switchesReflectTheCurrentState() {
        val items = settingsItems(ExplorerActions(showHidden = true, hideExtensions = false))
        assertEquals(true, items.first { it.id == "hidden" }.checked)
        assertEquals(false, items.first { it.id == "extensions" }.checked)
    }

    @Test fun categoriesShowTheirOwnRowsAndRunThem() {
        var accent = false
        val items = settingsItems(ExplorerActions(onAccent = { accent = true }, onOptions = {}))
        rule.setContent { DroidExplorerTheme { SettingsDialog(items, {}) } }
        rule.onNodeWithTag("set-options").assertExists()
        rule.onNodeWithTag("set-cat-APPEARANCE").performClick()
        rule.onNodeWithTag("set-accent").performClick()
        rule.waitForIdle()
        assertTrue(accent)
    }

    @Test fun anEmptyCategoryTellsSo() {
        rule.setContent { DroidExplorerTheme { SettingsDialog(emptyList(), {}) } }
        rule.onNodeWithTag("set-empty").assertExists()
    }
}
