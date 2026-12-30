package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
class ToolsDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun onlyOfferedToolsAreListed() {
        val ids = toolEntries(ExplorerActions(onFindDuplicates = {}, onApps = {}, onAutomations = {})).map { it.id }
        assertEquals(listOf("dup", "apps", "auto"), ids)
    }

    @Test fun recentToolsAreKeptFirstWithoutRepeats() {
        assertEquals(listOf("b", "a", "c"), pushRecentTool(listOf("a", "b", "c"), "b"))
        assertEquals(4, pushRecentTool(listOf("a", "b", "c", "d"), "e").size)
    }

    @Test fun clickingAToolRunsItAndRemembersIt() {
        var ran = false; var used: String? = null; var closed = false
        val e = toolEntries(ExplorerActions(onFindDuplicates = { ran = true }, onApps = {}))
        rule.setContent { DroidExplorerTheme { ToolsDialog(e, emptyList(), { used = it }, { closed = true }) } }
        rule.onNodeWithTag("tool-dup").performClick()
        rule.waitForIdle()
        assertTrue(ran && closed)
        assertEquals("dup", used)
    }

    @Test fun searchNarrowsTheListAndShowsRecent() {
        val e = toolEntries(ExplorerActions(onFindDuplicates = {}, onApps = {}))
        rule.setContent { DroidExplorerTheme { ToolsDialog(e, listOf("apps"), {}, {}) } }
        rule.onNodeWithTag("tool-recent-apps").assertExists()
        rule.onNodeWithTag("tools-search").performTextInput("zzzz")
        rule.onNodeWithTag("tools-none").assertExists()
    }
}
