package com.droidexplorer.feature.files

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ImagesToPdfTest {
    private fun png(f: File, w: Int, h: Int) = f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun picturesBecomePages() {
        val dir = Files.createTempDirectory("de-topdf").toFile()
        try {
            png(File(dir, "a.png"), 40, 60); png(File(dir, "b.png"), 80, 30)
            ImagesToPdf.create(listOf(File(dir, "a.png"), File(dir, "b.png")), File(dir, "direct.pdf"))
            val t = TerminalSession(dir.path)
            assertEquals(listOf("2 pages written to o.pdf"), t.exec("topdf o.pdf a.png b.png"))
            val head = File(dir, "o.pdf").readBytes().take(5).map { it.toInt().toChar() }.joinToString("")
            assertEquals("%PDF-", head)
            assertTrue(t.exec("topdf o.pdf a.png").first().contains("already exists"))
            File(dir, "x.txt").writeText("no")
            assertTrue(t.exec("topdf p.pdf x.txt").first().contains("not a picture"))
            assertTrue(!File(dir, "p.pdf").exists())
        } finally { dir.deleteRecursively() }
    }
}
