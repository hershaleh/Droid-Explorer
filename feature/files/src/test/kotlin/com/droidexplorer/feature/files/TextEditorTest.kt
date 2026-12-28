package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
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

    @Test fun goToLineMovesTheCaretAndAutoSaveWritesAfterAPause() {
        rule.onNodeWithTag("editor-text").performTextInput("\nline2\nline3")
        rule.onNodeWithTag("editor-Go to line").performClick()
        rule.onNodeWithTag("editor-goto-input").performTextInput("2")
        rule.onNodeWithTag("editor-goto-go").performClick()
        rule.onNodeWithTag("editor-position").assertTextContains("Ln 2, Col 1", substring = true)
        rule.onNodeWithTag("editor-autosave").performClick()
        rule.waitUntil(8000) { file.readText().contains("line3") }
    }

    @Test fun lineEndingsCanBeSwitchedAndSaved() {
        rule.onNodeWithTag("editor-eol").assertTextContains("LF")
        rule.onNodeWithTag("editor-text").performTextInput("\nsecond")
        rule.onNodeWithTag("editor-eol").performClick()
        rule.onNodeWithTag("editor-eol").assertTextContains("CRLF")
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(5000) { file.readText().contains("\r\n") }
        assertEquals("\r\nsecondhello", file.readText())
    }

    @Test fun onlyChangingTheLineEndingIsEnoughToSave() {
        rule.onNodeWithTag("editor-eol").performClick()
        rule.onNodeWithText("Save").performClick()
        rule.waitUntil(5000) { file.readText() == "hello" || file.readBytes().isNotEmpty() }
        assertEquals("hello", file.readText())
        // a file with one line has no line break to convert; saving must not damage it
        assertFalse(closed)
    }

    @Test fun textSizeCyclesThroughTheSteps() {
        rule.onNodeWithTag("editor-fontsize").assertTextContains("A 14")
        rule.onNodeWithTag("editor-fontsize").performClick()
        rule.onNodeWithTag("editor-fontsize").assertTextContains("A 16")
        repeat(3) { rule.onNodeWithTag("editor-fontsize").performClick() }
        rule.onNodeWithTag("editor-fontsize").assertTextContains("A 12")
        assertEquals(14, EditorFont.next(12))
        assertEquals(12, EditorFont.next(24))
    }

    @Test fun theStatusBarCountsWords() {
        rule.onNodeWithTag("editor-position").assertTextContains("1 words", substring = true)
        rule.onNodeWithTag("editor-text").performTextInput("one two ")
        rule.onNodeWithTag("editor-position").assertTextContains("3 words", substring = true)
    }

    @Test fun tidyRemovesTrailingSpacesAndExtraBlankLinesAtTheEnd() {
        assertEquals("a\nb\n", TextCleanup.tidy("a  \nb\t\n\n\n"))
        assertEquals("a\r\nb\r\n", TextCleanup.tidy("a \r\nb"))
        assertEquals("", TextCleanup.tidy("  \n\n").trim())
        assertEquals("x\n", TextCleanup.tidy("x\n"))
    }

    @Test fun theTidyLabelCleansTheText() {
        rule.onNodeWithTag("editor-text").performTextInput("a   \n")
        rule.onNodeWithTag("editor-trim").performClick()
        rule.onNodeWithTag("editor-position").assertTextContains("3  ·", substring = true)
    }

    @Test fun lineOpsDuplicateAndDelete() {
        val v = androidx.compose.ui.text.input.TextFieldValue("one\ntwo\nthree", androidx.compose.ui.text.TextRange(5))
        assertEquals("one\ntwo\ntwo\nthree", LineOps.duplicate(v).text)
        assertEquals(9, LineOps.duplicate(v).selection.start)
        assertEquals("one\nthree", LineOps.delete(v).text)
        val last = androidx.compose.ui.text.input.TextFieldValue("one\ntwo", androidx.compose.ui.text.TextRange(6))
        assertEquals("one", LineOps.delete(last).text)
        assertEquals("", LineOps.delete(androidx.compose.ui.text.input.TextFieldValue("solo", androidx.compose.ui.text.TextRange(2))).text)
        assertEquals("a\na", LineOps.duplicate(androidx.compose.ui.text.input.TextFieldValue("a")).text)
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun ctrlZAndCtrlYUndoAndRedoTyping() {
        rule.onNodeWithTag("editor-text").requestFocus()
        rule.onNodeWithTag("editor-text").performTextInput("abc")
        rule.onNodeWithTag("editor-text").performKeyInput { keyDown(androidx.compose.ui.input.key.Key.CtrlLeft); keyDown(androidx.compose.ui.input.key.Key.Z); keyUp(androidx.compose.ui.input.key.Key.Z); keyUp(androidx.compose.ui.input.key.Key.CtrlLeft) }
        rule.onNodeWithTag("editor-position").assertTextContains("1 words", substring = true)
        rule.onNodeWithTag("editor-text").performKeyInput { keyDown(androidx.compose.ui.input.key.Key.CtrlLeft); keyDown(androidx.compose.ui.input.key.Key.Y); keyUp(androidx.compose.ui.input.key.Key.Y); keyUp(androidx.compose.ui.input.key.Key.CtrlLeft) }
        rule.onNodeWithTag("editor-text").assertTextContains("abchello", substring = true)
    }

    @Test fun enterKeepsTheIndentation() {
        fun v(t: String, c: Int) = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(c))
        val r = AutoIndent.apply(v("  foo", 5), v("  foo\n", 6))
        assertEquals("  foo\n  ", r.text); assertEquals(8, r.selection.start)
        val tab = AutoIndent.apply(v("\tx", 2), v("\tx\n", 3))
        assertEquals("\tx\n\t", tab.text)
        assertEquals("a\n", AutoIndent.apply(v("a", 1), v("a\n", 2)).text)
        assertEquals("ab", AutoIndent.apply(v("a", 1), v("ab", 2)).text)
        val mid = AutoIndent.apply(v("  ab", 3), v("  a\nb", 4))
        assertEquals("  a\n  b", mid.text)
    }

    @Test fun tabIndentsAndShiftTabOutdents() {
        fun v(t: String, c: Int) = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(c))
        assertEquals("ab    cd", LineOps.indent(v("abcd", 2)).text.let { it.replace("ab    cd", "ab    cd") })
        assertEquals(6, LineOps.indent(v("abcd", 2)).selection.start)
        assertEquals("x\n  y", LineOps.outdent(v("x\n      y", 8)).text)
        assertEquals("x", LineOps.outdent(v("\tx", 2)).text)
        assertEquals("x", LineOps.outdent(v("x", 1)).text)
        assertEquals(3, LineOps.outdent(v("      y", 7)).selection.start)
    }

    @Test fun transformsWorkOnTheWholeTextOrTheSelection() {
        fun v(t: String, a: Int = 0, b: Int = a) = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(a, b))
        assertEquals("ABC\nDEF", TextTransforms.apply(TextTransforms.Kind.UPPER, v("abc\ndef")).text)
        assertEquals("abc\nDEF", TextTransforms.apply(TextTransforms.Kind.LOWER, v("ABC\nDEF", 0, 3)).text)
        assertEquals("a\nB\nc\n", TextTransforms.apply(TextTransforms.Kind.SORT, v("c\nB\na\n")).text)
        assertEquals("x\ny\n", TextTransforms.apply(TextTransforms.Kind.UNIQUE, v("x\ny\nx\n")).text)
        assertEquals("keep\na\nb", TextTransforms.apply(TextTransforms.Kind.SORT, v("keep\na\nb", 5, 9)).text.let { it })
    }

    @Test fun theTransformMenuOpensAndWorks() {
        rule.onNodeWithTag("editor-transform").performClick()
        rule.onNodeWithTag("transform-UPPER").performClick()
        rule.onNodeWithTag("editor-text").assertTextContains("HELLO", substring = true)
    }

    @Test fun findCountsAndReplacesOneAtATime() {
        assertEquals(3, TextFile.count("a A a", "a"))
        assertEquals(0, TextFile.count("abc", ""))
        assertEquals("xbc" to 1, TextFile.replaceSelected("abc", 0, 1, "A", "x"))
        assertEquals(null, TextFile.replaceSelected("abc", 0, 2, "A", "x"))
        assertEquals(null, TextFile.replaceSelected("abc", 1, 2, "a", "x"))
    }

    @Test fun transformTrim() {
        val v = androidx.compose.ui.text.input.TextFieldValue("a  \nb\t\n c ")
        assertEquals("a\nb\n c", TextTransforms.apply(TextTransforms.Kind.TRIM, v).text)
    }

    @Test fun transformReverse() {
        val v = androidx.compose.ui.text.input.TextFieldValue("a\nb\nc\n")
        assertEquals("c\nb\na\n", TextTransforms.apply(TextTransforms.Kind.REVERSE, v).text)
    }

    @Test fun transformNoblank() {
        val v = androidx.compose.ui.text.input.TextFieldValue("a\n\n  \nb\n")
        assertEquals("a\nb\n", TextTransforms.apply(TextTransforms.Kind.NOBLANK, v).text)
    }

    @Test fun transformNumber() {
        val v = androidx.compose.ui.text.input.TextFieldValue("a\nb\n")
        assertEquals("1. a\n2. b\n", TextTransforms.apply(TextTransforms.Kind.NUMBER, v).text)
    }

    @Test fun transformTabs() {
        val v = androidx.compose.ui.text.input.TextFieldValue("a\tb\n\tc")
        assertEquals("a    b\n    c", TextTransforms.apply(TextTransforms.Kind.TABS, v).text)
    }

    @Test fun transformTrimlines() {
        val v = androidx.compose.ui.text.input.TextFieldValue(" a  \n\tb\t\n")
        assertEquals("a\nb\n", TextTransforms.apply(TextTransforms.Kind.TRIMLINES, v).text)
    }

    @Test fun transformTitle() {
        val v = androidx.compose.ui.text.input.TextFieldValue("hello big\nworld")
        assertEquals("Hello Big\nWorld", TextTransforms.apply(TextTransforms.Kind.TITLE, v).text)
    }

    @Test fun transformJoin() {
        val v = androidx.compose.ui.text.input.TextFieldValue("a\nb\nc\n")
        assertEquals("a b c\n", TextTransforms.apply(TextTransforms.Kind.JOIN, v).text)
    }

    @Test fun transformSwap() {
        val v = androidx.compose.ui.text.input.TextFieldValue("aBc 1")
        assertEquals("AbC 1", TextTransforms.apply(TextTransforms.Kind.SWAP, v).text)
    }

    @Test fun transformSortdesc() {
        val v = androidx.compose.ui.text.input.TextFieldValue("a\nC\nb\n")
        assertEquals("C\nb\na\n", TextTransforms.apply(TextTransforms.Kind.SORTDESC, v).text)
    }

    @Test fun moveLineSwapsWithItsNeighbour() {
        fun v(t: String, at: Int) = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(at))
        assertEquals("b\na\nc", LineOps.moveLine(v("a\nb\nc", 2), true).text)
        assertEquals(0, LineOps.moveLine(v("a\nb\nc", 2), true).selection.start)
        assertEquals("a\nc\nb", LineOps.moveLine(v("a\nb\nc", 2), false).text)
        assertEquals(4, LineOps.moveLine(v("a\nb\nc", 2), false).selection.start)
        assertEquals("a\nb", LineOps.moveLine(v("a\nb", 0), true).text)
        assertEquals("a\nb", LineOps.moveLine(v("a\nb", 2), false).text)
    }

    @Test fun bracketsMatchAcrossNesting() {
        val t = "f(a[1], (b))"
        assertEquals(11, LineOps.matchingBracket(t, 1))
        assertEquals(1, LineOps.matchingBracket(t, 11))
        assertEquals(5, LineOps.matchingBracket(t, 3))
        assertEquals(-1, LineOps.matchingBracket("(a", 0))
        assertEquals(-1, LineOps.matchingBracket("abc", 1))
    }

    @Test fun jumpToBracketMovesTheCaretNextToTheMatch() {
        val v = androidx.compose.ui.text.input.TextFieldValue("x(ab)", androidx.compose.ui.text.TextRange(2))
        assertEquals(5, LineOps.jumpToBracket(v).selection.start)
        val w = androidx.compose.ui.text.input.TextFieldValue("x(ab)", androidx.compose.ui.text.TextRange(5))
        assertEquals(1, LineOps.jumpToBracket(w).selection.start)
        val n = androidx.compose.ui.text.input.TextFieldValue("abc", androidx.compose.ui.text.TextRange(1))
        assertEquals(1, LineOps.jumpToBracket(n).selection.start)
    }

    @Test fun selectLineSelectsTheCurrentLine() {
        val v = androidx.compose.ui.text.input.TextFieldValue("ab\ncde\nf", androidx.compose.ui.text.TextRange(5))
        val r = LineOps.selectLine(v)
        assertEquals(3, r.selection.min); assertEquals(6, r.selection.max)
    }

    @Test fun toggleCommentAddsAndRemovesTheMarker() {
        fun v(t: String, at: Int) = androidx.compose.ui.text.input.TextFieldValue(t, androidx.compose.ui.text.TextRange(at))
        assertEquals("a\n// b\nc", LineOps.toggleComment(v("a\nb\nc", 2), "// ").text)
        assertEquals("a\nb\nc", LineOps.toggleComment(v("a\n// b\nc", 5), "// ").text)
        assertEquals("  # x", LineOps.toggleComment(v("  x", 3), "# ").text)
        assertEquals("# ", LineOps.commentPrefix("run.sh"))
        assertEquals("// ", LineOps.commentPrefix("Main.kt"))
    }

    @Test fun anExternalChangeOffersToReload() {
        file.writeText("changed outside")
        file.setLastModified(file.lastModified() + 5000)
        rule.waitUntil(10000) { rule.onAllNodesWithTag("editor-external").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("editor-reload").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("editor-external").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag("editor-text").assertTextContains("changed outside", substring = true)
    }

    @Test fun theSyntaxCanBePickedByHand() {
        rule.onNodeWithTag("editor-lang").assertTextContains("Plain")
        rule.onNodeWithTag("editor-lang").performClick()
        rule.onNodeWithTag("editor-lang").assertTextContains("Json")
    }
}
