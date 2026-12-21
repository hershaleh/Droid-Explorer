package com.droidexplorer.feature.files

/** What the update manifest (version.json) says about the newest build. */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String = "",
)

sealed interface UpdateCheck {
    data object UpToDate : UpdateCheck
    data class Available(val info: UpdateInfo) : UpdateCheck
    data object Failed : UpdateCheck
}

enum class InstallResult { Started, NeedsPermission, DownloadFailed, Corrupt, WrongApp, WrongSigner, NotNewer }

/** Checks a downloaded update before it is handed to Android: it must be this very app, newer, and signed by the same key. */
object UpdateGuard {
    /** null means the file may be installed. */
    fun check(file: ApkDetails?, ownPackage: String, installedCode: Long): InstallResult? = when {
        file == null -> InstallResult.Corrupt
        file.packageName != ownPackage -> InstallResult.WrongApp
        file.sameSigner == false -> InstallResult.WrongSigner
        file.versionCode <= installedCode -> InstallResult.NotNewer
        else -> null
    }
}

/** Implemented by the app: knows where updates live and how to install them (needs Android and the network). */
interface AppUpdater {
    val currentVersionName: String
    suspend fun check(): UpdateCheck

    /** Downloads, verifies the checksum, then opens the system installer. [onProgress] gets 0..1. */
    suspend fun downloadAndInstall(info: UpdateInfo, onProgress: (Float) -> Unit): InstallResult
}

/** Reads the small version.json published next to every build. Kept free of Android classes so it is unit-tested. */
object UpdateManifest {
    private fun string(text: String, key: String): String? =
        Regex(""""$key"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(text)?.groupValues?.get(1)
            ?.replace("\\n", "\n")?.replace("\\\"", "\"")?.replace("\\\\", "\\")

    private fun number(text: String, key: String): Long? =
        Regex(""""$key"\s*:\s*(\d+)""").find(text)?.groupValues?.get(1)?.toLongOrNull()

    /** Returns null when the text is not a complete manifest or the download address is not https. */
    fun parse(text: String): UpdateInfo? {
        val code = number(text, "versionCode") ?: return null
        val name = string(text, "versionName") ?: return null
        val url = string(text, "apkUrl")?.takeIf { it.startsWith("https://") } ?: return null
        val sha = string(text, "sha256")?.takeIf { it.length == 64 } ?: return null
        return UpdateInfo(code, name, url, sha.lowercase(), string(text, "notes").orEmpty())
    }

    fun isNewer(info: UpdateInfo, installedCode: Long) = info.versionCode > installedCode
}
