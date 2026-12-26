package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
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
class FolderOptionsNewTest {
    @get:Rule val rule = createComposeRule()

    @Test fun compactSpacingAndTabRestoreAreOffAndCanBeTurnedOn() {
        var applied: FolderOptions? = null
        rule.setContent { DroidExplorerTheme { FolderOptionsDialog(current = FolderOptions(), onApply = { applied = it }, onClose = {}) } }
        rule.onNodeWithTag("options-restore-tabs").performClick()
        rule.onNodeWithText("View").performClick()
        rule.onNodeWithTag("options-compact").performClick()
        rule.onNodeWithText("Apply").performClick()
        val o = applied!!
        assertTrue(o.restoreTabs)
        assertTrue(o.compactRows)
        assertEquals(false, FolderOptions().compactRows || FolderOptions().restoreTabs)
    }
}
