package com.droidexplorer.feature.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerTabs
import com.droidexplorer.ui.design.controls.FluentTextBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Music": the phone's songs by artist, album or all together, and playlists. Tapping a song plays the list it is in.
 * [loader] reads the songs (Android's media index); [saveInto] is a folder where a playlist can be saved as .m3u.
 */
@Composable
fun MusicLibraryDialog(
    settings: ExplorerSettings,
    loader: () -> List<Track>,
    saveInto: String?,
    onPlay: (List<String>, Int) -> Unit,
    onSaved: () -> Unit,
    onClose: () -> Unit,
) {
    val c = FluentTheme.colors
    val playlists = remember(settings) { Playlists(settings) }
    var tracks by remember { mutableStateOf<List<Track>?>(null) }
    LaunchedEffect(Unit) { tracks = withContext(Dispatchers.IO) { loader() } }
    var tab by remember { mutableIntStateOf(0) }
    var open by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }       // a group opened by tapping it
    var openPlaylist by remember { mutableStateOf<String?>(null) }
    var names by remember { mutableStateOf(playlists.names()) }
    var newName by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf<List<Track>?>(null) }
    var rev by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    val unknown = stringResource(R.string.mus_unknown)
    val saveFailed = stringResource(R.string.mus_save_failed)
    val labels = listOf(R.string.mus_artists, R.string.mus_albums, R.string.mus_songs, R.string.mus_playlists, R.string.mus_genres, R.string.mus_folders).map { stringResource(it) }

    fun reset() { open = null; openPlaylist = null; adding = null; note = null }
    @Composable fun TrackRows(list: List<Track>, onRemove: ((Track) -> Unit)? = null, onMove: ((Track, Int) -> Unit)? = null) {
        list.forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().clickable { onPlay(list.map { it.path }, i) }.padding(vertical = 6.dp).testTag("mus-track"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.title + if (t.artist.isNotEmpty()) " — " + t.artist else "", color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(MediaKinds.clock(t.durationMs.toInt()), color = c.textSecondary)
                if (onMove != null) {
                    Text("▲", color = c.textSecondary, modifier = Modifier.clickable { onMove(t, -1) }.testTag("mus-up"))
                    Text("▼", color = c.textSecondary, modifier = Modifier.clickable { onMove(t, 1) }.testTag("mus-down"))
                }
                if (onRemove != null) Text("✕", color = c.textSecondary, modifier = Modifier.clickable { onRemove(t) }.testTag("mus-remove"))
            }
        }
    }
    @Composable fun AddRow(list: List<Track>) {
        if (adding == null) {
            Box(Modifier.testTag("mus-add")) { ExplorerDialogButton(stringResource(R.string.mus_add_to), { adding = list }, enabled = list.isNotEmpty()) }
        } else {
            Text(stringResource(R.string.mus_pick_playlist), color = c.textSecondary)
            if (names.isEmpty()) Text(stringResource(R.string.mus_no_playlists), color = c.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                names.forEach { n ->
                    Box(Modifier.testTag("mus-target")) {
                        ExplorerDialogButton(n, {
                            val k = playlists.add(n, adding.orEmpty().map { it.path })
                            adding = null; rev++; note = "+$k → $n"
                        })
                    }
                }
            }
        }
    }

    ExplorerDialog(
        title = stringResource(R.string.mus_title),
        onDismissRequest = onClose,
        buttons = {
            if (open != null || openPlaylist != null) ExplorerDialogButton(stringResource(R.string.back), { reset() })
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        ExplorerTabs(labels, tab, { tab = it; reset() }, minPanelHeight = 280.dp) {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                val all = tracks
                if (rev < 0) return@Column
                if (all == null) { Text(stringResource(R.string.mus_loading), color = c.textSecondary) }
                else if (tab == 3) {
                    val pl = openPlaylist
                    if (pl == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FluentTextBox(newName, { newName = it }, Modifier.weight(1f).testTag("mus-new-name"), placeholder = stringResource(R.string.mus_new_name))
                            Box(Modifier.testTag("mus-create")) {
                                ExplorerDialogButton(stringResource(R.string.mus_create), { if (playlists.create(newName)) { newName = ""; names = playlists.names() } }, enabled = playlists.valid(newName))
                            }
                        }
                        if (names.isEmpty()) Text(stringResource(R.string.mus_no_playlists), color = c.textSecondary)
                        names.forEach { n ->
                            Row(Modifier.fillMaxWidth().clickable { openPlaylist = n }.padding(vertical = 8.dp).testTag("mus-playlist"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(n, color = c.textPrimary, modifier = Modifier.weight(1f))
                                Text("${playlists.tracks(n).size}", color = c.textSecondary)
                            }
                        }
                    } else {
                        val items = playlists.tracks(pl).map { p -> all.firstOrNull { it.path == p } ?: Track(p, File(p).nameWithoutExtension, "", "", 0L) }
                        Text(pl, color = c.textPrimary)
                        if (items.isEmpty()) Text(stringResource(R.string.mus_empty_playlist), color = c.textSecondary)
                        TrackRows(items, onRemove = { t -> playlists.remove(pl, t.path); rev++; note = null }, onMove = { t, dlt -> if (playlists.move(pl, t.path, dlt)) rev++ })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (saveInto != null && items.isNotEmpty()) Box(Modifier.testTag("mus-save-m3u")) {
                                ExplorerDialogButton(stringResource(R.string.mus_save_m3u), {
                                    val ok = runCatching { File(saveInto, "$pl.m3u").also { f -> if (!f.exists()) f.writeText(M3u.write(items.map { it.path })) else error("exists") } }.isSuccess
                                    note = if (ok) "$pl.m3u" else saveFailed; if (ok) onSaved()
                                })
                            }
                            Box(Modifier.testTag("mus-delete-playlist")) { ExplorerDialogButton(stringResource(R.string.cmd_delete), { playlists.delete(pl); names = playlists.names(); openPlaylist = null }) }
                        }
                    }
                } else if (open != null) {
                    val (name, list) = open!!
                    Text((if (tab == 5) name.substringAfterLast('/') else name).ifEmpty { unknown }, color = c.textPrimary)
                    TrackRows(list)
                    AddRow(list)
                } else if (tab == 2) {
                    FluentTextBox(query, { query = it }, Modifier.fillMaxWidth().testTag("mus-search"), placeholder = stringResource(R.string.mus_search))
                    val shown = MusicLibrary.search(all, query)
                    if (all.isEmpty()) Text(stringResource(R.string.mus_none), color = c.textSecondary)
                    TrackRows(shown)
                    AddRow(shown)
                } else {
                    val groups = MusicLibrary.groups(all, when (tab) { 0 -> MusicLibrary.By.ARTIST; 1 -> MusicLibrary.By.ALBUM; 4 -> MusicLibrary.By.GENRE; else -> MusicLibrary.By.FOLDER })
                    if (groups.isEmpty()) Text(stringResource(R.string.mus_none), color = c.textSecondary)
                    groups.forEach { (n, list) ->
                        Row(Modifier.fillMaxWidth().clickable { open = n to list }.padding(vertical = 8.dp).testTag("mus-group"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text((if (tab == 5) n.substringAfterLast('/') else n).ifEmpty { unknown }, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text("${list.size}", color = c.textSecondary)
                        }
                    }
                }
                note?.let { Text(it, color = c.textSecondary, modifier = Modifier.testTag("mus-note")) }
            }
        }
    }
}
