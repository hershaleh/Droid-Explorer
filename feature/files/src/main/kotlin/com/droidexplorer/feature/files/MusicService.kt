package com.droidexplorer.feature.files

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaPlayer
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Plays music with the player window closed: a foreground service with a notification (previous, play/pause, next, stop)
 * that also answers headset and Bluetooth buttons. It stops when the list ends or "stop" is pressed.
 */
class MusicService : Service() {
    private var player: MediaPlayer? = null
    private var queue: PlayQueue? = null
    private var remote: MediaRemote? = null
    private var playing = false
    private var startPosition = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> togglePlay()
            ACTION_NEXT -> { queue?.next(); startCurrent() }
            ACTION_PREVIOUS -> { queue?.previous(); startCurrent() }
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            else -> {
                val paths = intent?.getStringArrayListExtra(EXTRA_PATHS).orEmpty()
                val q = PlayQueue(paths, intent?.getIntExtra(EXTRA_INDEX, 0) ?: 0)
                if (q.isEmpty) { stopSelf(); return START_NOT_STICKY }
                queue = q
                if (remote == null) remote = MediaRemote(this, RemoteActions(
                    play = { if (!playing) togglePlay() }, pause = { if (playing) togglePlay() },
                    next = { queue?.next(); startCurrent() }, previous = { queue?.previous(); startCurrent() },
                    seekTo = { ms -> runCatching { player?.seekTo(ms.toInt()) } },
                ))
                startPosition = intent?.getIntExtra(EXTRA_POSITION, 0) ?: 0
                startCurrent()
            }
        }
        return START_NOT_STICKY
    }

    private fun startCurrent() {
        val q = queue ?: return
        val path = q.current ?: run { stopSelf(); return }
        runCatching { player?.release() }
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(path)
            mp.setOnCompletionListener { if (q.ended()) startCurrent() else stopSelf() }
            mp.setOnErrorListener { _, _, _ -> if (q.ended()) startCurrent() else stopSelf(); true }
            mp.prepare()
            if (startPosition > 0) { runCatching { mp.seekTo(startPosition) }; startPosition = 0 }
            mp.start()
            playing = true
        } catch (_: Exception) {
            playing = false
            if (q.ended()) startCurrent() else stopSelf()
            return
        }
        showNotification()
    }

    private fun togglePlay() {
        val p = player ?: return
        runCatching { if (playing) p.pause() else p.start() }
        playing = !playing
        showNotification()
    }

    private fun showNotification() {
        val q = queue ?: return
        val n = buildNotification(this, q.title, playing)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(ID, n)
        remote?.update(playing, runCatching { player?.currentPosition?.toLong() }.getOrNull() ?: 0L, q.title, runCatching { player?.duration?.toLong() }.getOrNull() ?: 0L)
    }

    override fun onDestroy() {
        runCatching { player?.release() }
        player = null
        remote?.release(); remote = null
        isRunning = false
        super.onDestroy()
    }

    override fun onCreate() { super.onCreate(); isRunning = true }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.droidexplorer.music.PLAY_PAUSE"
        const val ACTION_NEXT = "com.droidexplorer.music.NEXT"
        const val ACTION_PREVIOUS = "com.droidexplorer.music.PREVIOUS"
        const val ACTION_STOP = "com.droidexplorer.music.STOP"
        const val EXTRA_PATHS = "paths"
        const val EXTRA_INDEX = "index"
        const val EXTRA_POSITION = "position"
        const val CHANNEL = "music"
        const val ID = 4103

        @Volatile var isRunning = false
            private set

        /** Starts playing [paths] from [index] in the background. Returns false when Android refused to start the service. */
        fun start(context: Context, paths: List<String>, index: Int, positionMs: Int = 0): Boolean = try {
            ContextCompat.startForegroundService(
                context.applicationContext,
                Intent(context.applicationContext, MusicService::class.java).putStringArrayListExtra(EXTRA_PATHS, ArrayList(paths)).putExtra(EXTRA_INDEX, index).putExtra(EXTRA_POSITION, positionMs),
            ); true
        } catch (_: Exception) { false }

        fun stop(context: Context) { context.applicationContext.stopService(Intent(context.applicationContext, MusicService::class.java)) }

        private fun action(app: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getService(app, code, Intent(app, MusicService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

        internal fun buildNotification(app: Context, title: String, playing: Boolean): Notification {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(CHANNEL, app.getString(R.string.music_channel), NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(
                app, 0, app.packageManager.getLaunchIntentForPackage(app.packageName)?.apply { flags = Intent.FLAG_ACTIVITY_SINGLE_TOP },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(app, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(app)
            return b.setContentTitle(title).setContentText(app.getString(R.string.music_playing))
                .setSmallIcon(android.R.drawable.ic_media_play).setOngoing(true).setContentIntent(open)
                .addAction(Notification.Action.Builder(null, app.getString(R.string.music_previous), action(app, ACTION_PREVIOUS, 1)).build())
                .addAction(Notification.Action.Builder(null, app.getString(if (playing) R.string.music_pause else R.string.music_play), action(app, ACTION_PLAY_PAUSE, 2)).build())
                .addAction(Notification.Action.Builder(null, app.getString(R.string.music_next), action(app, ACTION_NEXT, 3)).build())
                .addAction(Notification.Action.Builder(null, app.getString(R.string.music_stop), action(app, ACTION_STOP, 4)).build())
                .build()
        }
    }
}
