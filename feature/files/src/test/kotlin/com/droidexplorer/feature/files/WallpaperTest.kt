package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class WallpaperTest {
    @get:Rule val rule = createComposeRule()
    private val dir = Files.createTempDirectory("de-wall").toFile()
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun turningSwapsSizesAndZeroTurnsKeepsTheSameBitmap() {
        val b = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
        assertSame(b, Wallpapers.turned(b, 0))
        assertSame(b, Wallpapers.turned(b, 4))
        val r = Wallpapers.turned(b, 1)
        assertEquals(20, r.width); assertEquals(40, r.height)
        assertEquals(20, Wallpapers.turned(b, -3).width)
    }

    @Test fun theButtonTellsTheResult() {
        val f = File(dir, "p.png")
        f.outputStream().use { Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.setContent { DroidExplorerTheme { ImageViewer(listOf(f.path), 0, false, {}, {}) } }
        rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("viewer-wallpaper")).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5000) { runCatching { rule.onNodeWithTag("viewer-wallpaper").performClick(); true }.getOrDefault(false) && rule.onAllNodes(androidx.compose.ui.test.hasTestTag("viewer-wallpaper-msg")).fetchSemanticsNodes().isNotEmpty() }
    }
}
