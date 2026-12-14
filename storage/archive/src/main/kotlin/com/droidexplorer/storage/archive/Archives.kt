package com.droidexplorer.storage.archive

import java.io.File

/** Which files are archives that can be browsed and extracted. Only ZIP can also be created (and changed from the inside); RAR is read-only because its format may not be written. */
object Archives {
    private val STREAM = listOf(".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz", ".tar", ".7z", ".rar")

    fun isZip(name: String) = name.endsWith(".zip", ignoreCase = true)
    fun isStream(name: String) = STREAM.any { name.endsWith(it, ignoreCase = true) }
    fun isArchive(name: String) = isZip(name) || isStream(name)

    /** True when [path] is a place inside an archive file (the archive itself is an ordinary file, so it is not). */
    fun isInside(path: String): Boolean {
        val parts = path.split('/')
        var current = ""
        for (i in 0 until parts.size - 1) {
            current = if (i == 0) parts[0] else "$current/${parts[i]}"
            if (isArchive(parts[i]) && File(current).isFile) return true
        }
        return false
    }

    /** The name without the archive extension: "a.tar.gz" gives "a". */
    fun baseName(name: String): String {
        val ext = (STREAM + ".zip").firstOrNull { name.endsWith(it, ignoreCase = true) } ?: return File(name).nameWithoutExtension
        return name.dropLast(ext.length)
    }

    fun list(archive: File, inner: String): List<ZipArchive.ArchiveChild> =
        if (isZip(archive.name)) ZipArchive.list(archive, inner) else StreamArchive.list(archive, inner)

    fun extract(
        archive: File,
        destDir: File,
        listener: com.droidexplorer.storage.api.TransferListener = object : com.droidexplorer.storage.api.TransferListener {},
        select: List<String>? = null,
        password: String? = null,
    ): com.droidexplorer.storage.api.TransferResult =
        if (isZip(archive.name) && ZipPassword.isEncrypted(archive)) {
            if (password.isNullOrEmpty()) throw ArchiveException(ArchiveError.ENCRYPTED, archive.name)
            ZipPassword.extract(archive, destDir, password, listener, select = select)
        } else if (isZip(archive.name)) ZipArchive.extract(archive, destDir, listener, select = select) else StreamArchive.extract(archive, destDir, listener, select = select)
}
