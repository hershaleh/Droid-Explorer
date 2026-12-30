package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton

/** The side categories of the Settings page, as in Windows 11 Settings. */
enum class SettingsCategory(val title: Int) {
    GENERAL(R.string.set_cat_general),
    APPEARANCE(R.string.set_cat_appearance),
    FILES(R.string.set_cat_files),
    PRIVACY(R.string.set_cat_privacy),
    NETWORK(R.string.set_cat_network),
    NOTIFICATIONS(R.string.set_cat_notifications),
    BACKUP(R.string.set_cat_backup),
    UPDATES(R.string.set_cat_updates),
    ABOUT(R.string.set_cat_about),
}

/** One row of the Settings page. [checked] non-null makes it an on/off switch. */
data class SettingsItem(val id: String, val label: Int, val category: SettingsCategory, val checked: Boolean? = null, val run: () -> Unit)

/** The settings rows that are available right now. */
fun settingsItems(a: ExplorerActions): List<SettingsItem> = buildList {
    fun add(id: String, label: Int, cat: SettingsCategory, f: (() -> Unit)?) { if (f != null) add(SettingsItem(id, label, cat, null, f)) }
    add("options", R.string.set_folder_options, SettingsCategory.GENERAL, a.onOptions)
    add("shortcuts", R.string.kb_menu, SettingsCategory.GENERAL, a.onShowShortcuts)
    add("accent", R.string.acc_menu, SettingsCategory.APPEARANCE, a.onAccent)
    add(SettingsItem("hidden", R.string.set_show_hidden, SettingsCategory.FILES, a.showHidden) { a.onShowHidden(!a.showHidden) })
    add(SettingsItem("extensions", R.string.set_hide_extensions, SettingsCategory.FILES, a.hideExtensions) { a.onHideExtensions(!a.hideExtensions) })
    add("tags", R.string.tg_menu, SettingsCategory.FILES, a.onTags)
    add("lock", R.string.lk_menu, SettingsCategory.PRIVACY, a.onLock)
    add("network", R.string.net_add, SettingsCategory.NETWORK, a.onAddNetwork)
    add("sync", R.string.sy_menu, SettingsCategory.NETWORK, a.onSync)
    add("activity", R.string.ac_menu, SettingsCategory.NOTIFICATIONS, a.onActivity)
    add("backup", R.string.bk_menu, SettingsCategory.BACKUP, a.onBackup)
    add("updates", R.string.uc_menu, SettingsCategory.BACKUP, a.onUpdatesCenter)
    add("updates2", R.string.uc_menu, SettingsCategory.UPDATES, a.onUpdatesCenter)
    add("about", R.string.update_title, SettingsCategory.ABOUT, a.onAbout)
}

/** The Settings page: categories on the side, the rows of the chosen category beside them. */
@Composable
fun SettingsDialog(items: List<SettingsItem>, onClose: () -> Unit, initial: SettingsCategory = SettingsCategory.GENERAL) {
    val c = FluentTheme.colors
    var cat by remember { mutableStateOf(initial) }
    ExplorerDialog(
        title = stringResource(R.string.set_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.zp_cancel), onClose) },
    ) {
        Row(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
            Column(Modifier.width(150.dp).verticalScroll(rememberScrollState())) {
                SettingsCategory.entries.forEach { k ->
                    Text(
                        stringResource(k.title), color = c.textPrimary,
                        modifier = Modifier.fillMaxWidth().testTag("set-cat-${k.name}").background(if (k == cat) c.textSecondary.copy(alpha = 0.15f) else androidx.compose.ui.graphics.Color.Transparent)
                            .clickable { cat = k }.padding(8.dp),
                    )
                }
            }
            Column(Modifier.padding(start = 12.dp).verticalScroll(rememberScrollState())) {
                val rows = items.filter { it.category == cat }
                if (rows.isEmpty()) Text(stringResource(R.string.set_empty), color = c.textSecondary, modifier = Modifier.testTag("set-empty"))
                rows.forEach { r ->
                    val mark = when (r.checked) { true -> "✓ "; else -> "" }
                    Text(
                        mark + stringResource(r.label), color = c.textPrimary,
                        modifier = Modifier.fillMaxWidth().testTag("set-${r.id}").clickable { if (r.checked == null) onClose(); r.run() }.padding(vertical = 8.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}
