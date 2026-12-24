package com.droidexplorer.feature.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.api.TransferProgress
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
class TransferMinimiseTest {
    @get:Rule val rule = createComposeRule()

    @Test fun percentComesFromBytesOrItems() {
        assertEquals(50, transferPercent(TransferProgress("x", 100, 200, 0, 2, 0)))
        assertEquals(25, transferPercent(TransferProgress("x", 0, 0, 1, 4, 0)))
        assertEquals(0, transferPercent(TransferProgress("x", 0, 0, 0, 0, 0)))
    }

    @Test fun minimiseShowsTheChipAndTappingItRestoresTheWindow() {
        val ui = TransferUi(TransferProgress("x", 40, 100, 0, 1, 0), false, "/a", "/b")
        var minimized by mutableStateOf(false)
        rule.setContent {
            DroidExplorerTheme {
                if (minimized) TransferChip(transferPercent(ui.progress), false) { minimized = false }
                else TransferProgressDialog(ui, false, {}, {}, onMinimize = { minimized = true })
            }
        }
        rule.onNodeWithTag("transfer-minimize").performClick()
        rule.onNodeWithTag("transfer-chip").assertExists()
        rule.onNodeWithTag("transfer-chip").performClick()
        rule.onNodeWithTag("transfer-bar").assertExists()
    }
}
