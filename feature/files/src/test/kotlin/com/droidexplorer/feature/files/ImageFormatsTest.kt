package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImageFormatsTest {
    @Test fun moreFormatsOpenInTheViewerAndShowAsPictures() {
        listOf("a.AVIF", "b.heif", "c.TIFF", "d.dng", "e.NEF", "f.cr2", "g.arw").forEach { assertTrue(it, ImageLoading.isViewable(it)) }
        assertFalse(ImageLoading.isViewable("x.txt"))
        listOf("a.avif", "b.heif", "c.tif", "d.dng", "e.nef", "f.svg").forEach {
            assertEquals(it, ItemKind.Image, ItemMapping.kindOf(com.droidexplorer.storage.api.StorageItem("/$it", it, false, 1, 0, false)))
        }
    }

    @Test fun aBrokenRawFileNeverCrashesTheViewer() {
        val f = java.io.File.createTempFile("raw", ".dng").also { it.writeBytes(ByteArray(64)) }
        try { ImageLoading.load(f.path) } finally { f.delete() } // the simulated decoder accepts any bytes, so only "no crash" can be checked here
    }
}
