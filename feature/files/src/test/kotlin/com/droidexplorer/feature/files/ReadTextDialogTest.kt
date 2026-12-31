package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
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
class ReadTextDialogTest {
    @get:Rule val rule = createComposeRule()

    private fun show(reader: TextReader, copied: (String) -> Unit = {}, alternate: TextReader? = null) =
        rule.setContent { DroidExplorerTheme { ReadTextDialog("/x.png", reader, copied, {}, alternate) } }

    @Test fun foundTextIsShownAndCanBeCopied() {
        var got = ""
        show(TextReader { "  Hello world \n" }, copied = { got = it })
        rule.waitUntil(5000) { rule.onAllNodesWithTag("ocr-text").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("ocr-copy").performClick()
        assertEquals("Hello world", got)
    }

    @Test fun aPictureWithoutTextSaysSo() {
        show(TextReader { "" })
        rule.waitUntil(5000) { rule.onAllNodesWithTag("ocr-none").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aFailureIsShown() {
        show(TextReader { throw java.io.IOException("boom") })
        rule.waitUntil(5000) { rule.onAllNodesWithTag("ocr-error").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun theHebrewReaderIsUsedWhenSwitched() {
        show(TextReader { "latin" }, alternate = TextReader { "\u05e9\u05dc\u05d5\u05dd" })
        rule.waitUntil(5000) { rule.onAllNodesWithTag("ocr-text").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("ocr-switch").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithText("\u05e9\u05dc\u05d5\u05dd").fetchSemanticsNodes().isNotEmpty() }
    }
}
