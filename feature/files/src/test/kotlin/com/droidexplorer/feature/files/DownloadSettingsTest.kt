package com.droidexplorer.feature.files

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadSettingsTest {
    private fun queue() = DownloadQueue(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))

    @Test fun limitAndParallelCountAreAppliedAndRemembered() {
        val s = InMemorySettings(); val q = queue()
        DownloadSettings.applyLimit(q, s, "500"); DownloadSettings.applyParallel(q, s, "4")
        assertEquals(500L * 1024, q.limitBytesPerSec); assertEquals(4, q.maxParallel)
        val q2 = queue(); DownloadSettings.load(q2, s)
        assertEquals(500L * 1024, q2.limitBytesPerSec); assertEquals(4, q2.maxParallel)
    }

    @Test fun emptyOrBadValuesAreSafe() {
        val s = InMemorySettings(); val q = queue()
        DownloadSettings.applyLimit(q, s, "100"); DownloadSettings.applyLimit(q, s, "")
        assertEquals(0L, q.limitBytesPerSec); assertNull(s.text(DownloadSettings.LIMIT_KEY))
        DownloadSettings.applyParallel(q, s, "3"); DownloadSettings.applyParallel(q, s, "0"); DownloadSettings.applyParallel(q, s, "9"); DownloadSettings.applyParallel(q, s, "")
        assertEquals(3, q.maxParallel)
        s.putText(DownloadSettings.PARALLEL_KEY, "99"); s.putText(DownloadSettings.LIMIT_KEY, "x")
        val q2 = queue(); DownloadSettings.load(q2, s)
        assertEquals(5, q2.maxParallel); assertEquals(0L, q2.limitBytesPerSec)
    }
}
