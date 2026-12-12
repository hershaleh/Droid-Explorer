package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
class AutomationsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File
    private lateinit var src: File
    @Before fun setUp() {
        root = Files.createTempDirectory("de-auto").toFile(); src = File(root, "in").also { it.mkdirs() }
        File(src, "a.jpg").writeText("aaaa"); File(src, "b.PNG").writeText("bb"); File(src, "c.txt").writeText("c"); File(src, "sub").mkdirs(); File(src, "sub/d.jpg").writeText("d")
    }
    @After fun tearDown() { root.deleteRecursively() }

    private fun rule(vararg mods: (AutoRule) -> AutoRule) = mods.fold(AutoRule("r1", "t", true, src.path, "jpg, png", target = File(root, "out").path)) { r, m -> m(r) }

    @Test fun planShowsMatchesWithoutTouchingAnything() {
        val p = AutomationStore.plan(rule())
        assertEquals(listOf("a.jpg", "b.PNG"), p.map { File(it.from).name })
        assertTrue(File(src, "a.jpg").exists()); assertFalse(File(root, "out").exists()) // preview creates nothing
    }

    @Test fun moveCopyAndTagWorkAndNeverOverwrite() {
        val out = File(root, "out").also { it.mkdirs() }; File(out, "a.jpg").writeText("old")
        val tags = TagStore(InMemorySettings())
        val r = AutomationStore.run(rule(), tags)
        assertEquals(2, r.done); assertEquals(0, r.failed)
        assertEquals("old", File(out, "a.jpg").readText()); assertEquals("aaaa", File(out, "a (2).jpg").readText()); assertTrue(File(out, "b.PNG").exists())
        assertFalse(File(src, "a.jpg").exists()); assertTrue(File(src, "sub/d.jpg").exists()) // sub-folders are left alone
        File(src, "e.jpg").writeText("e")
        assertEquals(1, AutomationStore.run(rule({ it.copy(action = AutoAction.COPY) }), tags).done)
        assertTrue(File(src, "e.jpg").exists()); assertTrue(File(out, "e.jpg").exists())
        assertEquals(1, AutomationStore.run(rule({ it.copy(action = AutoAction.TAG, tag = "Pics") }), tags).done)
        assertEquals(listOf("Pics"), tags.tagsOf(File(src, "e.jpg").path))
    }

    @Test fun movedItemsKeepTheirLabelsAndDangerousRulesAreRefused() {
        val tags = TagStore(InMemorySettings()); tags.add(listOf(File(src, "a.jpg").path), "keep")
        AutomationStore.run(rule(), tags)
        assertEquals(listOf("keep"), tags.tagsOf(File(root, "out/a.jpg").path))
        assertEquals("no-condition", AutomationStore.refusal(rule({ it.copy(extensions = "") })))
        assertEquals("same-folder", AutomationStore.refusal(rule({ it.copy(target = src.path) })))
        assertEquals("no-source", AutomationStore.refusal(rule({ it.copy(source = File(root, "nope").path) })))
        assertEquals("no-target", AutomationStore.refusal(rule({ it.copy(target = " ") })))
        assertEquals("no-tag", AutomationStore.refusal(rule({ it.copy(action = AutoAction.TAG, tag = " , ") })))
        assertEquals("system", AutomationStore.refusal(rule({ it.copy(target = "/system/x") })))
        assertEquals(AutoResult(0, 0, "no-condition"), AutomationStore.run(rule({ it.copy(extensions = "") }), null))
        assertTrue(src.listFiles()!!.any { it.name == "c.txt" })
    }

    @Test fun conditionsAreCombined() {
        val old = File(src, "old.log").also { it.writeText("x".repeat(3000)); it.setLastModified(System.currentTimeMillis() - 100 * 86_400_000L) }
        File(src, "new.log").writeText("x".repeat(3000))
        val r = AutoRule("r", "n", true, src.path, extensions = "log", minKb = 2, olderDays = 30, target = File(root, "o").path)
        assertEquals(listOf(old.path), AutomationStore.plan(r).map { it.from })
        assertEquals(listOf("a.jpg"), AutomationStore.plan(AutoRule("r", "n", true, src.path, nameContains = "A.J", target = "/x/y")).map { File(it.from).name })
    }

    @Test fun rulesAreSavedAndTemplatesExist() {
        val s = InMemorySettings(); val st = AutomationStore(s)
        val r = rule({ it.copy(name = "a b|c", nameContains = "x y") }); st.put(r)
        assertEquals(listOf(r), AutomationStore(s).all())
        st.put(r.copy(enabled = false)); assertFalse(st.all().single().enabled)
        st.remove("r1"); assertTrue(st.all().isEmpty())
        assertEquals(3, AutomationStore.templates("/d", "/p").size)
        assertTrue(AutomationStore.templates("/d", "/p").all { it.hasCondition })
    }

    @Test fun theDialogPreviewsAndRuns() {
        val s = InMemorySettings(); val st = AutomationStore(s); st.put(rule())
        var ran = ""
        rule.setContent { DroidExplorerTheme { Column { AutomationsDialog(st, TagStore(s), src.path, "/d", "/p", { t, ok, _ -> ran = "$t$ok" }, {}) } } }
        rule.onNodeWithTag("au-preview").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("au-step").fetchSemanticsNodes().size == 2 }
        rule.onNodeWithTag("au-run").performClick()
        rule.waitUntil(5000) { ran.isNotEmpty() }
        assertEquals("ttrue", ran); assertTrue(File(root, "out/a.jpg").exists())
        rule.onNodeWithTag("au-delete").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("au-none").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun aScheduledTaskCanRunARule() {
        val s = InMemorySettings(); val rules = AutomationStore(s); rules.put(rule())
        val task = ScheduledTask("t1", TaskKind.RULE, "x", "r1", "", SyncMode.BACKUP, 24, true, 0)
        val out = TaskRunner.run(task, rules = rules, tags = TagStore(s))
        assertTrue(out.text, out.ok); assertEquals("2 done", out.text)
        assertEquals("Nothing to do", TaskRunner.run(task, rules = rules, tags = TagStore(s)).text)
        assertFalse(TaskRunner.run(task.copy(left = "gone"), rules = rules).ok)
        rules.put(rule({ it.copy(enabled = false) })); assertEquals("The rule is turned off", TaskRunner.run(task, rules = rules).text)
        rules.put(rule({ it.copy(extensions = "") })); assertFalse(TaskRunner.run(task, rules = rules).ok)
        assertFalse(TaskRunner.run(task).ok) // no rule store: cannot run
    }
}
