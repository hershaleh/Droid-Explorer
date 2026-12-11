package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
@Config(sdk = [34], qualifiers = "en-w400dp-h900dp-xhdpi")
class PermissionsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-perm").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }
    private fun perms(f: File) = PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath()))

    @Test fun textFormsAndToggling() {
        assertEquals("rwxr-x---", Permissions.symbolic("750".toInt(8))); assertEquals("644", Permissions.octal("100644".toInt(8)))
        assertEquals("0755".toInt(8), Permissions.parseOctal("0755")); assertEquals("644".toInt(8), Permissions.parseOctal(" 644 "))
        assertNull(Permissions.parseOctal("89")); assertNull(Permissions.parseOctal("12")); assertNull(Permissions.parseOctal("77777")); assertNull(Permissions.parseOctal("rwx"))
        assertEquals("700".toInt(8), Permissions.toggle("600".toInt(8), 6, 1)); assertEquals("600".toInt(8), Permissions.toggle("700".toInt(8), 6, 1))
    }

    @Test fun withoutRootBasicRightsChangeAndOwnerChangeIsRefused() {
        val f = File(dir, "a.txt").also { it.writeText("x") }
        assertTrue(Permissions.apply(f.path, "640".toInt(8), false).ok); assertEquals("rw-r-----", perms(f))
        assertEquals("needs-root", Permissions.apply(f.path, "644".toInt(8), false, owner = "root").message)
        assertEquals("missing", Permissions.apply(File(dir, "no").path, 0, false).message)
    }

    @Test fun recursiveCoversTheTreeButNotLinks() {
        val sub = File(dir, "d/e").also { it.mkdirs() }; val f = File(sub, "f").also { it.writeText("x") }
        val outside = File(dir, "outside").also { it.writeText("o") }; Files.setPosixFilePermissions(outside.toPath(), PosixFilePermissions.fromString("rw-------"))
        Files.createSymbolicLink(File(sub, "link").toPath(), outside.toPath())
        assertTrue(Permissions.apply(File(dir, "d").path, "755".toInt(8), true).ok)
        assertEquals("rwxr-xr-x", perms(f)); assertEquals("rwxr-xr-x", perms(sub)); assertEquals("rw-------", perms(outside))
    }

    @Test fun theSuperuserPathRunsChmodAndRefusesRiskyPlaces() {
        val sh = listOf("sh", "-c")
        val f = File(dir, "s'q.txt").also { it.writeText("x") }
        val r = Permissions.apply(f.path, "600".toInt(8), false, su = sh)
        assertTrue(r.message, r.ok); assertEquals("rw-------", perms(f))
        assertEquals("system", Permissions.apply("/system/bin/sh", "777".toInt(8), false, su = sh).message)
        assertEquals("shallow", Permissions.apply("/data", "777".toInt(8), true, su = sh).message)
        assertEquals("shallow", Permissions.apply("/storage/emulated", "777".toInt(8), true, su = sh).message)
        assertEquals("bad-name", Permissions.apply(f.path, "600".toInt(8), false, owner = "a;rm -rf /", su = sh).message)
        assertFalse(Permissions.apply(f.path, "600".toInt(8), false, su = listOf("/no/such/su", "-c")).ok)
        assertNull(Permissions.refusal("/storage/emulated/0/Download", true))
    }

    private fun message() = rule.onNodeWithTag("pe-message").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }

    @Test fun theEditorTogglesTypesAndAppliesWithoutRoot() {
        val f = File(dir, "e.txt").also { it.writeText("x") }
        Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString("rw-r--r--"))
        // The superuser command is unusable here, so only the plain path can succeed.
        rule.setContent { DroidExplorerTheme { androidx.compose.foundation.layout.Column { PermissionsEditor(f.path, false, "644".toInt(8), 1000, 1000, su = listOf("/no/such/su", "-c")) } } }
        rule.onNodeWithTag("pe-others-r").performClick()
        rule.onNodeWithTag("pe-others-w").performClick()
        rule.onNodeWithTag("pe-group-w").performClick()
        rule.onNodeWithTag("pe-apply").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("pe-message").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Permissions changed.", message())
        assertEquals("rw-rw--w-", perms(f))
    }

    private fun symbolic() = rule.onNodeWithTag("pe-symbolic").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }

    @Test fun clicksChangeTheRights() {
        rule.setContent { DroidExplorerTheme { androidx.compose.foundation.layout.Column { PermissionsEditor("/x/y/z", false, "644".toInt(8), 1000, 1000) } } }
        assertEquals("rw-r--r--", symbolic())
        rule.onNodeWithTag("pe-others-r").performClick(); rule.waitForIdle()
        assertEquals("rw-r-----", symbolic())
        rule.onNodeWithTag("pe-group-w").performClick(); rule.waitForIdle()
        assertEquals("rw-rw----", symbolic())
    }

    @Test fun typingTheOctalNumberUpdatesTheRights() {
        rule.setContent { DroidExplorerTheme { androidx.compose.foundation.layout.Column { PermissionsEditor("/x/y/z", false, "644".toInt(8), 1000, 1000) } } }
        rule.onNodeWithTag("pe-octal").performTextReplacement("755")
        rule.waitForIdle()
        assertEquals("rwxr-xr-x", rule.onNodeWithTag("pe-symbolic").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text })
    }

    @Test fun theRootButtonUsesTheSuperuserCommand() {
        val f = File(dir, "r.txt").also { it.writeText("x") }
        rule.setContent { DroidExplorerTheme { androidx.compose.foundation.layout.Column { PermissionsEditor(f.path, false, "644".toInt(8), 1000, 1000, su = listOf("sh", "-c")) } } }
        rule.onNodeWithTag("pe-octal").performTextReplacement("600")
        rule.onNodeWithTag("pe-apply-root").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("pe-message").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Permissions changed.", message())
        assertEquals("rw-------", perms(f))
    }

    @Test fun aRootChangeCanBeTakenBack() {
        val f = File(dir, "u.txt").also { it.writeText("x"); Files.setPosixFilePermissions(it.toPath(), PosixFilePermissions.fromString("rw-r--r--")) }
        rule.setContent { DroidExplorerTheme { androidx.compose.foundation.layout.Column { PermissionsEditor(f.path, false, "644".toInt(8), 1000, 1000, su = listOf("sh", "-c")) } } }
        assertEquals(0, rule.onAllNodesWithTag("pe-undo").fetchSemanticsNodes().size)
        rule.onNodeWithTag("pe-octal").performTextReplacement("600")
        rule.onNodeWithTag("pe-apply-root").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("pe-undo").fetchSemanticsNodes().isNotEmpty() }
        assertEquals("rw-------", perms(f))
        rule.onNodeWithTag("pe-undo").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("pe-undo").fetchSemanticsNodes().isEmpty() }
        assertEquals("rw-r--r--", perms(f))
        assertEquals("rw-r--r--", rule.onNodeWithTag("pe-symbolic").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text })
    }
}
