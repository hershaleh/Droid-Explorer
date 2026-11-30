package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class PdfViewerTest {
    @get:Rule val rule = createComposeRule()
    private var closed = false

    @Test fun anUnreadablePdfShowsAMessageAndCloses() {
        rule.setContent { DroidExplorerTheme { PdfViewer("/nonexistent/x.pdf") { closed = true } } }
        rule.waitUntil(5000) { rule.onAllNodes(hasText("cannot be opened", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("pdf-Close").performClick()
        rule.waitUntil(5000) { closed }
        assertTrue(closed)
    }
}
