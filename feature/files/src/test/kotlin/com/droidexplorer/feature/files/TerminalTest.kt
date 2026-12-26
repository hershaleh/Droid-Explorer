package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Column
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w600dp-h900dp-xhdpi")
class TerminalTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File
    @Before fun setUp() { root = Files.createTempDirectory("de-term").toFile(); File(root, "docs").mkdirs(); File(root, "docs/a.txt").writeText("hello"); File(root, "My Files").mkdirs(); File(root, "b.log").writeText("x") }
    @After fun tearDown() { root.deleteRecursively() }

    private fun session(settings: ExplorerSettings = InMemorySettings()) = TerminalSession(root.path, TagStore(settings), AutomationStore(settings))

    @Test fun wordsAndQuotes() {
        val t = session()
        assertEquals(listOf("cp", "my file.txt", "x"), t.split("cp \"my file.txt\"   x"))
        assertEquals(listOf("a", ""), t.split("a \"\""))
        assertTrue(t.split("   ").isEmpty())
    }

    @Test fun navigationListingAndFind() {
        val t = session()
        assertEquals(listOf("docs/", "My Files/", "b.log").map { it.lowercase() }, t.exec("ls").map { it.lowercase() })
        assertEquals(listOf(File(root, "docs").path), t.exec("cd docs")); assertEquals(listOf("a.txt"), t.exec("ls"))
        assertEquals(listOf(root.path), t.exec("cd .."))
        assertTrue(t.exec("cd nowhere").single().startsWith("error"))
        assertEquals(listOf(File(root, "docs/a.txt").path), t.exec("find a.TXT"))
        assertEquals("(nothing found)", t.exec("find zzz").single())
        assertTrue(t.exec("ls -l docs").single().contains("a.txt"))
        assertEquals(listOf("hi there"), t.exec("echo hi there"))
        assertEquals(listOf(root.path), t.exec("pwd"))
    }

    @Test fun copyMoveNeverOverwriteAndKeepLabels() {
        val s = InMemorySettings(); val t = session(s)
        assertTrue(t.exec("cp docs/a.txt c.txt").single().startsWith("copied")); assertEquals("hello", File(root, "c.txt").readText())
        assertTrue(t.exec("cp docs/a.txt c.txt").single().contains("already exists"))
        t.exec("tag b.log keep")
        assertTrue(t.exec("mv b.log \"My Files\"").single().startsWith("moved"))
        assertFalse(File(root, "b.log").exists()); assertTrue(File(root, "My Files/b.log").exists())
        assertEquals(listOf("keep"), TagStore(s).tagsOf(File(root, "My Files/b.log").path))
        assertTrue(t.exec("cp docs docs/inner").single().contains("inside itself"))
        assertTrue(t.exec("cp docs copy").single().startsWith("copied")); assertTrue(File(root, "copy/a.txt").exists())
        assertTrue(t.exec("mv missing x").single().startsWith("error"))
        assertTrue(t.exec("mkdir new").single().startsWith("created")); assertTrue(t.exec("mkdir new").single().contains("exists"))
    }

    @Test fun protectedFoldersAndUnknownCommandsAreRefused() {
        val t = session()
        assertEquals("error: protected folder", t.exec("mkdir /system/x").single())
        assertEquals("error: protected folder", t.exec("cp b.log /system/b.log").single())
        assertTrue(t.exec("dd if=b.log").single().contains("unknown command")); assertTrue(File(root, "b.log").exists())
        assertTrue(t.exec("sh -c ls").single().contains("unknown command"))
    }

    @Test fun hashSizeTagsAndRules() {
        val s = InMemorySettings(); val t = session(s)
        assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824  a.txt", t.exec("hash docs/a.txt").single())
        assertEquals("5d41402abc4b2a76b9719d911017c592  a.txt", t.exec("hash md5 docs/a.txt").single())
        assertTrue(t.exec("size docs").single().contains("(1 files)"))
        assertEquals("(no labels yet)", t.exec("tags").single())
        t.exec("tag docs/a.txt Work"); assertEquals(listOf("Work  (1)"), t.exec("tags")); assertEquals(listOf(File(root, "docs/a.txt").path), t.exec("tags work"))
        t.exec("untag docs/a.txt work"); assertEquals("(no labels yet)", t.exec("tags").single())
        assertEquals("(no rules yet)", t.exec("rule list").single())
        AutomationStore(s).put(AutoRule("r1", "logs", true, root.path, "log", target = File(root, "L").path))
        assertEquals(listOf("  logs"), t.exec("rule list")); assertEquals(listOf("1 done"), t.exec("rule run logs")); assertTrue(File(root, "L/b.log").exists())
        assertTrue(t.exec("rule run nothing").single().startsWith("error"))
    }

    @Test fun historyAndCompletion() {
        val t = session()
        t.exec("pwd"); t.exec("pwd"); t.exec("echo a")
        assertEquals(listOf("pwd", "echo a"), t.history)
        assertEquals(listOf("cat", "cp", "cd", "clear", "cut", "cmp", "calc", "comm", "cal").sorted(), t.complete("c").sorted())
        assertEquals(listOf("docs/"), t.complete("cd d"))
        assertEquals(listOf("docs/a.txt"), t.complete("cat docs/a"))
        assertEquals(listOf("docs/", "My Files/", "b.log").sortedBy { it.lowercase() }, t.complete("ls ").sortedBy { it.lowercase() })
        assertEquals("cd docs/", t.applyCompletion("cd d", "docs/"))
        assertEquals("cd \"My Files/\"", t.applyCompletion("cd M", "My Files/"))
        assertEquals("help", t.applyCompletion("he", "help"))
    }

    @Test fun theDialogRunsCommands() {
        val t = session()
        rule.setContent { DroidExplorerTheme { Column { TerminalDialog(t) {} } } }
        rule.onNodeWithTag("term-input").performTextInput("echo hello")
        rule.onNodeWithTag("term-run").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("term-line").fetchSemanticsNodes().size >= 3 }
        rule.onNodeWithTag("term-up").performClick()
        rule.onNodeWithTag("term-input").performTextInput("")
    }
}
