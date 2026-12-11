package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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

private class FakeGate(override val available: Boolean, val answer: Boolean) : LockGate {
    var asked = 0
    override fun confirm(title: String, onResult: (Boolean) -> Unit) { asked++; onResult(answer) }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w600dp-h900dp-xhdpi")
class LockTest {
    @get:Rule val rule = createComposeRule()

    @Test fun theAppLocksOnlyWhenTurnedOnAvailableAndNotRecentlyUnlocked() {
        assertFalse(LockPolicy.shouldLock(false, true, false, 0))
        assertFalse(LockPolicy.shouldLock(true, false, false, 0))
        assertTrue(LockPolicy.shouldLock(true, true, false, 0))
        assertFalse(LockPolicy.shouldLock(true, true, true, 30_000))
        assertTrue(LockPolicy.shouldLock(true, true, true, 61_000))
    }

    @Test fun protectedPlacesAskFirstAndStayClosedOnFailure() {
        val s = InMemorySettings(); var opened = 0
        val yes = FakeGate(true, true); val no = FakeGate(true, false)
        LockPolicy.guard(s, yes, "t") { opened++ }
        assertEquals(1, opened); assertEquals(0, yes.asked) // protection is off
        s.putBool(LockPolicy.PROTECTED_KEY, true)
        LockPolicy.guard(s, yes, "t") { opened++ }
        assertEquals(2, opened); assertEquals(1, yes.asked)
        LockPolicy.guard(s, no, "t") { opened++ }
        assertEquals(2, opened)
        LockPolicy.guard(s, FakeGate(false, false), "t") { opened++ } // no screen lock on the phone: nothing to ask
        LockPolicy.guard(s, null, "t") { opened++ }
        assertEquals(4, opened)
    }

    @Test fun theDialogSavesBothChoices() {
        val s = InMemorySettings()
        rule.setContent { DroidExplorerTheme { Column { LockDialog(s, FakeGate(true, true)) {} } } }
        rule.onNodeWithTag("lk-app").performClick()
        rule.onNodeWithTag("lk-protected").performClick()
        assertTrue(s.bool(LockPolicy.APP_KEY, false)); assertTrue(s.bool(LockPolicy.PROTECTED_KEY, false))
        rule.onNodeWithTag("lk-app").performClick()
        assertFalse(s.bool(LockPolicy.APP_KEY, true))
    }

    @Test fun withoutAScreenLockTheChoicesAreOff() {
        val s = InMemorySettings()
        rule.setContent { DroidExplorerTheme { Column { LockDialog(s, FakeGate(false, false)) {} } } }
        rule.onNodeWithTag("lk-app").performClick()
        assertFalse(s.bool(LockPolicy.APP_KEY, false))
    }
}
