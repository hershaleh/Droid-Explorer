package com.droidexplorer.feature.files

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** What a scheduled task does: "sync" copies one folder into another; "cleanup" removes leftover temporary files. */
object TaskKind { const val SYNC = "sync"; const val CLEANUP = "cleanup"; /** Runs an automation rule; the rule's id is kept in `left`. */ const val RULE = "rule" }

data class ScheduledTask(
    val id: String, val kind: String, val name: String,
    val left: String, val right: String, val mode: SyncMode,
    val everyHours: Int, val enabled: Boolean,
    val created: Long, val lastRun: Long = 0, val lastOk: Boolean = true, val lastResult: String = "",
) {
    /** When it is due next: one interval after the last run (or after it was made, if it never ran). */
    val nextRun: Long get() = (if (lastRun > 0) lastRun else created) + everyHours * 3600_000L
}

/** The saved scheduled tasks. Each call reads the settings afresh, so the screen and the background worker agree. */
class ScheduledStore(private val settings: ExplorerSettings) {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    fun all(): List<ScheduledTask> = settings.list("scheduled").mapNotNull { line ->
        val f = line.split('|')
        if (f.size != 12) return@mapNotNull null
        ScheduledTask(
            dec(f[0]), dec(f[1]), dec(f[2]), dec(f[3]), dec(f[4]), runCatching { SyncMode.valueOf(f[5]) }.getOrDefault(SyncMode.BACKUP),
            f[6].toIntOrNull()?.coerceAtLeast(1) ?: 24, f[7] == "1", f[8].toLongOrNull() ?: 0, f[9].toLongOrNull() ?: 0, f[10] == "1", dec(f[11]),
        )
    }

    private fun save(list: List<ScheduledTask>) = settings.putList("scheduled", list.map {
        "${enc(it.id)}|${enc(it.kind)}|${enc(it.name)}|${enc(it.left)}|${enc(it.right)}|${it.mode}|${it.everyHours}|${if (it.enabled) 1 else 0}|${it.created}|${it.lastRun}|${if (it.lastOk) 1 else 0}|${enc(it.lastResult)}"
    })

    fun get(id: String) = all().firstOrNull { it.id == id }
    fun put(task: ScheduledTask) { val l = all(); save(if (l.any { it.id == task.id }) l.map { if (it.id == task.id) task else it } else l + task) }
    fun remove(id: String) = save(all().filter { it.id != id })
    fun newId(now: Long = System.currentTimeMillis()) = "t$now"
}

/** Runs one scheduled task, without any screen. Never throws; the result says what happened. */
object TaskRunner {
    data class Outcome(val ok: Boolean, val text: String)

    fun run(task: ScheduledTask, now: Long = System.currentTimeMillis(), rules: AutomationStore? = null, tags: TagStore? = null): Outcome = try {
        when (task.kind) {
            TaskKind.SYNC -> sync(task, now)
            TaskKind.CLEANUP -> cleanup(task)
            TaskKind.RULE -> rule(task, now, rules, tags)
            else -> Outcome(false, "Unknown task")
        }
    } catch (e: Exception) { Outcome(false, e.message ?: e.javaClass.simpleName) }

    private fun sync(t: ScheduledTask, now: Long): Outcome {
        val left = File(t.left); val right = File(t.right)
        if (!left.isDirectory) return Outcome(false, "Source folder is missing: ${t.left}")
        if (t.right.isBlank() || t.right == t.left) return Outcome(false, "Target folder is not valid")
        if (!right.exists()) right.mkdirs()
        if (!right.isDirectory) return Outcome(false, "Target folder is missing: ${t.right}")
        // A mirror that finds an empty source next to a full target is more likely an unplugged card than a wish to empty it.
        if (t.mode == SyncMode.MIRROR && left.list().isNullOrEmpty() && !right.list().isNullOrEmpty()) return Outcome(false, "Source is empty; mirror skipped")
        val plan = FolderSync.plan(left, right, t.mode) ?: return Outcome(false, "Could not read the folders")
        if (plan.isEmpty) return Outcome(true, "Nothing to do")
        val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date(now))
        val r = FolderSync.run(left, right, plan, stamp)
        return Outcome(r.failed.isEmpty(), "${r.done} done" + if (r.failed.isEmpty()) "" else ", ${r.failed.size} failed")
    }

    private fun rule(t: ScheduledTask, now: Long, rules: AutomationStore?, tags: TagStore?): Outcome {
        val r = rules?.get(t.left) ?: return Outcome(false, "The rule no longer exists")
        if (!r.enabled) return Outcome(true, "The rule is turned off")
        val res = AutomationStore.run(r, tags, now)
        return when {
            res.done == 0 && res.failed == 0 && res.firstError != null -> Outcome(false, "Rule not run: ${res.firstError}")
            res.failed > 0 -> Outcome(false, "${res.done} done, ${res.failed} failed (${res.firstError})")
            res.done == 0 -> Outcome(true, "Nothing to do")
            else -> Outcome(true, "${res.done} done")
        }
    }

    /** Only temporary leftovers are removed on a schedule; empty folders and files are left for a person to review. */
    private fun cleanup(t: ScheduledTask): Outcome {
        val root = File(t.left)
        if (!root.isDirectory) return Outcome(false, "Folder is missing: ${t.left}")
        val scan = Cleanup.scan(root) ?: return Outcome(false, "Could not read the folder")
        var n = 0; var bytes = 0L
        for (i in scan.items.filter { it.kind == CleanKind.TEMP }) {
            val f = File(i.path)
            if (if (f.isDirectory) f.deleteRecursively() else f.delete()) { n++; bytes += i.bytes }
        }
        return Outcome(true, if (n == 0) "Nothing to remove" else "$n removed (${formatBytes(bytes)})")
    }
}

/** Hands the schedule to Android's WorkManager, which wakes the app when a task is due (it may be late to save battery). */
object TaskScheduler {
    private fun name(id: String) = "scheduled-$id"

    fun sync(context: Context, tasks: List<ScheduledTask>, previous: Collection<String> = emptyList()) {
        val wm = WorkManager.getInstance(context.applicationContext)
        (previous - tasks.map { it.id }.toSet()).forEach { wm.cancelUniqueWork(name(it)) }
        for (t in tasks) {
            if (!t.enabled) { wm.cancelUniqueWork(name(t.id)); continue }
            val req = PeriodicWorkRequestBuilder<ScheduledTaskWorker>(t.everyHours.toLong(), TimeUnit.HOURS)
                .setInputData(androidx.work.workDataOf("id" to t.id)).build()
            wm.enqueueUniquePeriodicWork(name(t.id), ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}

class ScheduledTaskWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = PrefsSettings(applicationContext)
        val store = ScheduledStore(settings)
        val task = store.get(inputData.getString("id") ?: return Result.success()) ?: return Result.success()
        if (!task.enabled) return Result.success()
        val log = ActivityLog(settings)
        val entry = log.begin("scheduled", task.name)
        val out = TaskRunner.run(task, rules = AutomationStore(settings), tags = TagStore(settings))
        store.get(task.id)?.let { store.put(it.copy(lastRun = System.currentTimeMillis(), lastOk = out.ok, lastResult = out.text)) }
        log.finish(entry, if (out.ok) ActivityStatus.DONE else ActivityStatus.FAILED, out.text)
        return Result.success()
    }
}
