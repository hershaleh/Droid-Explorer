package com.droidexplorer.feature.files

import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import android.os.Process
import android.os.SystemClock
import java.io.File

/** What the phone's memory, battery and CPU look like right now. Null means Android does not tell this app. */
data class SystemLoad(
    val memTotal: Long, val memAvailable: Long,
    val batteryPercent: Int?, val batteryTempC: Double?,
    val uptimeMs: Long, val cpuPercent: Int?,
)

/** An app used lately, as far as Android reports it (needs "usage access"). */
data class RecentApp(val label: String, val packageName: String, val lastUsed: Long, val foregroundMs: Long, val isSystem: Boolean)

/** A process seen by the superuser command. */
data class ProcEntry(val pid: Int, val ppid: Int, val user: String, val rssKb: Long, val name: String) {
    /** An ordinary installed app (user id like u0_a123); everything else is part of the system. */
    val isApp: Boolean get() = TaskInfo.APP_USER.matches(user)
}

/**
 * The task manager's data. Android lets an ordinary app see very little about other apps, so everything here says
 * plainly when it is unavailable: usage access shows recently used apps, and a rooted phone shows the process list.
 */
object TaskInfo {
    val APP_USER = Regex("u\\d+_a\\d+")

    fun load(context: Context, cpu: Int? = null): SystemLoad {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mem = ActivityManager.MemoryInfo().also { runCatching { am?.getMemoryInfo(it) } }
        val battery = runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val temp = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        return SystemLoad(
            mem.totalMem, mem.availMem,
            if (level >= 0 && scale > 0) level * 100 / scale else null,
            if (temp != Int.MIN_VALUE) temp / 10.0 else null,
            SystemClock.elapsedRealtime(), cpu,
        )
    }

    // ---- CPU, from two samples of /proc/stat (Android often hides this file from apps; then it is null)
    fun parseCpuLine(line: String): LongArray? {
        val f = line.trim().split(Regex("\\s+"))
        if (f.firstOrNull() != "cpu" || f.size < 5) return null
        return f.drop(1).mapNotNull { it.toLongOrNull() }.toLongArray().takeIf { it.size >= 4 }
    }

    /** Busy share between two samples (user, nice, system, idle, iowait, ...), or null when nothing moved. */
    fun cpuPercent(a: LongArray, b: LongArray): Int? {
        val n = minOf(a.size, b.size)
        if (n < 4) return null
        val total = (0 until n).sumOf { b[it] - a[it] }
        val idle = (b[3] - a[3]) + (if (n > 4) b[4] - a[4] else 0L)
        if (total <= 0) return null
        return ((total - idle) * 100 / total).toInt().coerceIn(0, 100)
    }

    fun sampleCpu(file: File = File("/proc/stat")): LongArray? =
        runCatching { file.bufferedReader().use { it.readLine() } }.getOrNull()?.let(::parseCpuLine)

    // ---- Recently used apps
    fun hasUsageAccess(context: Context): Boolean = try {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) { false }

    /** Apps used in the last 24 hours, latest first. Empty when usage access is not granted. */
    fun recentApps(context: Context, now: Long = System.currentTimeMillis()): List<RecentApp> {
        if (!hasUsageAccess(context)) return emptyList()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyList()
        val pm = context.packageManager
        val stats = runCatching { usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24L * 3600_000, now) }.getOrNull().orEmpty()
        return stats.filter { it.lastTimeUsed > 0 && it.packageName != context.packageName }
            .groupBy { it.packageName }
            .map { (pkg, list) ->
                val ai = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                RecentApp(
                    label = ai?.let { runCatching { pm.getApplicationLabel(it).toString() }.getOrNull() } ?: pkg,
                    packageName = pkg,
                    lastUsed = list.maxOf { it.lastTimeUsed },
                    foregroundMs = list.sumOf { it.totalTimeInForeground },
                    isSystem = ai != null && ai.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                )
            }
            .sortedByDescending { it.lastUsed }
    }

    /** Asks Android to end an app's background processes. Android decides; it can ignore the request. */
    @android.annotation.SuppressLint("MissingPermission") // declared by the app module
    fun stop(context: Context, packageName: String): Boolean = try {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(packageName); true
    } catch (_: Exception) { false }

    // ---- Processes (rooted phones only)
    fun parsePs(text: String): List<ProcEntry> = text.lineSequence().mapNotNull { line ->
        val f = line.trim().split(Regex("\\s+"), limit = 5)
        if (f.size < 5) return@mapNotNull null
        val pid = f[0].toIntOrNull() ?: return@mapNotNull null // the header line fails here
        ProcEntry(pid, f[1].toIntOrNull() ?: 0, f[2], f[3].toLongOrNull() ?: 0, f[4].trim())
    }.toList()

    /** Every process with its parent and memory, biggest first; null when there is no superuser. Read-only by design. */
    fun processes(su: List<String> = listOf("su", "-c"), command: String = "ps -A -o PID,PPID,USER,RSS,NAME"): List<ProcEntry>? = try {
        val p = ProcessBuilder(su + command).redirectErrorStream(true).start()
        p.outputStream.close()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        if (p.waitFor() != 0) null else parsePs(out).sortedByDescending { it.rssKb }
    } catch (_: Exception) { null }
}
