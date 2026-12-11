package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class TasksTest {
    @get:Rule val rule = createComposeRule()

    @Test fun cpuShareFromTwoSamples() {
        val a = TaskInfo.parseCpuLine("cpu  100 0 100 700 100 0 0 0 0 0")!!
        val b = TaskInfo.parseCpuLine("cpu  200 0 200 800 100 0 0 0 0 0")!!
        // 100 more user + 100 system busy, 100 more idle: 200 of 300.
        assertEquals(66, TaskInfo.cpuPercent(a, b))
        assertNull(TaskInfo.cpuPercent(a, a))
        assertNull(TaskInfo.parseCpuLine("intr 1 2 3"))
        assertNull(TaskInfo.parseCpuLine(""))
    }

    @Test fun cpuFileMissingGivesNull() { assertNull(TaskInfo.sampleCpu(File("/no/such/stat"))) }

    @Test fun psOutputIsParsedAndSystemProcessesAreTold() {
        val out = """
            PID  PPID USER           RSS NAME
              1     0 root          2000 init
            512     1 system       90000 system_server
           9001   512 u0_a123     150000 com.example.app
            bad line
        """.trimIndent()
        val list = TaskInfo.parsePs(out)
        assertEquals(3, list.size)
        assertEquals("system_server", list[1].name); assertFalse(list[1].isApp)
        assertTrue(list[2].isApp); assertEquals(512, list[2].ppid); assertEquals(150000L, list[2].rssKb)
    }

    @Test fun processesThroughACommandAreSortedBiggestFirst() {
        val r = TaskInfo.processes(listOf("sh", "-c"), "printf 'PID PPID USER RSS NAME\\n1 0 root 10 a\\n2 1 root 500 b\\n'")!!
        assertEquals(listOf("b", "a"), r.map { it.name })
    }

    @Test fun noSuperuserGivesNullNotACrash() {
        assertNull(TaskInfo.processes(listOf("sh", "-c"), "exit 1"))
        assertNull(TaskInfo.processes(listOf("/no/such/su", "-c")))
    }

    @Test fun theDialogOpensFromMore() {
        val dir = Files.createTempDirectory("de-tm").toFile()
        try {
            File(dir, "a.txt").writeText("x")
            rule.setContent {
                DroidExplorerTheme { SplitExplorerScreen(ArchiveAwareProvider(LocalStorageProvider()), dir.path, listOf(VolumeInfo("Internal", dir.path))) }
            }
            rule.waitUntil(5000) { rule.onAllNodesWithText("a.txt").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithContentDescription("See more").performClick()
            rule.onNodeWithText("Tools").performClick()
            rule.onNodeWithText("Task manager…").performClick()
            rule.waitUntil(10000) { rule.onAllNodesWithText("Recent apps").fetchSemanticsNodes().isNotEmpty() }
        } finally { dir.deleteRecursively() }
    }
}
