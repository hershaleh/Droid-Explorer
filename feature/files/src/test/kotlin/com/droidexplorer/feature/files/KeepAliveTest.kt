package com.droidexplorer.feature.files

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class KeepAliveTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After fun reset() { KeepAlive.update(context, null) { false } }

    @Test fun textDescribesTheWork() {
        assertNull(KeepAlive.describe(context, 0, 0))
        assertEquals("2 file operations in progress", KeepAlive.describe(context, 2, 0))
        assertEquals("3 downloads in progress", KeepAlive.describe(context, 0, 3))
        assertEquals("1 file operations and 2 downloads", KeepAlive.describe(context, 1, 2)?.replace("1 file operations", "1 file operations"))
    }

    @Test fun theServiceStartsWhenWorkBeginsAndStopsWhenItEnds() {
        val app = shadowOf(context as android.app.Application)
        KeepAlive.update(context, "x") { false }
        val started = app.nextStartedService
        assertNotNull(started); assertEquals(KeepAliveService::class.java.name, started.component?.className)
        assertEquals("x", KeepAlive.text)
        KeepAlive.update(context, "y") { false } // a change only refreshes the notification
        assertNull(app.nextStartedService)
        KeepAlive.update(context, null) { false }
        assertNotNull(app.nextStoppedService)
        assertNull(KeepAlive.text)
    }

    @Test fun aFinishedNoticeIsPostedOnlyWhenTheAppIsInTheBackground() {
        shadowOf(context as android.app.Application).grantPermissions("android.permission.POST_NOTIFICATIONS")
        val nm = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        KeepAlive.update(context, "x") { false }
        KeepAlive.update(context, null) { false }
        assertEquals(0, nm.allNotifications.count { it.extras.getString("android.title") == "Operation finished" })
        KeepAlive.update(context, "x") { true }
        KeepAlive.update(context, null) { true }
        assertEquals(1, nm.allNotifications.count { it.extras.getString("android.title") == "Operation finished" })
    }
}
