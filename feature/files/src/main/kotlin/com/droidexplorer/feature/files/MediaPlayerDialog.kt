package com.droidexplorer.feature.files

import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.droidexplorer.ui.design.icons.FluentIcon
import com.droidexplorer.ui.design.icons.FluentIcons
import java.io.File
import kotlinx.coroutines.delay

/** Which files the built-in player takes: what Android's own player can decode (no extra libraries). */
object MediaKinds {
    val video = setOf("mp4", "m4v", "3gp", "webm", "mkv")
    val audio = setOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "flac", "opus", "amr")
    fun isPlayable(name: String) = name.substringAfterLast('.', "").lowercase().let { it in video || it in audio }
    fun isAudio(name: String) = name.substringAfterLast('.', "").lowercase() in audio

    /** m:ss, or h:mm:ss for long items. */
    fun clock(ms: Int): String {
        val s = (ms.coerceAtLeast(0) / 1000)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }
}

/**
 * The built-in player for video and music: play/pause, a seek bar, previous/next within the folder's playable files,
 * and automatic advance. Uses Android's VideoView, which also plays audio.
 */
@Composable
fun MediaPlayerDialog(items: List<String>, startIndex: Int, settings: ExplorerSettings? = null, onClose: () -> Unit) {
    if (items.isEmpty()) { LaunchedEffect(Unit) { onClose() }; return }
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, items.lastIndex)) }
    val path = items[index]
    var playing by remember(path) { mutableStateOf(true) }
    var failed by remember(path) { mutableStateOf(false) }
    var duration by remember(path) { mutableIntStateOf(0) }
    var position by remember(path) { mutableFloatStateOf(0f) }
    var dragging by remember(path) { mutableStateOf(false) }
    var view by remember { mutableStateOf<VideoView?>(null) }
    var eq by remember { mutableStateOf<EqualizerEngine?>(null) }
    var eqOpen by remember { mutableStateOf(false) }
    var sleepEnds by remember { mutableLongStateOf(0L) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun go(d: Int) { if (items.size > 1) index = (index + d + items.size) % items.size }

    LaunchedEffect(view, path) {
        while (true) {
            val v = view
            if (v != null && !dragging && duration > 0) position = v.currentPosition.toFloat()
            delay(400)
        }
    }
    LaunchedEffect(sleepEnds) {
        while (sleepEnds > 0) {
            nowMs = System.currentTimeMillis()
            if (SleepTimer.expired(sleepEnds, nowMs)) { view?.pause(); playing = false; sleepEnds = 0; sleepMinutes = 0 }
            delay(500)
        }
    }
    DisposableEffect(Unit) { onDispose { view?.stopPlayback(); eq?.release() } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).testTag("media-player")) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayerButton(FluentIcons.Close, stringResource(R.string.viewer_close), onClose)
                Text(File(path).name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${index + 1} / ${items.size}", color = Color(0xFFCCCCCC))
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AndroidView(
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            keepScreenOn = true
                            setOnPreparedListener {
                                duration = it.duration; start()
                                if (eq == null) AndroidEqualizer.create(audioSessionId)?.let { e -> EqPresets.restore(settings, e); eq = e }
                            }
                            setOnCompletionListener { playing = false; if (items.size > 1) go(1) }
                            setOnErrorListener { _, _, _ -> failed = true; true }
                            view = this
                        }
                    },
                    update = { v ->
                        if (v.tag != path) { v.tag = path; v.setVideoPath(path) }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (MediaKinds.isAudio(path) || failed) {
                    Text(
                        if (failed) stringResource(R.string.player_cannot_play) else "♪  " + File(path).nameWithoutExtension,
                        color = Color.White, modifier = Modifier.padding(24.dp),
                    )
                }
            }
            if (eqOpen) EqualizerPanel(eq, settings)
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Slider(
                    value = position.coerceIn(0f, duration.coerceAtLeast(1).toFloat()),
                    onValueChange = { dragging = true; position = it },
                    onValueChangeFinished = { view?.seekTo(position.toInt()); dragging = false },
                    valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                    enabled = duration > 0,
                    modifier = Modifier.testTag("player-seek"),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
                    Text(MediaKinds.clock(position.toInt()), color = Color(0xFFCCCCCC))
                    PlayerButton(FluentIcons.Back, stringResource(R.string.viewer_previous), { go(-1) }, enabled = items.size > 1)
                    PlayerButton(if (playing) FluentIcons.Pause else FluentIcons.Play, stringResource(if (playing) R.string.player_pause else R.string.player_play), {
                        view?.let { v -> if (v.isPlaying) { v.pause(); playing = false } else { v.start(); playing = true } }
                    })
                    PlayerButton(FluentIcons.Forward, stringResource(R.string.viewer_next), { go(1) }, enabled = items.size > 1)
                    Text(MediaKinds.clock(duration), color = Color(0xFFCCCCCC))
                    Box(Modifier.clickable { sleepMinutes = SleepTimer.next(sleepMinutes); sleepEnds = if (sleepMinutes == 0) 0 else System.currentTimeMillis() + sleepMinutes * 60_000L; nowMs = System.currentTimeMillis() }.padding(8.dp).testTag("player-sleep")) {
                        Text(if (sleepEnds > 0) stringResource(R.string.player_sleep_on, SleepTimer.label(SleepTimer.remaining(sleepEnds, nowMs))) else stringResource(R.string.player_sleep), color = if (sleepEnds > 0) Color(0xFF60CDFF) else Color.White)
                    }
                    Box(Modifier.clickable { eqOpen = !eqOpen }.padding(8.dp).testTag("player-eq")) { Text(stringResource(R.string.eq_button), color = if (eqOpen) Color(0xFF60CDFF) else Color.White) }
                }
            }
        }
    }
}

@Composable
private fun PlayerButton(icon: FluentIcons, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier.size(44.dp).clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }.testTag("player-" + label),
        contentAlignment = Alignment.Center,
    ) { FluentIcon(icon, size = 22.dp, tint = if (enabled) Color.White else Color(0x66FFFFFF)) }
}
