package com.droidexplorer.feature.files

import android.widget.VideoView
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.graphics.asImageBitmap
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
    val resume = remember(settings) { settings?.let { PlaybackResume(it) } }
    var speed by remember { mutableFloatStateOf(1f) }
    var mp by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var audioTracks by remember(path) { mutableStateOf<List<Int>>(emptyList()) }
    var audioIndex by remember(path) { mutableIntStateOf(0) }
    val lyrics = remember(path) { if (MediaKinds.isAudio(path)) Lyrics.load(File(path)) else emptyList() }
    var cover by remember(path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(path) { cover = if (MediaKinds.isAudio(path)) withContext(Dispatchers.IO) { Cover.load(File(path)) } else null }
    val cues = remember(path) { Subtitles.findFor(File(path))?.let { Subtitles.load(it) }.orEmpty() }
    var subsOn by remember { mutableStateOf(true) }
    var sleepEnds by remember { mutableLongStateOf(0L) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val playlists = remember(settings) { settings?.let { Playlists(it) } }
    var plOpen by remember { mutableStateOf(false) }
    var plMsg by remember(path) { mutableStateOf<String?>(null) }
    val addedMsg = stringResource(R.string.player_added_to)
    val alreadyMsg = stringResource(R.string.player_already_in)
    var shuffle by remember { mutableStateOf(false) }
    var repeat by remember { mutableStateOf(RepeatMode.OFF) }
    fun go(d: Int) { index = PlayOrder.manual(index, items.size, d, shuffle) { n -> kotlin.random.Random.nextInt(n) } }

    // Headset / Bluetooth buttons.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val remoteHolder = remember { arrayOfNulls<MediaRemote>(1) }
    val latestGo = androidx.compose.runtime.rememberUpdatedState<(Int) -> Unit>({ d -> go(d) })
    DisposableEffect(Unit) {
        val r = MediaRemote(appContext, RemoteActions(
            play = { view?.start(); playing = true },
            pause = { view?.pause(); playing = false },
            next = { latestGo.value(1) },
            previous = { latestGo.value(-1) },
            seekTo = { ms -> view?.seekTo(ms.toInt()) },
        ))
        remoteHolder[0] = r
        onDispose { r.release(); remoteHolder[0] = null }
    }
    LaunchedEffect(playing, path, duration) { remoteHolder[0]?.update(playing, position.toLong(), File(path).nameWithoutExtension, duration.toLong()) }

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
    LaunchedEffect(path, duration) {
        while (duration > 0) { delay(5000); view?.let { v -> resume?.save(path, v.currentPosition.toLong(), duration.toLong()) } }
    }
    DisposableEffect(path) { onDispose { view?.let { v -> if (duration > 0) resume?.save(path, v.currentPosition.toLong(), duration.toLong()) } } }
    DisposableEffect(Unit) { onDispose { view?.stopPlayback(); eq?.release() } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val keyFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }
        Column(
            Modifier.fillMaxSize().background(Color.Black)
                .focusRequester(keyFocus).focusable()
                .onKeyEvent { ev ->
                    if (ev.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent false
                    when (PlayerKeys.action(ev.key, ev.isShiftPressed)) {
                        PlayerKey.TOGGLE -> { view?.let { v -> if (v.isPlaying) { v.pause(); playing = false } else { v.start(); playing = true } }; true }
                        PlayerKey.BACK10 -> { view?.let { v -> v.seekTo((v.currentPosition - 10_000).coerceAtLeast(0)) }; true }
                        PlayerKey.FORWARD10 -> { view?.let { v -> v.seekTo((v.currentPosition + 10_000).coerceAtMost(duration)) }; true }
                        PlayerKey.NEXT -> { if (items.size > 1) go(1); true }
                        PlayerKey.PREVIOUS -> { if (items.size > 1) go(-1); true }
                        null -> false
                    }
                }
                .testTag("media-player"),
        ) {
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
                                duration = it.duration; mp = it
                                resume?.get(path)?.takeIf { p -> p > 0 && p < it.duration }?.let { p -> seekTo(p.toInt()) }
                                runCatching { it.playbackParams = it.playbackParams.setSpeed(speed) }
                                audioTracks = runCatching { it.trackInfo.mapIndexedNotNull { i, t -> if (t.trackType == android.media.MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO) i else null } }.getOrDefault(emptyList())
                                start()
                                if (eq == null) AndroidEqualizer.create(audioSessionId)?.let { e -> EqPresets.restore(settings, e); eq = e }
                            }
                            setOnCompletionListener {
                                val next = PlayOrder.afterEnd(index, items.size, repeat, shuffle) { n -> kotlin.random.Random.nextInt(n) }
                                if (next == null) playing = false
                                else if (next == index) { seekTo(0); start(); playing = true }
                                else { playing = false; index = next }
                            }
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
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        cover?.let { b -> if (!failed) androidx.compose.foundation.Image(b.asImageBitmap(), null, Modifier.size(220.dp).testTag("player-cover")) }
                        Text(
                            if (failed) stringResource(R.string.player_cannot_play) else "♪  " + File(path).nameWithoutExtension,
                            color = Color.White, modifier = Modifier.padding(24.dp),
                        )
                        if (!failed) Subtitles.at(lyrics, position.toLong())?.let { l ->
                            Text(l, color = Color(0xFF60CDFF), style = androidx.compose.material3.MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp).testTag("player-lyrics"))
                        }
                    }
                }
            }
            if (subsOn) Subtitles.at(cues, position.toLong())?.let { line ->
                Text(line, color = Color.White, modifier = Modifier.fillMaxWidth().background(Color(0x99000000)).padding(8.dp).testTag("player-subtitle"), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            if (eqOpen) EqualizerPanel(eq, settings)
            if (plOpen && playlists != null) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).testTag("player-playlists"), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val names = playlists.names()
                if (names.isEmpty()) Text(stringResource(R.string.player_no_playlists), color = Color(0xFFCCCCCC))
                names.forEach { n -> Box(Modifier.clickable { val k = playlists.add(n, listOf(path)); plMsg = if (k > 0) addedMsg.format(n) else alreadyMsg.format(n) }.padding(8.dp).testTag("player-playlist-$n")) { Text(n, color = Color.White) } }
                plMsg?.let { Text(it, color = Color(0xFF60CDFF), modifier = Modifier.testTag("player-playlist-msg")) }
            }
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
                    Box(Modifier.clickable { shuffle = !shuffle }.padding(8.dp).testTag("player-shuffle")) { Text(stringResource(R.string.player_shuffle), color = if (shuffle) Color(0xFF60CDFF) else Color.White) }
                    Box(Modifier.clickable { repeat = repeat.next() }.padding(8.dp).testTag("player-repeat")) {
                        Text(stringResource(when (repeat) { RepeatMode.OFF -> R.string.player_repeat_off; RepeatMode.ALL -> R.string.player_repeat_all; RepeatMode.ONE -> R.string.player_repeat_one }), color = if (repeat != RepeatMode.OFF) Color(0xFF60CDFF) else Color.White)
                    }
                    Box(Modifier.clickable { speed = PlayerSpeeds.next(speed); mp?.let { m -> runCatching { m.playbackParams = m.playbackParams.setSpeed(speed) } } }.padding(8.dp).testTag("player-speed")) { Text(PlayerSpeeds.label(speed), color = if (speed != 1f) Color(0xFF60CDFF) else Color.White) }
                    Box(Modifier.clickable { view?.let { v -> v.seekTo((v.currentPosition - 10_000).coerceAtLeast(0)) } }.padding(8.dp).testTag("player-back10")) { Text("-10", color = Color.White) }
                    Box(Modifier.clickable { view?.let { v -> v.seekTo((v.currentPosition + 10_000).coerceAtMost(duration)) } }.padding(8.dp).testTag("player-fwd10")) { Text("+10", color = Color.White) }
                    if (cues.isNotEmpty()) Box(Modifier.clickable { subsOn = !subsOn }.padding(8.dp).testTag("player-subs")) { Text(stringResource(R.string.player_subs), color = if (subsOn) Color(0xFF60CDFF) else Color.White) }
                    if (audioTracks.size > 1) Box(Modifier.clickable { audioIndex = (audioIndex + 1) % audioTracks.size; mp?.let { m -> runCatching { m.selectTrack(audioTracks[audioIndex]) } } }.padding(8.dp).testTag("player-audio")) { Text(stringResource(R.string.player_audio, audioIndex + 1, audioTracks.size), color = Color.White) }
                    Box(Modifier.clickable { sleepMinutes = SleepTimer.next(sleepMinutes); sleepEnds = if (sleepMinutes == 0) 0 else System.currentTimeMillis() + sleepMinutes * 60_000L; nowMs = System.currentTimeMillis() }.padding(8.dp).testTag("player-sleep")) {
                        Text(if (sleepEnds > 0) stringResource(R.string.player_sleep_on, SleepTimer.label(SleepTimer.remaining(sleepEnds, nowMs))) else stringResource(R.string.player_sleep), color = if (sleepEnds > 0) Color(0xFF60CDFF) else Color.White)
                    }
                    if (playlists != null) Box(Modifier.clickable { plOpen = !plOpen; plMsg = null }.padding(8.dp).testTag("player-addlist")) { Text(stringResource(R.string.player_add_to_playlist), color = if (plOpen) Color(0xFF60CDFF) else Color.White) }
                    if (MediaKinds.isAudio(path)) Box(
                        Modifier.clickable {
                            val (audio, at) = BackgroundHandoff.queue(items, index)
                            val pos = view?.currentPosition ?: 0
                            view?.pause()
                            if (MusicService.start(appContext, audio, at, pos)) onClose()
                        }.padding(8.dp).testTag("player-background"),
                    ) { Text(stringResource(R.string.player_background), color = Color.White) }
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
