package com.droidexplorer.storage.network

/** Where the app plugs in the way to start a shell command through Shizuku (null until Shizuku is usable). */
object ShellBridge {
    @Volatile var shizuku: ((String) -> Process)? = null
}
