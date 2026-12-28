package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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
class FileCryptoDialogTest {
    @get:Rule val rule = createComposeRule()

    @Test fun encryptingNeedsTheSamePasswordTwice() {
        var got: String? = null
        rule.setContent { DroidExplorerTheme { FileCryptoDialog("a.txt", true, { got = it }, {}) } }
        rule.onNodeWithTag("fc-password").performTextInput("abc")
        rule.onNodeWithTag("fc-password2").performTextInput("abd")
        rule.onNodeWithTag("fc-mismatch").assertExists()
        rule.onNodeWithTag("fc-ok").performClick()
        assertEquals(null, got)
        rule.onNodeWithTag("fc-password2").performTextInput("")
    }

    @Test fun decryptingAsksOnlyOnce() {
        var got: String? = null
        rule.setContent { DroidExplorerTheme { FileCryptoDialog("a.txt.dxenc", false, { got = it }, {}) } }
        rule.onNodeWithTag("fc-password").performTextInput("abc")
        rule.onNodeWithTag("fc-ok").performClick()
        rule.waitForIdle()
        assertEquals("abc", got)
    }
}
