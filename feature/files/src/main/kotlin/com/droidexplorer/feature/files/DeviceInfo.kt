package com.droidexplorer.feature.files

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.util.Locale
import java.util.TimeZone

/** One line of the report: [key] is a stable name that the screen turns into a label. */
data class InfoRow(val key: String, val value: String)

data class InfoSection(val id: String, val rows: List<InfoRow>)

/** Facts about this phone or tablet, as far as Android lets an app see them. A fact Android hides is left out, never guessed. */
object DeviceInfo {
    fun collect(context: Context): List<InfoSection> = listOf(
        device(), processor(), memory(context), storage(), display(context), battery(context), network(context), sensors(context),
    ).filter { it.rows.isNotEmpty() }

    private fun device() = InfoSection("device", listOfNotNull(
        InfoRow("manufacturer", Build.MANUFACTURER.orEmpty()),
        InfoRow("model", Build.MODEL.orEmpty()),
        InfoRow("android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"),
        Build.VERSION.SECURITY_PATCH?.takeIf { it.isNotBlank() }?.let { InfoRow("patch", it) },
        InfoRow("build", Build.DISPLAY.orEmpty()),
        InfoRow("language", Locale.getDefault().toLanguageTag()),
        InfoRow("timezone", TimeZone.getDefault().id),
    ).filter { it.value.isNotBlank() })

    private fun processor() = InfoSection("processor", listOfNotNull(
        InfoRow("abis", Build.SUPPORTED_ABIS.joinToString(", ")),
        InfoRow("cores", Runtime.getRuntime().availableProcessors().toString()),
        Build.HARDWARE?.takeIf { it.isNotBlank() }?.let { InfoRow("hardware", it) },
    ))

    private fun memory(context: Context): InfoSection {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return InfoSection("memory", emptyList())
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (mi.totalMem <= 0) return InfoSection("memory", emptyList())
        return InfoSection("memory", listOf(
            InfoRow("ram_total", formatBytes(mi.totalMem)),
            InfoRow("ram_free", formatBytes(mi.availMem)),
            InfoRow("low_memory", if (mi.lowMemory) "yes" else "no"),
        ))
    }

    private fun storage(): InfoSection = try {
        val s = StatFs(Environment.getDataDirectory().path)
        val total = s.totalBytes; val free = s.availableBytes
        InfoSection("storage", listOf(
            InfoRow("storage_total", formatBytes(total)),
            InfoRow("storage_free", formatBytes(free)),
            InfoRow("storage_used", formatBytes(total - free)),
        ))
    } catch (_: Exception) { InfoSection("storage", emptyList()) }

    private fun display(context: Context): InfoSection {
        val m = context.resources.displayMetrics
        return InfoSection("display", listOf(
            InfoRow("resolution", "${m.widthPixels} × ${m.heightPixels}"),
            InfoRow("density", "${m.densityDpi} dpi"),
            InfoRow("scale", "%.2f".format(Locale.US, m.density)),
        ))
    }

    private fun battery(context: Context): InfoSection {
        val i: Intent = try { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: Exception) { null } ?: return InfoSection("battery", emptyList())
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val rows = ArrayList<InfoRow>()
        if (level >= 0 && scale > 0) rows += InfoRow("level", "${level * 100 / scale}%")
        rows += InfoRow("charging", when (i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
            BatteryManager.BATTERY_STATUS_FULL -> "full"
            BatteryManager.BATTERY_STATUS_DISCHARGING, BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not_charging"
            else -> "unknown"
        })
        val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        if (t != Int.MIN_VALUE) rows += InfoRow("temperature", "%.1f °C".format(Locale.US, t / 10.0))
        rows += InfoRow("health", when (i.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "good"; BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "dead"; BatteryManager.BATTERY_HEALTH_COLD -> "cold"; else -> "unknown"
        })
        return InfoSection("battery", rows)
    }

    @android.annotation.SuppressLint("MissingPermission") // the permission is declared by the app; a SecurityException is handled below
    private fun network(context: Context): InfoSection = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val kind = when {
            caps == null -> "offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
            else -> "other"
        }
        InfoSection("network", listOf(InfoRow("connection", kind)))
    } catch (_: Exception) { InfoSection("network", emptyList()) }

    private fun sensors(context: Context): InfoSection = try {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val list = sm.getSensorList(Sensor.TYPE_ALL)
        InfoSection("sensors", listOf(InfoRow("sensor_count", list.size.toString())) + list.map { it.name }.distinct().take(40).map { InfoRow("sensor", it) })
    } catch (_: Exception) { InfoSection("sensors", emptyList()) }

    /** Plain text of the chosen sections; [label] turns a stable name into the words shown on screen. */
    fun report(sections: List<InfoSection>, label: (String) -> String, value: (String, String) -> String = { _, v -> v }): String = buildString {
        for (s in sections) {
            appendLine("== ${label("section_" + s.id)} ==")
            for (r in s.rows) appendLine("${label(r.key)}: ${value(r.key, r.value)}")
            appendLine()
        }
    }.trimEnd() + "\n"
}
