package com.droidexplorer.feature.files

import androidx.compose.runtime.staticCompositionLocalOf

/** Asks the person to prove it is them (phone fingerprint, face, PIN or pattern). The app provides the real one. */
interface LockGate {
    /** False when the phone has no screen lock, so there is nothing to ask. */
    val available: Boolean
    fun confirm(title: String, onResult: (Boolean) -> Unit)
}

val LocalLockGate = staticCompositionLocalOf<LockGate?> { null }

/** What the lock protects, and when the app locks itself again. */
object LockPolicy {
    const val APP_KEY = "lockApp"
    const val PROTECTED_KEY = "lockProtected"
    const val GRACE_MS = 60_000L

    /** The app asks again when it was away for more than [GRACE_MS], or has not been unlocked yet. */
    fun shouldLock(enabled: Boolean, available: Boolean, unlocked: Boolean, awayMs: Long): Boolean =
        enabled && available && (!unlocked || awayMs > GRACE_MS)

    /** Runs [action] now, or after the lock check when protection of such places is on. A failed check does nothing. */
    fun guard(settings: ExplorerSettings, gate: LockGate?, title: String, action: () -> Unit) {
        if (gate != null && gate.available && settings.bool(PROTECTED_KEY, false)) gate.confirm(title) { if (it) action() } else action()
    }
}
