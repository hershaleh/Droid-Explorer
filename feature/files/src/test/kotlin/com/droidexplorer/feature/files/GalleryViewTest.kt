package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class GalleryViewTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    @Before fun setUp() {
        dir = Files.createTempDirectory("de-gal").toFile()
        val b = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        File(dir, "p.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(dir, "n.txt").writeText("hello")
    }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun items(selected: String? = null) = listOf(
        ExplorerItem("p.png", ItemKind.Image, "Today", 3, DateGroup.Today, selected == "p.png", File(dir, "p.png").path),
        ExplorerItem("n.txt", ItemKind.Text, "Today", 1, DateGroup.Today, selected == "n.txt", File(dir, "n.txt").path),
    )

    @Test fun thumbnailsAreShrunkCachedAndOnlyForPicturesAndVideos() {
        val p = File(dir, "p.png").path
        val t = Thumbnails.load(p, 64)
        assertNotNull(t)
        assertTrue(maxOf(t!!.width, t.height) <= 64)
        assertTrue(Thumbnails.cached(p, 64) === t)
        assertNull(Thumbnails.load(File(dir, "n.txt").path, 64))
        assertTrue(Thumbnails.canThumb("a.JPG")); assertTrue(Thumbnails.canThumb("v.mp4")); assertFalse(Thumbnails.canThumb("a.txt"))
    }

    @Test fun galleryShowsAStripAndChoosingAPictureSelectsOnlyIt() {
        val log = mutableListOf<String>()
        rule.setContent {
            DroidExplorerTheme {
                GalleryView(items(), ExplorerActions(onSelectNone = { log += "none" }, onToggleSelect = { log += it.name }))
            }
        }
        rule.onNodeWithTag("view-gallery").assertExists()
        assertEquals(2, rule.onAllNodesWithTag("gallery-thumb").fetchSemanticsNodes().size)
        rule.onNodeWithText("n.txt", useUnmergedTree = true).assertExists()
        rule.onAllNodesWithTag("gallery-thumb")[1].performClick()
        assertEquals(listOf("none", "n.txt"), log)
    }

    @Test fun contentViewListsTypeSizeAndDate() {
        rule.setContent { DroidExplorerTheme { ExplorerGridList(items(), ViewMode.Content, actions = ExplorerActions()) } }
        rule.onNodeWithTag("view-content").assertExists()
        rule.onNodeWithText("3 KB", substring = true).assertExists()
    }
}
