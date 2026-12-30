package com.droidexplorer.feature.files

/** Archive passwords typed during this session, kept in memory only (never saved), so an archive is not asked twice. */
class SessionPasswords {
    private val map = HashMap<String, String>()
    fun get(path: String): String? = map[path]
    fun put(path: String, password: String) { if (password.isNotEmpty()) map[path] = password }
    fun forget(path: String) { map.remove(path) }
    fun clear() = map.clear()
    val size: Int get() = map.size
}
