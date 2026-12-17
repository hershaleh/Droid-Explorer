package com.droidexplorer.feature.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.FluentButton
import java.io.File

/** The sections of the home screen, in the order shown. Each can be hidden. */
object HomeSections {
    const val FAVORITES = "favorites"
    const val RECENT = "recent"
    const val FOLDERS = "recentFolders"
    const val STORAGE = "storage"
    const val TOOLS = "tools"
    val all = listOf(FAVORITES, RECENT, FOLDERS, STORAGE, TOOLS)

    /** The saved order with unknown names dropped and any missing section added at the end. */
    fun normalize(saved: List<String>): List<String> = saved.filter { it in all }.distinct().let { s -> s + all.filter { it !in s } }

    /** [order] with [id] moved one place up (delta -1) or down (+1); unchanged at the ends. */
    fun moved(order: List<String>, id: String, delta: Int): List<String> {
        val i = order.indexOf(id); val j = i + delta
        if (i < 0 || j < 0 || j > order.lastIndex) return order
        return order.toMutableList().also { it.removeAt(i); it.add(j, id) }
    }

    /** The most recent files that still exist, newest first. */
    fun existingRecents(paths: List<String>, limit: Int = 12, exists: (String) -> Boolean = { File(it).isFile }): List<String> =
        paths.filter(exists).take(limit)
}

/** A shortcut to one of the tools. */
data class HomeTool(val label: String, val onClick: () -> Unit)

/** What the home screen shows and does. */
data class HomeModel(
    val favorites: List<String>,
    val recents: List<String>,
    val volumes: List<VolumeInfo>,
    val tools: List<HomeTool>,
    val hidden: Set<String>,
    val onOpenFolder: (String) -> Unit,
    val onOpenFile: (String) -> Unit,
    val onSetHidden: (String, Boolean) -> Unit,
    val onClearRecents: () -> Unit,
    val order: List<String> = HomeSections.all,
    val onMove: (String, Int) -> Unit = { _, _ -> },
    val onRemoveFavorite: (String) -> Unit = {},
    /** Folders opened lately, newest first. */
    val recentFolders: List<String> = emptyList(),
    val onRemoveRecent: (String) -> Unit = {},
    /** Decides whether a favorite still exists; replaced in tests. */
    val exists: (String) -> Boolean = { java.io.File(it).exists() },
)

@Composable
fun HomeScreen(model: HomeModel, modifier: Modifier = Modifier) {
    val c = FluentTheme.colors
    val internal = stringResource(R.string.addr_internal)
    @Composable
    fun section(id: String, title: String, extra: (@Composable () -> Unit)? = null, body: @Composable () -> Unit) {
        if (id in model.hidden) return
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = FluentTheme.typography.subtitle, color = c.textPrimary, modifier = Modifier.weight(1f).testTag("home-title-$id"))
            extra?.invoke()
            val visible = model.order.filter { it !in model.hidden }
            if (visible.indexOf(id) > 0) Text("▲", color = c.textSecondary, modifier = Modifier.clickable { model.onMove(id, -1) }.testTag("home-up-$id"))
            if (visible.indexOf(id) in 0 until visible.lastIndex) Text("▼", color = c.textSecondary, modifier = Modifier.clickable { model.onMove(id, 1) }.testTag("home-down-$id"))
            Text(stringResource(R.string.home_hide), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.clickable { model.onSetHidden(id, true) }.testTag("home-hide-$id"))
        }
        body()
    }
    @Composable
    fun line(text: String, sub: String?, tag: String, onClick: () -> Unit) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp).testTag(tag)) {
            Text(text, color = c.textPrimary, maxLines = 1)
            if (sub != null) Text(sub, color = c.textSecondary, style = FluentTheme.typography.caption, maxLines = 1)
        }
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp).testTag("home")) {
        model.order.forEach { id -> when (id) {
        HomeSections.FAVORITES -> section(HomeSections.FAVORITES, stringResource(R.string.home_favorites)) {
            if (model.favorites.isEmpty()) Text(stringResource(R.string.home_no_favorites), color = c.textSecondary, modifier = Modifier.testTag("home-no-favorites"))
            val gone = androidx.compose.runtime.remember(model.favorites) { model.favorites.filter { !model.exists(it) }.toSet() }
            val missingText = stringResource(R.string.home_fav_missing)
            model.favorites.forEach { p ->
                if (p in gone) line(p.substringAfterLast('/'), missingText + " · " + p.substringBeforeLast('/'), "home-fav-missing-$p") { model.onRemoveFavorite(p) }
                else line(p.substringAfterLast('/'), p.substringBeforeLast('/'), "home-fav-$p") { model.onOpenFolder(p) }
            }
        }
        HomeSections.RECENT -> section(
            HomeSections.RECENT, stringResource(R.string.home_recent),
            extra = if (model.recents.isNotEmpty()) {
                { Text(stringResource(R.string.home_clear), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.clickable { model.onClearRecents() }.testTag("home-clear-recent")) }
            } else null,
        ) {
            if (model.recents.isEmpty()) Text(stringResource(R.string.home_no_recent), color = c.textSecondary, modifier = Modifier.testTag("home-no-recent"))
            model.recents.forEach { p ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { line(p.substringAfterLast('/'), p.substringBeforeLast('/'), "home-recent-$p") { model.onOpenFile(p) } }
                    Text("✕", color = c.textSecondary, modifier = Modifier.clickable { model.onRemoveRecent(p) }.padding(horizontal = 12.dp, vertical = 8.dp).testTag("home-recent-remove-$p"))
                }
            }
        }
        HomeSections.FOLDERS -> section(HomeSections.FOLDERS, stringResource(R.string.home_recent_folders)) {
            val shown = androidx.compose.runtime.remember(model.recentFolders) { model.recentFolders.filter { model.exists(it) }.take(8) }
            if (shown.isEmpty()) Text(stringResource(R.string.home_no_recent_folders), color = c.textSecondary, modifier = Modifier.testTag("home-no-recent-folders"))
            shown.forEach { p -> line(p.substringAfterLast('/'), p.substringBeforeLast('/'), "home-folder-$p") { model.onOpenFolder(p) } }
        }
        HomeSections.STORAGE -> section(HomeSections.STORAGE, stringResource(R.string.home_storage)) {
            model.volumes.forEach { v -> line(v.label.ifEmpty { internal }, v.path, "home-vol-${v.path}") { model.onOpenFolder(v.path) } }
        }
        HomeSections.TOOLS -> section(HomeSections.TOOLS, stringResource(R.string.home_tools)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                model.tools.chunked(3).forEach { rowTools ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowTools.forEach { t -> FluentButton(onClick = t.onClick, modifier = Modifier.testTag("home-tool-${t.label}")) { Text(t.label) } }
                    }
                }
            }
        }
        } }
        if (model.hidden.isNotEmpty()) {
            Text(
                stringResource(R.string.home_show_hidden), color = c.accent,
                modifier = Modifier.padding(top = 16.dp).clickable { model.hidden.forEach { model.onSetHidden(it, false) } }.testTag("home-show-hidden"),
            )
        }
    }
}
