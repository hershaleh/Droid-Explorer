package com.droidexplorer.feature.files

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** [detail] is a short technical value, shown next to the result. */
data class Check(val id: String, val ok: Boolean, val detail: String = "")

object Diagnostics {
    /** Small self-tests that show the person (and support) what works on this device right now. */
    fun selfTests(context: Context): List<Check> {
        val out = ArrayList<Check>()
        // Can the app save its own data?
        out += try {
            val f = File(context.filesDir, ".selftest").also { it.writeText("ok") }
            val ok = f.readText() == "ok"; f.delete(); Check("app_storage", ok)
        } catch (e: IOException) { Check("app_storage", false, e.message.orEmpty()) }
        // Access to all files (needed to see most folders)
        out += Check("all_files", try { if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true } catch (_: Exception) { false })
        // Free space on the main storage
        out += try {
            val free = StatFs(Environment.getDataDirectory().path).availableBytes
            Check("free_space", free > 100L * 1024 * 1024, formatBytes(free))
        } catch (_: Exception) { Check("free_space", false) }
        // ZIP engine
        out += try {
            val z = File(context.cacheDir, ".selftest.zip")
            ZipOutputStream(z.outputStream()).use { it.putNextEntry(ZipEntry("a.txt")); it.write(1); it.closeEntry() }
            val ok = ZipFile(z).use { it.entries().hasMoreElements() }; z.delete(); Check("zip_engine", ok)
        } catch (e: Exception) { Check("zip_engine", false, e.message.orEmpty()) }
        // Error history file
        out += Check("log_file", AppLog.file != null)
        // Network
        val net = DeviceInfo.collect(context).firstOrNull { it.id == "network" }?.rows?.firstOrNull()?.value
        out += Check("network", net != null && net != "offline", net.orEmpty())
        return out
    }

    /** The readable report: app, device, self-tests and the error history, with sensitive details hidden when [redact]. */
    fun report(context: Context, versionName: String, checks: List<Check>, includeDevice: Boolean, includeLog: Boolean, redact: Boolean, label: (String) -> String, sinceMillis: Long = 0): String {
        val text = buildString {
            appendLine("Droid Explorer $versionName")
            appendLine("Created: " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date()))
            appendLine()
            appendLine("== Self-tests ==")
            checks.forEach { appendLine("${if (it.ok) "OK  " else "FAIL"} ${label(it.id)}${if (it.detail.isNotEmpty()) " (${it.detail})" else ""}") }
            if (includeDevice) { appendLine(); append(DeviceInfo.report(DeviceInfo.collect(context), { k -> k })) }
            if (includeLog) { appendLine(); appendLine("== Error history =="); append(AppLog.since(AppLog.rawText(), sinceMillis).ifBlank { "(empty)\n" }) }
        }
        return if (redact) Redactor.redact(text) else text
    }

    /** Writes a ZIP with the report into [dir] and returns it (never overwrites). */
    fun exportZip(dir: File, report: String): File? {
        var target = File(dir, "Droid Explorer support report.zip"); var n = 2
        while (target.exists()) { target = File(dir, "Droid Explorer support report ($n).zip"); n++ }
        return try {
            ZipOutputStream(target.outputStream().buffered()).use { z ->
                z.putNextEntry(ZipEntry("report.txt")); z.write(report.toByteArray()); z.closeEntry()
            }
            target
        } catch (_: IOException) { target.delete(); null }
    }
}
