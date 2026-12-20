package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Assert.assertEquals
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
class DownloadListFileTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-dlist").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun exportWritesUrlsAndImportReadsThemBack() {
        val q = DownloadQueue(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), maxParallel = 0)
        q.add("http://example.invalid/a.zip", dir.path)
        q.add("http://example.invalid/b.zip", dir.path)
        rule.setContent { DroidExplorerTheme { DownloadsDialog(q, dir.path, null) {} } }
        rule.onNodeWithTag("dl-export").performClick()
        val f = File(dir, "downloads.txt")
        assertTrue(f.isFile)
        assertEquals(listOf("http://example.invalid/a.zip", "http://example.invalid/b.zip"), f.readLines().filter { it.isNotBlank() })
        rule.onNodeWithTag("dl-import").performClick()
        assertEquals(4, q.items.size)
    }
}
