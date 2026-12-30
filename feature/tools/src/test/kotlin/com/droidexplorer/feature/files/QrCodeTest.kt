package com.droidexplorer.feature.files

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeTest {
    @Test fun reedSolomonMatchesTheTextbookExample() {
        val data = intArrayOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17)
        assertArrayEquals(intArrayOf(196, 35, 39, 119, 235, 215, 231, 226, 93, 23), QrCode.reedSolomon(data, 10))
    }

    @Test fun formatBitsForLevelLMask0() = assertEquals(0x77C4, QrCode.formatBits())

    @Test fun sizeGrowsWithTheTextAndStaysSquare() {
        assertEquals(21, QrCode.encode("hi")!!.size)
        assertEquals(25, QrCode.encode("x".repeat(20))!!.size)
        val m = QrCode.encode("http://192.168.1.20:8080/abcdef123456/")!!
        assertEquals(m.size, m[0].size)
        assertEquals(29, m.size)
        assertNull(QrCode.encode("x".repeat(107)))
        assertNotNull(QrCode.encode("x".repeat(106)))
    }

    @Test fun finderPatternsAndTimingAreInPlace() {
        val m = QrCode.encode("hello")!!
        val n = m.size
        listOf(0 to 0, n - 7 to 0, 0 to n - 7).forEach { (x0, y0) ->
            for (d in 0..6) { assertTrue(m[y0][x0 + d]); assertTrue(m[y0 + 6][x0 + d]); assertTrue(m[y0 + d][x0]); assertTrue(m[y0 + d][x0 + 6]) }
            assertFalse(m[y0 + 1][x0 + 1]); assertTrue(m[y0 + 3][x0 + 3])
        }
        for (i in 8 until n - 8) assertEquals(i % 2 == 0, m[6][i])
        assertTrue(m[n - 8][8])
    }

    @Test fun sameTextSameCode() {
        assertTrue(QrCode.encode("abc")!!.contentDeepEquals(QrCode.encode("abc")!!))
        assertFalse(QrCode.encode("abc")!!.contentDeepEquals(QrCode.encode("abd")!!))
    }
}
