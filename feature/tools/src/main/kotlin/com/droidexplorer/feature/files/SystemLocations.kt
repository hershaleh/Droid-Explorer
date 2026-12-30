package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files

/** What this app can do in one system location, as the phone allows it right now. */
data class SystemAccess(val path: String, val exists: Boolean, val canList: Boolean, val canWrite: Boolean, val rights: String)

/**
 * The special places of the phone's file system (system, data, storage, hardware views). They open read-only by default;
 * what can actually be seen depends on Android and, on a rooted phone, on Root.
 */
object SystemLocations {
    /** The places listed in the system files screen, with a short key for their explanation. */
    val places = listOf(
        "/system" to "system", "/vendor" to "vendor", "/product" to "product", "/apex" to "apex", "/etc" to "etc",
        "/data" to "data", "/storage" to "storage", "/proc" to "proc", "/sys" to "sys", "/dev" to "dev", "/mnt" to "mnt",
    )

    // Where files are never changed from the normal view. /storage (the volumes themselves) and /mnt are left out on purpose.
    private val READ_ONLY_ROOTS = listOf("/system", "/vendor", "/product", "/apex", "/etc", "/odm", "/proc", "/sys", "/dev", "/data", "/sbin", "/boot")

    fun isSystemPath(path: String): Boolean {
        val p = File(path).path
        return READ_ONLY_ROOTS.any { p == it || p.startsWith("$it/") }
    }

    fun access(path: String): SystemAccess {
        val f = File(path)
        val exists = f.exists()
        val list = exists && runCatching { f.list() != null }.getOrDefault(false)
        val rights = runCatching { java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(f.toPath())) }.getOrDefault("")
        return SystemAccess(path, exists, list, exists && f.canWrite(), rights)
    }
}
