package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentCheckBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val LABELS = mapOf(
    "section_device" to R.string.di_section_device, "section_processor" to R.string.di_section_processor, "section_memory" to R.string.di_section_memory,
    "section_storage" to R.string.di_section_storage, "section_display" to R.string.di_section_display, "section_battery" to R.string.di_section_battery,
    "section_network" to R.string.di_section_network, "section_sensors" to R.string.di_section_sensors,
    "manufacturer" to R.string.di_manufacturer, "model" to R.string.di_model, "android" to R.string.di_android, "patch" to R.string.di_patch,
    "build" to R.string.di_build, "language" to R.string.di_language, "timezone" to R.string.di_timezone, "abis" to R.string.di_abis,
    "cores" to R.string.di_cores, "hardware" to R.string.di_hardware, "ram_total" to R.string.di_ram_total, "ram_free" to R.string.di_ram_free,
    "low_memory" to R.string.di_low_memory, "storage_total" to R.string.di_storage_total, "storage_free" to R.string.di_storage_free,
    "storage_used" to R.string.di_storage_used, "resolution" to R.string.di_resolution, "density" to R.string.di_density, "scale" to R.string.di_scale,
    "level" to R.string.di_level, "charging" to R.string.di_charging, "temperature" to R.string.di_temperature, "health" to R.string.di_health,
    "connection" to R.string.di_connection, "sensor_count" to R.string.di_sensor_count, "sensor" to R.string.di_sensor,
)

private val VALUES = mapOf(
    "yes" to R.string.di_yes, "no" to R.string.di_no, "charging" to R.string.di_v_charging, "full" to R.string.di_v_full,
    "not_charging" to R.string.di_v_not_charging, "unknown" to R.string.di_v_unknown, "good" to R.string.di_v_good,
    "overheat" to R.string.di_v_overheat, "dead" to R.string.di_v_dead, "cold" to R.string.di_v_cold,
    "offline" to R.string.di_v_offline, "wifi" to R.string.di_v_wifi, "mobile" to R.string.di_v_mobile, "ethernet" to R.string.di_v_ethernet,
    "vpn" to R.string.di_v_vpn, "other" to R.string.di_v_other,
)

/** "Device information": facts about this device, grouped, with a report that can be saved as text into the current folder. */
@Composable
fun DeviceInfoDialog(saveInto: String?, onSaved: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var sections by remember { mutableStateOf<List<InfoSection>?>(null) }
    var chosen by remember { mutableStateOf<Set<String>>(emptySet()) }
    var message by remember { mutableStateOf<String?>(null) }
    val c = FluentTheme.colors
    LaunchedEffect(Unit) {
        val s = withContext(Dispatchers.IO) { DeviceInfo.collect(context) }
        sections = s; chosen = s.map { it.id }.toSet()
    }
    val res = context.resources
    val label: (String) -> String = { k -> LABELS[k]?.let { res.getString(it) } ?: k }
    val value: (String, String) -> String = { _, v -> VALUES[v]?.let { res.getString(it) } ?: v }
    val saved = stringResource(R.string.di_saved)
    val failed = stringResource(R.string.di_failed)
    ExplorerDialog(
        title = stringResource(R.string.di_title),
        onDismissRequest = onClose,
        buttons = {
            if (saveInto != null) ExplorerDialogButton(stringResource(R.string.di_save), {
                val s = sections.orEmpty().filter { it.id in chosen }
                val target = File(saveInto, "Device info.txt").let { f -> var t = f; var n = 2; while (t.exists()) { t = File(saveInto, "Device info ($n).txt"); n++ }; t }
                message = try { target.writeText(DeviceInfo.report(s, label, value)); onSaved(); saved.format(target.name) } catch (_: java.io.IOException) { failed }
            }, enabled = chosen.isNotEmpty() && sections != null)
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("di-message")) }
        val s = sections
        if (s == null) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
        else Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            s.forEach { sec ->
                FluentCheckBox(sec.id in chosen, { on -> chosen = if (on) chosen + sec.id else chosen - sec.id }, label = label("section_" + sec.id), modifier = Modifier.testTag("di-section").padding(top = 6.dp))
                sec.rows.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(start = 28.dp).testTag("di-row")) {
                        Text(label(r.key), color = c.textSecondary, modifier = Modifier.weight(1f))
                        Text(value(r.key, r.value), color = c.textPrimary, modifier = Modifier.weight(1.4f))
                    }
                }
            }
        }
    }
}
