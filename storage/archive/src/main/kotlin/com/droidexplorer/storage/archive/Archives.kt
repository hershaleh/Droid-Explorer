package com.droidexplorer.storage.archive

import java.io.File

/** Which files are archives that can be browsed and extracted. ZIP, 7z and tar can also be changed from the inside; RAR and ISO are read-only (RAR may not be written). */
object Archives {
    private val STREAM = listOf(".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz", ".tar", ".7z", ".rar", ".iso")

    fun isZip(name: String) = name.endsWith(".zip", ignoreCase = true)
    fun isStream(name: String) = STREAM.any { name.endsWith(it, ignoreCase = true) }
    fun isArchive(name: String) = isZip(name) || isStream(name)

    /** Zip, 7z and tar archives can be changed from the inside (7z and tar by rewriting them); RAR and ISO cannot. */
    fun isEditable(name: String) = isZip(name) || StreamArchive.canModify(name)

    /** Changes [archive] (see [ZipArchive.modify]); a zip is changed in a copy, a 7z or tar is rewritten. */
    fun modify(
        archive: File,
        remove: List<String> = emptyList(),
        addFolders: List<String> = emptyList(),
        add: List<File> = emptyList(),
        into: String = "",
        rename: Pair<String, String>? = null,
        listener: com.droidexplorer.storage.api.TransferListener = object : com.droidexplorer.storage.api.TransferListener {},
    ) = if (isZip(archive.name)) ZipArchive.modify(archive, remove, addFolders, add, into, rename, listener)
    else StreamArchive.modify(archive, remove, addFolders, add, into, rename, listener)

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

    /** True when the archive needs a password (ZIP with AES or ZipCrypto, or 7z). */
    fun isEncrypted(archive: File): Boolean =
        if (isZip(archive.name)) ZipPassword.isEncrypted(archive) else StreamArchive.isEncrypted7z(archive)

    /** True when [password] opens the encrypted [archive]. */
    fun passwordFits(archive: File, password: String): Boolean =
        if (isZip(archive.name)) ZipPassword.passwordFits(archive, password) else StreamArchive.passwordFits7z(archive, password)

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
        } else if (isZip(archive.name)) ZipArchive.extract(archive, destDir, listener, select = select) else {
            if (archive.name.endsWith(".7z", ignoreCase = true) && StreamArchive.isEncrypted7z(archive)) {
                if (password.isNullOrEmpty()) throw ArchiveException(ArchiveError.ENCRYPTED, archive.name)
                if (!StreamArchive.passwordFits7z(archive, password)) throw ArchiveException(ArchiveError.WRONG_PASSWORD, archive.name)
            }
            StreamArchive.extract(archive, destDir, listener, select = select, password = password)
        }
}
