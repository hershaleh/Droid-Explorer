package com.droidexplorer.feature.files

/** The sleep timer of the media player: playback stops after a chosen time. */
object SleepTimer {
    val MINUTES = listOf(0, 15, 30, 60)

    /** The next choice when the button is pressed: off, 15, 30, 60, off... */
    fun next(minutes: Int): Int = MINUTES[(MINUTES.indexOf(minutes) + 1) % MINUTES.size]

    /** Milliseconds left until [endsAt], never negative; 0 when no timer is set (endsAt = 0). */
    fun remaining(endsAt: Long, now: Long): Long = if (endsAt <= 0) 0 else (endsAt - now).coerceAtLeast(0)

    fun expired(endsAt: Long, now: Long): Boolean = endsAt > 0 && now >= endsAt

    /** "12:05" style label for the minutes and seconds left (rounded up to the second). */
    fun label(remainingMs: Long): String {
        val s = (remainingMs + 999) / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}
