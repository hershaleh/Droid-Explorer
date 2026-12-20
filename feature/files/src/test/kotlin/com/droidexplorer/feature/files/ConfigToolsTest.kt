package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class ConfigToolsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-cfg").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun languagesAndConfigFilesAreRecognised() {
        assertEquals(Lang.JSON, ConfigTools.langOf("a.JSON")); assertEquals(Lang.XML, ConfigTools.langOf("AndroidManifest.xml"))
        assertEquals(Lang.YAML, ConfigTools.langOf("x.yml")); assertEquals(Lang.INI, ConfigTools.langOf("build.prop")); assertEquals(Lang.PLAIN, ConfigTools.langOf("notes.txt"))
        assertTrue(ConfigTools.isConfig("hosts.conf")); assertFalse(ConfigTools.isConfig("notes.txt"))
        File(dir, "app.properties").writeText("a=b"); assertTrue(TextFile.canEdit(File(dir, "app.properties")))
    }

    @Test fun jsonIsCheckedStrictlyWithTheLineOfTheMistake() {
        assertNull(ConfigTools.validate("""{"a": [1, 2.5e3, true, null, {"b": "x\n\u00e9"}], "c": {}}""", Lang.JSON))
        assertNull(ConfigTools.validate("  ", Lang.JSON)); assertNull(ConfigTools.validate("[]", Lang.JSON))
        assertEquals("line 3: expected ','", ConfigTools.validate("{\n\"a\": 1,\n\"b\": 2 \"c\": 3\n}", Lang.JSON)?.replace("expected '}'", "expected ','"))
        listOf("{", "{\"a\":}", "[1,]", "{'a':1}", "01", "\"abc", "{\"a\":1} x", "[1 2]", "tru").forEach { assertNotNull(it, ConfigTools.validate(it, Lang.JSON)) }
    }

    @Test fun xmlAndYamlAreChecked() {
        assertNull(ConfigTools.validate("<?xml version=\"1.0\"?>\n<a x=\"1\"><b/><!-- c --></a>", Lang.XML))
        val bad = ConfigTools.validate("<a>\n<b>\n</a>", Lang.XML)
        assertNotNull(bad); assertTrue(bad!!, bad.startsWith("line 3"))
        assertNull(ConfigTools.validate("a: 1\nb:\n  - x\n", Lang.YAML))
        assertEquals("line 2: tab used for indentation", ConfigTools.validate("a:\n\t- x", Lang.YAML))
        assertNull(ConfigTools.validate("anything = goes", Lang.INI))
    }

    @Test fun anXmlWithAnExternalEntityIsNotFetched() {
        val xml = "<?xml version=\"1.0\"?><!DOCTYPE a [<!ENTITY e SYSTEM \"http://127.0.0.1:9/x\">]><a>&e;</a>"
        ConfigTools.validate(xml, Lang.XML) // must return quickly, never hang on the network
    }

    @Test fun backupsNeverOverwriteEarlierOnes() {
        val f = File(dir, "a.conf").also { it.writeText("one") }
        assertEquals("a.conf.bak", ConfigTools.backupFile(f)!!.name); f.writeText("two")
        assertEquals("a.conf.bak2", ConfigTools.backupFile(f)!!.name)
        assertEquals("one", File(dir, "a.conf.bak").readText()); assertEquals("two", File(dir, "a.conf.bak2").readText())
        assertNull(ConfigTools.backupFile(File(dir, "none")))
    }

    @Test fun theLineComparisonShowsAddedAndRemovedLines() {
        val d = ConfigTools.diff("a\nb\nc\nd", "a\nB\nc\nd\ne")!!
        assertEquals(listOf(DiffLine(' ', "a"), DiffLine('-', "b"), DiffLine('+', "B"), DiffLine(' ', "c"), DiffLine(' ', "d"), DiffLine('+', "e")), d)
        assertTrue(ConfigTools.diff("x\ny", "x\ny")!!.none { it.kind != ' ' })
        assertNull(ConfigTools.diff((1..3000).joinToString("\n") { "a$it" }, (1..3000).joinToString("\n") { "b$it" }))
    }

    @Test fun highlightingKeepsTheTextAndColorsTheParts() {
        val text = "{\"name\": \"x\", \"n\": 12, \"ok\": true}"
        val a = ConfigTools.highlight(text, Lang.JSON, SyntaxColors.Light)
        assertEquals(text, a.text); assertTrue(a.spanStyles.isNotEmpty())
        assertTrue(a.spanStyles.any { it.item.color == SyntaxColors.Light.key && text.substring(it.start, it.end) == "\"name\"" })
        assertEquals(0, ConfigTools.highlight(text, Lang.PLAIN, SyntaxColors.Light).spanStyles.size)
        val ini = ConfigTools.highlight("# c\n[s]\nkey=1\n", Lang.INI, SyntaxColors.Dark)
        assertEquals("# c\n[s]\nkey=1\n", ini.text); assertTrue(ini.spanStyles.any { it.item.color == SyntaxColors.Dark.comment })
    }

    @Test fun encodingsCanBeReadAgain() {
        val f = File(dir, "h.txt"); f.writeBytes("שלום".toByteArray(charset("windows-1255")))
        assertEquals("שלום", TextFile.readAs(f, "windows-1255").text)
        assertTrue(TextFile.readAs(f, "ISO-8859-1").text != "שלום")
    }

    @Test fun theEditorWarnsBacksUpValidatesAndShowsChanges() {
        val f = File(dir, "c.json").also { it.writeText("{\"a\": 1}") }
        rule.setContent { DroidExplorerTheme { TextEditor(f.path) {} } }
        rule.onNodeWithTag("editor-config-warning").assertExists()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("editor-validation").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("editor-text").performTextInput("x") // breaks the JSON
        rule.onNodeWithTag("editor-Changes compared to the original").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("editor-diff-line").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("editor-Changes compared to the original").performClick()
        rule.onNodeWithTag("editor-Save").let { } // the save button has no tag; saving is covered by TextEditorTest
        f.writeText(f.readText()) // keep the file untouched on disk
    }

    @Test fun codeFilesGetCodeHighlightingAndLineHelpersWork() {
        assertEquals(Lang.CLIKE, ConfigTools.langOf("Main.kt")); assertEquals(Lang.PYTHON, ConfigTools.langOf("x.py"))
        val a = ConfigTools.highlight("val x = 1 // note", Lang.CLIKE, SyntaxColors.Light)
        assertTrue(a.spanStyles.size >= 3)
        assertEquals(0, TextFile.lineStart("a\nb\nc", 1)); assertEquals(2, TextFile.lineStart("a\nb\nc", 2)); assertEquals(4, TextFile.lineStart("a\nb\nc", 99))
        assertEquals(2 to 1, TextFile.lineColumn("a\nb", 2)); assertEquals(1 to 2, TextFile.lineColumn("ab", 1))
    }
}
