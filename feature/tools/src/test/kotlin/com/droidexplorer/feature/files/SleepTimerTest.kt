package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    @Test fun cyclesThroughChoices() {
        assertEquals(15, SleepTimer.next(0)); assertEquals(30, SleepTimer.next(15)); assertEquals(60, SleepTimer.next(30)); assertEquals(0, SleepTimer.next(60))
    }
    @Test fun remainingAndExpiry() {
        assertEquals(0, SleepTimer.remaining(0, 100))
        assertEquals(400, SleepTimer.remaining(500, 100)); assertEquals(0, SleepTimer.remaining(500, 900))
        assertFalse(SleepTimer.expired(0, 1000)); assertFalse(SleepTimer.expired(500, 499)); assertTrue(SleepTimer.expired(500, 500))
    }
    @Test fun labelRoundsUp() {
        assertEquals("15:00", SleepTimer.label(15 * 60_000L)); assertEquals("0:01", SleepTimer.label(1)); assertEquals("1:05", SleepTimer.label(64_500))
    }
}
