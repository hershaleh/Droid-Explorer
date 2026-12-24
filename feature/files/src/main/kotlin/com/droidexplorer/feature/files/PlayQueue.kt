package com.droidexplorer.feature.files

import java.io.File

/** The list of songs the background player works through, with the same shuffle and repeat rules as the player window. */
class PlayQueue(
    paths: List<String>,
    start: Int = 0,
    var shuffle: Boolean = false,
    var repeat: RepeatMode = RepeatMode.OFF,
    private val random: (Int) -> Int = { n -> kotlin.random.Random.nextInt(n) },
) {
    val paths: List<String> = paths.filter { File(it).isFile }
    var index: Int = if (this.paths.isEmpty()) 0 else start.coerceIn(0, this.paths.size - 1)
        private set

    val current: String? get() = paths.getOrNull(index)
    val title: String get() = current?.let { File(it).nameWithoutExtension }.orEmpty()
    val isEmpty: Boolean get() = paths.isEmpty()

    /** "Next" button: always moves on. */
    fun next() { index = PlayOrder.manual(index, paths.size, 1, shuffle, random) }

    /** "Previous" button. */
    fun previous() { index = PlayOrder.manual(index, paths.size, -1, shuffle, random) }

    /** A song ended by itself: moves on and returns true, or returns false when the list is finished. */
    fun ended(): Boolean {
        val n = PlayOrder.afterEnd(index, paths.size, repeat, shuffle, random) ?: return false
        index = n
        return true
    }
}

/** Hands the player's list over to the background player: only music files, starting at the one now playing. */
object BackgroundHandoff {
    fun queue(items: List<String>, current: Int): Pair<List<String>, Int> {
        val audio = items.filter { MediaKinds.isAudio(it) }
        val at = audio.indexOf(items.getOrNull(current)).coerceAtLeast(0)
        return audio to at
    }
}
