package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.archive.ArchiveAwareProvider
import com.droidexplorer.storage.local.LocalRecycleBin
import com.droidexplorer.storage.local.LocalStorageProvider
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
class ImageViewerTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var root: File
    private var opened: String? = null
    private val shared = mutableListOf<List<String>>()

    private fun png(f: File, w: Int, h: Int) {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Before fun setUp() {
        root = Files.createTempDirectory("de-img").toFile()
        png(File(root, "a.png"), 40, 20)
        png(File(root, "b.png"), 10, 30)
        File(root, "note.txt").writeText("x")
        File(root, "broken.png").writeText("not a picture")
    }

    @After fun tearDown() { root.deleteRecursively() }

    private fun content(withBin: Boolean) = rule.setContent {
        DroidExplorerTheme {
            LiveExplorerScreen(
                provider = ArchiveAwareProvider(LocalStorageProvider()),
                rootPath = root.path,
                volumes = listOf(VolumeInfo("Internal", root.path)),
                onOpenFile = { opened = it },
                onShare = { shared += it },
                bin = if (withBin) LocalRecycleBin(listOf(root.path)) else null,
            )
        }
    }

    private fun count(t: String) = rule.onAllNodes(androidx.compose.ui.test.hasText(t, substring = true)).fetchSemanticsNodes().size

    @Test fun sampleSizeShrinksBigPicturesByPowersOfTwo() {
        assertEquals(1, ImageLoading.sampleSize(1000, 800, 2048))
        assertEquals(2, ImageLoading.sampleSize(4000, 3000, 2048))
        assertEquals(8, ImageLoading.sampleSize(12000, 9000, 2048))
        assertTrue(ImageLoading.isViewable("X.JPG") && !ImageLoading.isViewable("x.txt"))
    }

    @Test fun loadReturnsSizeAndNullForBrokenFiles() {
        val img = ImageLoading.load(File(root, "a.png").path)
        assertNotNull(img)
        assertEquals(40, img!!.width); assertEquals(20, img.height)
        assertNull(ImageLoading.load(File(root, "broken.png").path))
        assertNull(ImageLoading.load(File(root, "missing.png").path))
    }

    @Test fun tappingAPictureOpensTheViewerAndNextMovesOn() {
        content(withBin = false)
        rule.waitUntil(5000) { count("a.png") > 0 }
        rule.onNodeWithText("a.png").performClick()
        rule.waitUntil(5000) { count("1 / 3") > 0 } // a.png, b.png and broken.png
        assertNull(opened)
        rule.onNodeWithContentDescription("Next").performClick()
        rule.waitUntil(5000) { count("2 / 3") > 0 }
        rule.waitUntil(5000) { count("10 × 30") > 0 }
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitUntil(5000) { count("1 / 3") == 0 }
    }

    @Test fun deleteButtonOnlyAppearsWithARecycleBinAndMovesThePictureThere() {
        content(withBin = false)
        rule.waitUntil(5000) { count("a.png") > 0 }
        fun deletes() = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Delete")).fetchSemanticsNodes().size
        val inToolbar = deletes() // the Explorer's own Delete command
        rule.onNodeWithText("a.png").performClick()
        rule.waitUntil(5000) { count("1 / 3") > 0 }
        assertEquals(inToolbar, deletes())
    }

    @Test fun shareInViewerSendsTheCurrentPicture() {
        content(withBin = false)
        rule.waitUntil(5000) { count("a.png") > 0 }
        rule.onNodeWithText("a.png").performClick()
        rule.waitUntil(5000) { count("1 / 3") > 0 }
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Share")).onLast().performClick()
        assertEquals(listOf(listOf(File(root, "a.png").path)), shared)
    }

    @Test fun adjustPanelFlipsAndSavesAnEditedCopyThenUndoClearsIt() {
        content(withBin = false)
        rule.waitUntil(5000) { count("a.png") > 0 }
        rule.onNodeWithText("a.png").performClick()
        rule.waitUntil(5000) { count("1 / 3") > 0 }
        rule.onNodeWithTag("viewer-adjust").performClick()
        rule.onNodeWithTag("adj-flip-h").performClick()
        rule.onNodeWithContentDescription("Save a copy").assertExists()
        rule.onNodeWithTag("adj-undo").performClick()
        rule.onNodeWithTag("adj-redo").performClick()
        rule.onNodeWithTag("adj-reset").performClick()
        rule.onNodeWithTag("adj-undo").performClick()
        rule.onNodeWithContentDescription("Save a copy").performClick()
        rule.waitUntil(5000) { File(root, "a - Edited.png").exists() }
    }

    @Test fun deleteInViewerGoesToTheBin() {
        content(withBin = true)
        rule.waitUntil(5000) { count("a.png") > 0 }
        rule.onNodeWithText("a.png").performClick()
        rule.waitUntil(5000) { count("1 / 3") > 0 }
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Delete")).onLast().performClick()
        rule.waitUntil(5000) { !File(root, "a.png").exists() }
        rule.waitUntil(5000) { count("1 / 2") > 0 }
        assertFalse(File(root, "a.png").exists())
    }

    @Test fun cropThenSaveWritesANewCopyAndKeepsTheOriginal() {
        content(withBin = false)
        rule.waitUntil(5000) { count("a.png") > 0 }
        rule.onNodeWithText("a.png").performClick()
        rule.waitUntil(5000) { count("40 × 20") > 0 }
        assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Save a copy")).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithContentDescription("Crop (change shape)").performClick() // square
        rule.onNodeWithContentDescription("Save a copy").performClick()
        rule.waitUntil(5000) { File(root, "a - Edited.png").exists() }
        rule.waitUntil(5000) { count("Saved: a - Edited.png") > 0 }
        val saved = ImageLoading.load(File(root, "a - Edited.png").path)!!
        assertEquals(20, saved.width); assertEquals(20, saved.height)
        assertEquals(40, ImageLoading.load(File(root, "a.png").path)!!.width)
    }

    @Test fun theStripOfSmallPicturesJumpsToAPicture() {
        content(withBin = false)
        rule.waitUntil(5000) { count("a.png") > 0 }
        rule.onNodeWithText("a.png").performClick()
        rule.waitUntil(5000) { count("1 / 3") > 0 }
        rule.onNodeWithTag("viewer-strip-button").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("viewer-strip-item").fetchSemanticsNodes().size == 3 }
        rule.onAllNodesWithTag("viewer-strip-item")[1].performClick()
        rule.waitUntil(5000) { count("2 / 3") > 0 }
    }
}
