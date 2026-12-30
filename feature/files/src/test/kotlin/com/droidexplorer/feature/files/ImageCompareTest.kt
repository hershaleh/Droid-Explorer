package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertTextContains
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class ImageCompareTest {
    @get:Rule val rule = createComposeRule()
    @get:Rule val tmp = TemporaryFolder()

    @Test fun differenceShareCountsOnlyRealChanges() {
        val a = IntArray(100) { 0xFF102030.toInt() }
        val b = a.copyOf().also { for (i in 0 until 25) it[i] = 0xFFFFFFFF.toInt(); it[30] = 0xFF112131.toInt() }
        assertEquals(0.25f, ImageDiff.share(a, b), 0.0001f)
        assertEquals(0f, ImageDiff.share(a, a), 0f)
        assertEquals(25, ImageDiff.percent(0.25f)); assertEquals(1, ImageDiff.percent(0.001f)); assertEquals(0, ImageDiff.percent(0f))
    }

    private fun png(name: String, leftHalf: Int, rightHalf: Int): File {
        val bmp = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        for (x in 0 until 20) for (y in 0 until 10) bmp.setPixel(x, y, if (x < 10) leftHalf else rightHalf)
        return File(tmp.root, name).also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    @Test fun twoDifferentPicturesShowTheOverlayAndHowMuchDiffers() {
        val a = png("a.png", Color.RED, Color.BLUE)
        val b = png("b.png", Color.RED, Color.GREEN)
        rule.setContent { DroidExplorerTheme { CompareDialog(a.path, b.path, {}, {}) } }
        rule.waitUntil(15_000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("cmp-image-diff")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("cmp-image-diff").assertTextContains("50%")
        rule.onNodeWithTag("cmp-image-overlay").assertExists()
    }
}
