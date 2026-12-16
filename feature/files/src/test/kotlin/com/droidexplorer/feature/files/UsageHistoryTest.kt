package com.droidexplorer.feature.files

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageHistoryTest {
    private val mb = 1_048_576L
    private fun snap(t: Long, total: Long, vararg kids: Pair<String, Long>) = UsageSnapshot("/s", t, total, mapOf(*kids))

    @Test fun scansAreKeptNewestFirstAndLimited() {
        val s = InMemorySettings(); val h = UsageHistory(s)
        (1..15).forEach { h.record(snap(it.toLong(), it * mb, "a b,c|d\tx" to it * mb)) }
        val list = h.of("/s")
        assertEquals(12, list.size); assertEquals(15L, list.first().millis); assertEquals(4L, list.last().millis)
        assertEquals(mapOf("a b,c|d\tx" to 15 * mb), list.first().children) // odd names survive saving
        assertEquals(list, UsageHistory(s).of("/s"))
        h.record(UsageSnapshot("/other", 1, 1, emptyMap())); assertEquals(12, h.of("/s").size); assertEquals(1, h.of("/other").size)
    }

    @Test fun switchingOffStopsRecordingAndClearWorks() {
        val s = InMemorySettings(); val h = UsageHistory(s)
        h.enabled = false; h.record(snap(1, 1)); assertTrue(h.of("/s").isEmpty())
        h.enabled = true; h.record(snap(2, 1)); h.record(UsageSnapshot("/o", 3, 1, emptyMap()))
        h.clear("/s"); assertTrue(h.of("/s").isEmpty()); assertEquals(1, h.of("/o").size)
        h.clear(); assertTrue(h.of("/o").isEmpty())
    }

    @Test fun comparisonShowsGrowthShrinkNewAndGone() {
        val old = snap(1, 100 * mb, "Photos" to 50 * mb, "Movies" to 40 * mb, "Old" to 5 * mb, "tiny" to 1000)
        val new = snap(2, 130 * mb, "Photos" to 80 * mb, "Movies" to 30 * mb, "Fresh" to 20 * mb, "tiny" to 2000)
        val c = UsageHistory.compare(old, new)
        assertEquals(30 * mb, c.totalDelta)
        assertEquals(listOf("Photos" to 30 * mb, "Fresh" to 20 * mb, "Movies" to -10 * mb, "Old" to -5 * mb), c.changes)
        assertEquals(listOf("Fresh"), c.added); assertEquals(listOf("Old"), c.removed)
    }

    @Test fun fastGrowthNeedsABigAbsoluteOrRelativeJump() {
        val mb = 1_048_576L
        assertTrue(UsageHistory.grewFast(10_000 * mb, 11_100 * mb))   // +1.1 GB
        assertTrue(UsageHistory.grewFast(200 * mb, 320 * mb))         // +120 MB, 60%
        assertFalse(UsageHistory.grewFast(10_000 * mb, 10_200 * mb))  // +200 MB of 10 GB
        assertFalse(UsageHistory.grewFast(500 * mb, 450 * mb))        // shrank
        assertFalse(UsageHistory.grewFast(0, 50 * mb))                // small
    }
}
