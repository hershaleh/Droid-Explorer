package com.droidexplorer.feature.files

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.ErrorChoice
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferProgress
import com.droidexplorer.storage.api.TransferResult
import com.droidexplorer.storage.archive.ArchiveException
import com.droidexplorer.storage.archive.Archives
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue

/** What the app and the extraction service say to each other (a few Messenger messages carrying Bundles). */
object ExtractProtocol {
    const val START = 1
    const val CANCEL = 2
    const val PAUSE = 3
    const val CONFLICT_REPLY = 4
    const val ERROR_REPLY = 5

    const val PROGRESS = 11
    const val CONFLICT = 12
    const val ERROR = 13
    const val DONE = 14
    const val FAILED = 15

    fun item(b: Bundle, p: String) = StorageItem(
        b.getString("${p}path").orEmpty(), b.getString("${p}name").orEmpty(), b.getBoolean("${p}dir"),
        b.getLong("${p}size"), b.getLong("${p}mod"), b.getBoolean("${p}hidden"),
    )

    fun put(b: Bundle, p: String, i: StorageItem) {
        b.putString("${p}path", i.path); b.putString("${p}name", i.name); b.putBoolean("${p}dir", i.isDirectory)
        b.putLong("${p}size", i.sizeBytes); b.putLong("${p}mod", i.modifiedMillis); b.putBoolean("${p}hidden", i.isHidden)
    }
}

/**
 * Unpacks archives in its own process (":extract"), so a decoder that crashes or runs out of memory on a damaged or
 * hostile archive stops only this service, not the app. One service can run several unpackings; each has a session id
 * in [Message.arg1]. Questions the user must answer (name conflicts, errors) are sent back to the app and waited for.
 */
class ExtractService : Service() {
    private class Session(val id: Int, val client: Messenger) {
        @Volatile var cancelled = false
        @Volatile var paused = false
        val conflictAnswers = LinkedBlockingQueue<Bundle>()
        val errorAnswers = LinkedBlockingQueue<Bundle>()
    }

    private val sessions = ConcurrentHashMap<Int, Session>()
    private lateinit var thread: HandlerThread
    private lateinit var messenger: Messenger

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("extract-ipc").also { it.start() }
        messenger = Messenger(object : Handler(thread.looper) {
            override fun handleMessage(m: Message) {
                val s = sessions[m.arg1]
                when (m.what) {
                    ExtractProtocol.START -> m.replyTo?.let { start(Session(m.arg1, it), m.data) }
                    ExtractProtocol.CANCEL -> s?.cancelled = true
                    ExtractProtocol.PAUSE -> s?.paused = m.data.getBoolean("paused")
                    ExtractProtocol.CONFLICT_REPLY -> s?.conflictAnswers?.put(m.data)
                    ExtractProtocol.ERROR_REPLY -> s?.errorAnswers?.put(m.data)
                }
            }
        })
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    override fun onDestroy() { thread.quit(); super.onDestroy() }

    private fun send(s: Session, what: Int, data: Bundle = Bundle()) {
        runCatching { s.client.send(Message.obtain(null, what, s.id, 0).also { it.data = data }) }
    }

    private fun start(s: Session, d: Bundle) {
        sessions[s.id] = s
        Thread({
            val listener = object : TransferListener {
                override fun onProgress(progress: TransferProgress) = send(s, ExtractProtocol.PROGRESS, Bundle().apply {
                    putString("name", progress.currentName); putLong("done", progress.doneBytes); putLong("total", progress.totalBytes)
                    putInt("items", progress.doneItems); putInt("totalItems", progress.totalItems); putLong("bps", progress.bytesPerSecond)
                })

                override fun onConflict(conflict: Conflict): ConflictDecision? {
                    send(s, ExtractProtocol.CONFLICT, Bundle().apply {
                        ExtractProtocol.put(this, "s", conflict.source); ExtractProtocol.put(this, "e", conflict.existing); putInt("total", conflict.totalItems)
                    })
                    val a = s.conflictAnswers.take()
                    val choice = a.getString("choice") ?: return null
                    return ConflictDecision(ConflictChoice.valueOf(choice), a.getBoolean("all"), a.getBoolean("same"))
                }

                override fun onError(item: StorageItem, message: String): ErrorChoice? {
                    send(s, ExtractProtocol.ERROR, Bundle().apply { ExtractProtocol.put(this, "i", item); putString("message", message) })
                    return s.errorAnswers.take().getString("choice")?.let { ErrorChoice.valueOf(it) }
                }

                override fun isCancelled() = s.cancelled
                override fun isPaused() = s.paused
            }
            try {
                val r = extractor(File(d.getString("archive").orEmpty()), File(d.getString("dest").orEmpty()), listener, d.getString("password"))
                send(s, ExtractProtocol.DONE, Bundle().apply {
                    putStringArrayList("created", ArrayList(r.created)); putInt("skipped", r.skipped); putBoolean("cancelled", r.cancelled)
                    putStringArrayList("outcomePaths", ArrayList(r.outcomes.map { it.path }))
                    putStringArrayList("outcomeStates", ArrayList(r.outcomes.map { it.state.name }))
                })
            } catch (e: ArchiveException) {
                send(s, ExtractProtocol.FAILED, Bundle().apply { putString("archiveError", e.error.name); putString("detail", e.detail); putString("message", e.message) })
            } catch (t: Throwable) {
                send(s, ExtractProtocol.FAILED, Bundle().apply { putString("message", t.message ?: t.javaClass.simpleName) })
            } finally {
                sessions.remove(s.id)
            }
        }, "extract-${s.id}").start()
    }

    companion object {
        /** The unpacking itself; tests replace it. */
        @Volatile var extractor: (File, File, TransferListener, String?) -> TransferResult =
            { archive, dest, listener, password -> Archives.extract(archive, dest, listener, password = password) }
    }
}
