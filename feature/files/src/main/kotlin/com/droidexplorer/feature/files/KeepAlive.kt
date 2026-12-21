package com.droidexplorer.feature.files

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Keeps the app alive while long work runs (copy, move, compress, extract, downloads): a foreground service with a
 * notification, so Android does not stop the work when the screen is off or the app is in the background.
 * It stops by itself when the work ends, and a finished-notification is posted if the person is not looking at the app.
 */
object KeepAlive {
    const val CHANNEL_WORK = "work"
    const val CHANNEL_DONE = "done"
    const val ID_WORK = 4101
    const val ID_DONE = 4102

    /** The notification text while working; null while idle. Read by the service. */
    @Volatile var text: String? = null
        private set

    /** What the notification says for [operations] running operations and [downloads] active downloads. */
    fun describe(context: Context, operations: Int, downloads: Int): String? = when {
        operations <= 0 && downloads <= 0 -> null
        downloads <= 0 -> context.getString(R.string.ka_ops, operations)
        operations <= 0 -> context.getString(R.string.ka_downloads, downloads)
        else -> context.getString(R.string.ka_both, operations, downloads)
    }

    /** True when no screen of the app is in front (a running foreground service shows as "foreground service", not "foreground"). */
    fun inBackground(context: Context): Boolean = try {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        info.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    } catch (_: Exception) { false }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, "android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED

    /** Call whenever the amount of work changes: [newText] is [describe]'s result. */
    fun update(context: Context, newText: String?, notifyOnDone: Boolean = true, inBackground: (Context) -> Boolean = ::inBackground) {
        val app = context.applicationContext
        val before = text
        text = newText
        if (newText != null) {
            if (before == null) {
                try { ContextCompat.startForegroundService(app, Intent(app, KeepAliveService::class.java)) } catch (_: Exception) { text = null }
            } else if (before != newText) KeepAliveService.refresh(app)
        } else if (before != null) {
            app.stopService(Intent(app, KeepAliveService::class.java))
            if (notifyOnDone && inBackground(app)) notifyDone(app)
        }
    }

    private fun ensureChannels(nm: NotificationManager, app: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        nm.createNotificationChannel(NotificationChannel(CHANNEL_WORK, app.getString(R.string.ka_channel_work), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, app.getString(R.string.ka_channel_done), NotificationManager.IMPORTANCE_DEFAULT))
    }

    internal fun build(app: Context, channel: String, title: String, body: String, ongoing: Boolean): Notification {
        val open = PendingIntent.getActivity(
            app, 0, app.packageManager.getLaunchIntentForPackage(app.packageName)?.apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(app, channel) else @Suppress("DEPRECATION") Notification.Builder(app)
        return b.setContentTitle(title).setContentText(body)
            .setSmallIcon(if (ongoing) android.R.drawable.stat_sys_download else android.R.drawable.stat_sys_download_done)
            .setOngoing(ongoing).setAutoCancel(!ongoing).setContentIntent(open).build()
    }

    private fun notifyDone(app: Context) {
        if (!canNotify(app)) return
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannels(nm, app)
        nm.notify(ID_DONE, build(app, CHANNEL_DONE, app.getString(R.string.ka_done_title), app.getString(R.string.ka_done_text), false))
    }
}

class KeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(KeepAlive.CHANNEL_WORK, getString(R.string.ka_channel_work), NotificationManager.IMPORTANCE_LOW))
        val n = KeepAlive.build(this, KeepAlive.CHANNEL_WORK, getString(R.string.ka_title), KeepAlive.text ?: "", true)
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(KeepAlive.ID_WORK, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(KeepAlive.ID_WORK, n)
        } catch (_: Exception) { stopSelf() }
        return START_NOT_STICKY
    }

    companion object {
        fun refresh(app: Context) {
            val nm = app.getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(KeepAlive.ID_WORK, KeepAlive.build(app, KeepAlive.CHANNEL_WORK, app.getString(R.string.ka_title), KeepAlive.text ?: "", true))
        }
    }
}
