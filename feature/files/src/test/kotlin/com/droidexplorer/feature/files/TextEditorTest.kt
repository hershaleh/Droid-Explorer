package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class TextEditorTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var file: File
    private var closed = false

    @Before fun setUp() {
        dir = Files.createTempDirectory("de-edit").toFile()
        file = File(dir, "n.txt").apply { writeText("hello") }
        rule.setContent { DroidExplorerTheme { TextEditor(file.path) { closed = true } } }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun typingThenSaveWritesTheFile() {
        rule.onNodeWithTag("editor-text").performTextInput(" world")
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(5000) { file.readText().contains("world") }
        assertTrue(file.readText().contains("hello"))
        assertFalse(closed)
    }

    @Test fun closingWithUnsavedChangesAsksFirst() {
        rule.onNodeWithTag("editor-text").performTextInput("x")
        rule.onNodeWithTag("editor-Close").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Do you want to save", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(closed)
        assertEquals("hello", file.readText())
    }
}
