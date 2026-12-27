package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile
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
class DiagnosticsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-diag").toFile(); AppLog.file = File(dir, "logs/errors.log") }
    @After fun tearDown() { AppLog.file = null; dir.deleteRecursively() }

    @Test fun logKeepsEntriesNewestFirstWithStackLinesAttached() {
        AppLog.error("copy", "Disk full")
        AppLog.error("net", "Timeout", IllegalStateException("boom"))
        AppLog.warn("ui", "line one\nline two")
        val e = AppLog.read()
        assertEquals(listOf("ui", "net", "copy"), e.map { it.tag })
        assertEquals("line one line two", e[0].message); assertEquals("W", e[0].level)
        assertTrue(AppLog.rawText().contains("IllegalStateException"))
        AppLog.clear(); assertTrue(AppLog.read().isEmpty())
    }

    @Test fun logIsCutDownWhenItGrowsTooBig() {
        repeat(4000) { AppLog.error("t", "x".repeat(100) + it) }
        assertTrue(AppLog.file!!.length() <= AppLog.MAX_BYTES + 400)
        assertTrue(AppLog.read(1).single().message.endsWith("3999"))
    }

    @Test fun redactionHidesEmailsAddressesPasswordsAndCredentialsInUrls() {
        val r = Redactor.redact("mail ann@example.com ip 192.168.1.20 password=hunter2 url ftp://bob:pw123@host/x mac AA:bb:CC:11:22:33 ok")
        assertFalse(r.contains("example.com")); assertFalse(r.contains("192.168")); assertFalse(r.contains("hunter2")); assertFalse(r.contains("pw123")); assertFalse(r.contains("AA:bb"))
        assertTrue(r.contains("[email]") && r.contains("[ip]") && r.contains("[mac]") && r.contains("ftp://[hidden]@host/x"))
        assertTrue(r.endsWith(" ok"))
    }

    @Test fun selfTestsRunAndTheReportIsRedactedAndZipped() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppLog.error("net", "login failed for ann@example.com from 10.0.0.5")
        val checks = Diagnostics.selfTests(ctx)
        assertTrue(checks.first { it.id == "app_storage" }.ok); assertTrue(checks.first { it.id == "zip_engine" }.ok); assertTrue(checks.first { it.id == "log_file" }.ok)
        val text = Diagnostics.report(ctx, "1.0", checks, includeDevice = true, includeLog = true, redact = true) { it }
        assertTrue(text.contains("Droid Explorer 1.0") && text.contains("login failed")); assertFalse(text.contains("example.com")); assertFalse(text.contains("10.0.0.5"))
        val raw = Diagnostics.report(ctx, "1.0", checks, includeDevice = false, includeLog = true, redact = false) { it }
        assertTrue(raw.contains("example.com")); assertFalse(raw.contains("== device =="))
        val z = Diagnostics.exportZip(dir, text)!!
        ZipFile(z).use { assertEquals(listOf("report.txt"), it.entries().asSequence().map { e -> e.name }.toList()) }
        assertEquals("Droid Explorer support report (2).zip", Diagnostics.exportZip(dir, text)!!.name)
    }

    @Test fun theDialogOpensFromMore() {
        File(dir, "a.txt").writeText("x")
        rule.setContent {
            DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Tools").performClick()
        rule.onNodeWithText("Diagnostics and support…").performClick()
        rule.waitUntil(10000) { rule.onAllNodesWithText("Diagnostics").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun theLogCanBeCutToATimeRange() {
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        val old = fmt.format(java.util.Date(1_000_000_000_000L))
        val recent = fmt.format(java.util.Date(1_000_000_000_000L + 3600_000L))
        val text = "$old\tE\ttag\told one\n    at old.Stack\n$recent\tE\ttag\tnew one\n    at new.Stack\n"
        val cut = AppLog.since(text, 1_000_000_000_000L + 1800_000L)
        org.junit.Assert.assertTrue("new one" in cut && "new.Stack" in cut)
        org.junit.Assert.assertFalse("old one" in cut || "old.Stack" in cut)
        org.junit.Assert.assertEquals(text, AppLog.since(text, 0))
        org.junit.Assert.assertEquals("", AppLog.since(text, 2_000_000_000_000L))
    }
}
