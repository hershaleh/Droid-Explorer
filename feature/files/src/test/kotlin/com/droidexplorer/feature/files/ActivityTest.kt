package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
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
class ActivityTest {
    @get:Rule val rule = createComposeRule()

    @Test fun logKeepsOrderReadStateAndSurvivesRestart() {
        val s = InMemorySettings(); var t = 100L
        val log = ActivityLog(s, limit = 3) { t++ }
        val a = log.begin("copy", "A → B")
        assertEquals(1, log.running()); assertEquals(0, log.unread())
        log.finish(a, ActivityStatus.DONE, "ok")
        assertEquals(1, log.unread()); assertEquals(0, log.running())
        val b = log.begin("move", "C | D → E\nF")
        log.finish(b, ActivityStatus.FAILED, "boom: a|b\nline2")
        assertEquals("C | D → E\nF", log.entries().first().title); assertEquals("boom: a|b\nline2", log.entries().first().detail)
        assertEquals(2, ActivityLog(s).unread()) // a fresh object over the same settings sees the same
        log.markAllRead(); assertEquals(0, log.unread())
        log.begin("x", "1"); log.begin("y", "2"); log.begin("z", "3")
        assertEquals(3, log.entries().size) // limit
    }

    @Test fun whatWasRunningAtStopIsInterrupted() {
        val s = InMemorySettings(); val log = ActivityLog(s)
        log.begin("compress", "x")
        val next = ActivityLog(s); next.recoverInterrupted()
        assertEquals(ActivityStatus.INTERRUPTED, next.entries().single().status); assertEquals(1, next.unread()); assertEquals(0, next.running())
    }

    @Test fun clearEmpties() {
        val log = ActivityLog(InMemorySettings()); log.note("error", ActivityStatus.FAILED, "t", "d")
        assertEquals(1, log.entries().size); log.clear(); assertTrue(log.entries().isEmpty())
    }

    @Test fun theDialogListsExpandsAndMarksRead() {
        val log = ActivityLog(InMemorySettings())
        log.finish(log.begin("copy", "A → B"), ActivityStatus.PARTIAL, "Created: 1 · Skipped: 0 · Failed: 1")
        var closed = false
        rule.setContent { DroidExplorerTheme { ActivityDialog(log) { closed = true } } }
        rule.onAllNodesWithTag("ac-entry").onFirst().performClick()
        rule.onNodeWithTag("ac-detail", useUnmergedTree = true).assertExists()
        assertEquals(1, log.unread())
        rule.onNodeWithTag("ac-summary").assertExists()
    }

    @Test fun filtersPickProblemsAndUnread() {
        val s = InMemorySettings(); var t = 1L
        val log = ActivityLog(s) { t++ }
        log.finish(log.begin("copy", "ok one"), ActivityStatus.DONE)
        log.markAllRead()
        log.finish(log.begin("copy", "bad one"), ActivityStatus.FAILED)
        log.finish(log.begin("move", "ok two"), ActivityStatus.DONE)
        val all = log.entries()
        assertEquals(3, ActivityFilter.ALL.apply(all).size)
        assertEquals(listOf("bad one"), ActivityFilter.PROBLEMS.apply(all).map { it.title })
        assertEquals(setOf("bad one", "ok two"), ActivityFilter.UNREAD.apply(all).map { it.title }.toSet())
    }

    @Test fun theDialogFiltersAndRemembersTheNotificationChoice() {
        val s = InMemorySettings(); var t = 1L
        val log = ActivityLog(s) { t++ }
        log.finish(log.begin("copy", "bad one"), ActivityStatus.FAILED)
        log.finish(log.begin("move", "ok two"), ActivityStatus.DONE)
        rule.setContent { DroidExplorerTheme { ActivityDialog(log, s) { } } }
        assertEquals(2, rule.onAllNodesWithTag("ac-entry").fetchSemanticsNodes().size)
        rule.onNodeWithTag("ac-filter-problems").performClick()
        assertEquals(1, rule.onAllNodesWithTag("ac-entry").fetchSemanticsNodes().size)
        rule.onNodeWithTag("ac-notify").performClick()
        assertEquals(false, s.bool("notifyDone", true))
    }
}
