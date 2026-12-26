package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class ScheduledDialogTest {
    @get:Rule val rule = createComposeRule()

    private fun store(): ScheduledStore {
        val s = ScheduledStore(InMemorySettings())
        s.put(ScheduledTask("t1", TaskKind.SYNC, "a → b", "/src", "/dst", SyncMode.BACKUP, 24, true, 1000L, lastRun = 5000L, lastOk = true, lastResult = "3 done"))
        return s
    }

    @Test fun aTaskCanBeDuplicatedAndEdited() {
        val s = store()
        rule.setContent { DroidExplorerTheme { ScheduledDialog(s, null, onChanged = { _, _ -> }, onClose = {}) } }
        rule.onNodeWithText("Duplicate").performClick()
        rule.waitForIdle()
        assertEquals(2, s.all().size)
        assertEquals(0L, s.all().first { it.id != "t1" }.lastRun)

        rule.onAllNodesWithText("Edit").onFirst().performClick()
        rule.onNodeWithTag("sch-every").performClick()
        rule.onNodeWithText("Every week").performClick()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        val t = s.all().first { it.id == "t1" }
        assertEquals(24 * 7, t.everyHours)
        assertEquals(5000L, t.lastRun)
        assertEquals(1000L, t.created)
        assertEquals(2, s.all().size)
    }
}
