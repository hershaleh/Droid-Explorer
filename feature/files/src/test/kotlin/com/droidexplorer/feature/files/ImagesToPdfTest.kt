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
            val t = TerminalSession(dir.path)
            assertEquals(listOf("2 pages written to o.pdf"), t.exec("topdf o.pdf a.png b.png"))
            val head = File(dir, "o.pdf").readBytes().take(5).map { it.toInt().toChar() }.joinToString("")
            assertEquals("%PDF-", head)
            val text = String(File(dir, "o.pdf").readBytes(), Charsets.ISO_8859_1)
            assertTrue(text.contains("/Count 2"))
            assertTrue(text.contains("/MediaBox [0 0 595 842]") && text.contains("/MediaBox [0 0 842 595]"))
            assertTrue(text.trimEnd().endsWith("%%EOF"))
            // every xref entry points at "N 0 obj"
            val bytes = File(dir, "o.pdf").readBytes()
            val xrefAt = text.lastIndexOf("startxref\n").let { text.substring(it + 10).trim().lineSequence().first().toInt() }
            val entries = text.substring(xrefAt).lines().drop(3).takeWhile { it.endsWith(" n ") }
            assertTrue(entries.isNotEmpty())
            entries.forEachIndexed { i, e -> assertTrue(String(bytes, e.take(10).toInt(), 8, Charsets.ISO_8859_1).startsWith("${i + 1} 0 obj")) }
            assertTrue(t.exec("topdf o.pdf a.png").first().contains("already exists"))
            File(dir, "x.txt").writeText("no")
            assertTrue(t.exec("topdf p.pdf x.txt").first().contains("not a picture"))
            assertTrue(!File(dir, "p.pdf").exists())
        } finally { dir.deleteRecursively() }
    }
}
