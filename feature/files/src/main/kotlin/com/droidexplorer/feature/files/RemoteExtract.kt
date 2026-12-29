package com.droidexplorer.feature.files

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ErrorChoice
import com.droidexplorer.storage.api.ItemOutcome
import com.droidexplorer.storage.api.ItemState
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferProgress
import com.droidexplorer.storage.api.TransferResult
import com.droidexplorer.storage.archive.ArchiveError
import com.droidexplorer.storage.archive.ArchiveException
import com.droidexplorer.storage.archive.Archives
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Gives the connection to the extraction service. [connect] returns null when it cannot be reached in time. */
interface ExtractConnector {
    fun connect(): Messenger?
    fun disconnect()
}

/** Binds the real ":extract" process service. */
class ServiceExtractConnector(private val context: Context, private val timeoutMillis: Long = 5000) : ExtractConnector {
    private var connection: ServiceConnection? = null
    var onLost: (() -> Unit)? = null

    override fun connect(): Messenger? {
        val got = arrayOfNulls<Messenger>(1)
        val latch = CountDownLatch(1)
        val c = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) { got[0] = Messenger(service); latch.countDown() }
            override fun onServiceDisconnected(name: ComponentName?) { onLost?.invoke() }
            override fun onBindingDied(name: ComponentName?) { onLost?.invoke() }
        }
        val ok = runCatching { context.bindService(Intent(context, ExtractService::class.java), c, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!ok || !latch.await(timeoutMillis, TimeUnit.MILLISECONDS)) { runCatching { context.unbindService(c) }; return null }
        connection = c
        return got[0]
    }

    override fun disconnect() { connection?.let { runCatching { context.unbindService(it) } }; connection = null }
}

/**
 * Unpacks an archive through the service in the other process. The listener gets the same progress, conflict and error
 * calls as an in-process unpacking. If the service cannot be reached the unpacking runs in this process as before;
 * if the service process dies on the way, the unpacking fails with [ArchiveError.UNREADABLE] and the app stays alive.
 */
object RemoteExtract {
    /** Tests that run extraction inside Robolectric turn this off: its service binding needs the main thread. */
    @Volatile var enabled = true

    private val ids = AtomicInteger(1)

    fun extract(connector: ExtractConnector, archive: File, dest: File, listener: TransferListener, password: String?): TransferResult {
        val service = (if (enabled) connector.connect() else null) ?: return Archives.extract(archive, dest, listener, password = password)
        val id = ids.getAndIncrement()
        val done = CountDownLatch(1)
        var result: TransferResult? = null
        var failure: Throwable? = null
        val thread = HandlerThread("extract-client-$id").also { it.start() }
        lateinit var client: Messenger
        fun reply(what: Int, data: Bundle) { runCatching { service.send(Message.obtain(null, what, id, 0).also { it.data = data }) } }
        val handler = object : Handler(thread.looper) {
            override fun handleMessage(m: Message) {
                if (m.arg1 != id) return
                val d = m.data
                when (m.what) {
                    ExtractProtocol.PROGRESS -> listener.onProgress(TransferProgress(d.getString("name").orEmpty(), d.getLong("done"), d.getLong("total"), d.getInt("items"), d.getInt("totalItems"), d.getLong("bps")))
                    ExtractProtocol.CONFLICT -> {
                        val decision = listener.onConflict(Conflict(ExtractProtocol.item(d, "s"), ExtractProtocol.item(d, "e"), d.getInt("total")))
                        reply(ExtractProtocol.CONFLICT_REPLY, Bundle().apply {
                            if (decision != null) { putString("choice", decision.choice.name); putBoolean("all", decision.applyToAll); putBoolean("same", decision.skipIdentical) }
                        })
                    }
                    ExtractProtocol.ERROR -> {
                        val choice: ErrorChoice? = listener.onError(ExtractProtocol.item(d, "i"), d.getString("message").orEmpty())
                        reply(ExtractProtocol.ERROR_REPLY, Bundle().apply { choice?.let { putString("choice", it.name) } })
                    }
                    ExtractProtocol.DONE -> {
                        val paths = d.getStringArrayList("outcomePaths").orEmpty()
                        val states = d.getStringArrayList("outcomeStates").orEmpty()
                        result = TransferResult(d.getStringArrayList("created").orEmpty(), d.getInt("skipped"), d.getBoolean("cancelled"),
                            paths.zip(states).map { (p, s) -> ItemOutcome(p, ItemState.valueOf(s)) })
                        done.countDown()
                    }
                    ExtractProtocol.FAILED -> {
                        val e = d.getString("archiveError")
                        failure = if (e != null) ArchiveException(ArchiveError.valueOf(e), d.getString("detail").orEmpty()) else IOException(d.getString("message"))
                        done.countDown()
                    }
                }
            }
        }
        client = Messenger(handler)
        val death = IBinder.DeathRecipient { failure = ArchiveException(ArchiveError.UNREADABLE, "the unpacking process stopped"); done.countDown() }
        try {
            runCatching { service.binder.linkToDeath(death, 0) }
            (connector as? ServiceExtractConnector)?.onLost = death::binderDied
            service.send(Message.obtain(null, ExtractProtocol.START, id, 0).also {
                it.replyTo = client
                it.data = Bundle().apply { putString("archive", archive.path); putString("dest", dest.path); password?.let { p -> putString("password", p) } }
            })
            var sentCancel = false
            var pausedSent = false
            while (!done.await(200, TimeUnit.MILLISECONDS)) {
                if (!sentCancel && listener.isCancelled()) { sentCancel = true; reply(ExtractProtocol.CANCEL, Bundle()) }
                val paused = listener.isPaused()
                if (paused != pausedSent) { pausedSent = paused; reply(ExtractProtocol.PAUSE, Bundle().apply { putBoolean("paused", paused) }) }
            }
            failure?.let { throw it }
            return result!!
        } finally {
            runCatching { service.binder.unlinkToDeath(death, 0) }
            (connector as? ServiceExtractConnector)?.onLost = null
            thread.quitSafely()
            connector.disconnect()
        }
    }
}
