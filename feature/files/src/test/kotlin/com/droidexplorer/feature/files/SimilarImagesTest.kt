package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarImagesTest {
    private fun gradient(f: (Int, Int) -> Int) = IntArray(SimilarImages.W * SimilarImages.H) { f(it % SimilarImages.W, it / SimilarImages.W) }

    @Test fun brightnessChangesDoNotChangeTheHashButDifferentShapesDo() {
        val a = gradient { x, y -> x * 20 + y }
        val brighter = gradient { x, y -> x * 20 + y + 30 }
        val flipped = gradient { x, y -> (SimilarImages.W - x) * 20 + y }
        assertEquals(0, SimilarImages.distance(SimilarImages.dHash(a), SimilarImages.dHash(brighter)))
        assertTrue(SimilarImages.distance(SimilarImages.dHash(a), SimilarImages.dHash(flipped)) > 30)
    }

    @Test fun groupsChainThroughNeighbours() {
        val g = SimilarImages.group(listOf(0L, 0b111L, 0b111111L, -1L), maxDistance = 3)
        assertEquals(listOf(listOf(0, 1, 2)), g.map { it.sorted() })
        assertTrue(SimilarImages.group(listOf(0L, -1L), 3).isEmpty())
    }

    @Test fun lumaGridAveragesCells() {
        val px = IntArray(18 * 16) { 0xFF000000.toInt() or (200 shl 16) or (200 shl 8) or 200 }
        assertTrue(SimilarImages.lumaGrid(px, 18, 16).all { it in 199..200 })
        val tiny = IntArray(2 * 2) { 0xFFFFFFFF.toInt() }
        assertEquals(SimilarImages.W * SimilarImages.H, SimilarImages.lumaGrid(tiny, 2, 2).size)
    }

    @Test fun scanGroupsFilesWithCloseHashesAndSkipsOthers() {
        val d = Files.createTempDirectory("sim").toFile()
        val hashes = mapOf("a.jpg" to 0L, "a-small.jpg" to 0b11L, "b.png" to -1L, "c.png" to 0b101L)
        for ((n, _) in hashes) File(d, n).writeBytes(ByteArray(if (n == "a.jpg") 3000 else 1000))
        File(d, "notes.txt").writeText("x"); File(d, ".hidden.jpg").writeBytes(ByteArray(10))
        val groups = SimilarImages.scan(listOf(d), maxDistance = 3, hasher = { hashes[it.name] })!!
        assertEquals(1, groups.size)
        assertEquals(listOf("a-small.jpg", "a.jpg", "c.png"), groups[0].files.map { File(it.path).name })
        assertEquals(setOf(File(d, "a-small.jpg").path, File(d, "c.png").path), SimilarImages.allButLargest(groups))
        d.deleteRecursively()
    }

    @Test fun cancelledScanReturnsNull() {
        val d = Files.createTempDirectory("sim2").toFile(); File(d, "a.jpg").writeBytes(ByteArray(5))
        assertEquals(null, SimilarImages.scan(listOf(d), isActive = { false }, hasher = { 0L }))
        d.deleteRecursively()
    }
}
