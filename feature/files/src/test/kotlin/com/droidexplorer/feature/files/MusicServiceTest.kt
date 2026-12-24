package com.droidexplorer.feature.files

import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MusicServiceTest {
    @Test fun anEmptyListStopsTheServiceAtOnce() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val c = Robolectric.buildService(MusicService::class.java, Intent(ctx, MusicService::class.java).putStringArrayListExtra(MusicService.EXTRA_PATHS, arrayListOf("/nonexistent/a.mp3")))
        val s = c.create().get()
        assertTrue(MusicService.isRunning)
        c.startCommand(0, 1)
        assertTrue(org.robolectric.shadows.ShadowService::class.java.let { org.robolectric.Shadows.shadowOf(s).isStoppedBySelf })
        c.destroy()
        assertFalse(MusicService.isRunning)
    }

    @Test fun theNotificationCarriesFourButtons() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val n = MusicService.buildNotification(ctx, "Song", true)
        org.junit.Assert.assertEquals(4, n.actions.size)
    }
}
