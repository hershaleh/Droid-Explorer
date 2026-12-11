package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
@Config(sdk = [34], qualifiers = "en-w600dp-h900dp-xhdpi")
class TagsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun labelsAreAddedRemovedAndSaved() {
        val s = InMemorySettings(); val t = TagStore(s)
        assertTrue(t.add(listOf("/a/x.txt", "/a/y.txt"), " Work, urgent "))
        assertFalse(t.add(listOf("/a/x.txt"), " ,, "))
        t.add(listOf("/a/x.txt"), "WORK URGENT"); t.add(listOf("/a/x.txt"), "Home")
        assertEquals(listOf("Work urgent", "Home"), t.tagsOf("/a/x.txt"))
        assertEquals(listOf("/a/x.txt", "/a/y.txt"), t.pathsWith("work urgent"))
        assertEquals(listOf("Work urgent" to 2, "Home" to 1), t.all())
        val again = TagStore(s)
        assertEquals(listOf("Work urgent", "Home"), again.tagsOf("/a/x.txt"))
        again.remove(listOf("/a/y.txt"), "WORK URGENT"); assertEquals(emptyList<String>(), again.tagsOf("/a/y.txt"))
        assertEquals(1, TagStore(s).all().first().second)
    }

    @Test fun renamedAndMissingItemsAreHandled() {
        val t = TagStore(InMemorySettings())
        t.add(listOf("/a/dir", "/a/dir/f.txt", "/a/other"), "k")
        t.moved("/a/dir", "/b/new")
        assertEquals(listOf("/a/other", "/b/new", "/b/new/f.txt"), t.pathsWith("k"))
        assertEquals(2, t.forgetMissing { it == "/a/other" })
        assertEquals(listOf("/a/other"), t.pathsWith("k"))
    }

    @Test fun theDialogTagsTheSelectedItemsAndListsThem() {
        val t = TagStore(InMemorySettings())
        rule.setContent { DroidExplorerTheme { Column { TagsDialog(t, listOf("/a/x.txt"), onShow = {}, onClose = {}) } } }
        rule.onNodeWithTag("tg-none").assertExists()
        rule.onNodeWithTag("tg-input").performTextInput("Trip")
        rule.onNodeWithTag("tg-add").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tg-label").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("Trip"), t.tagsOf("/a/x.txt"))
        rule.onNodeWithTag("tg-label").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tg-item").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("tg-remove-Trip").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tg-none").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(t.all().isEmpty())
    }
}
