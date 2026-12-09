package com.droidexplorer.feature.files

import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

enum class InstallState { NOT_INSTALLED, UPDATE, SAME, DOWNGRADE }

/** What an APK file says about itself, and how it compares with what is installed. A good signature does not mean the file is safe. */
data class ApkDetails(
    val label: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val permissions: List<String>,
    val certSha256: String?,
    val abis: List<String>,
    val state: InstallState,
    val installedVersion: String?,
    /** null when not installed (or unknown); false means Android will refuse to update it in place. */
    val sameSigner: Boolean?,
)

object ApkInfo {
    private val bundleExt = setOf("apks", "xapk", "apkm")

    fun isApk(f: File) = f.isFile && f.extension.equals("apk", true)
    fun isBundle(f: File) = f.isFile && f.extension.lowercase() in bundleExt
    fun supports(f: File) = isApk(f) || isBundle(f)

    fun stateOf(installedCode: Long?, newCode: Long) = when {
        installedCode == null -> InstallState.NOT_INSTALLED
        newCode > installedCode -> InstallState.UPDATE
        newCode == installedCode -> InstallState.SAME
        else -> InstallState.DOWNGRADE
    }

    fun fingerprint(sig: Signature): String =
        MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString(":") { "%02X".format(it) }

    /** CPU folders inside the APK (lib/arm64-v8a/…); empty means no native code, so it runs on any CPU. */
    fun abisOf(apk: File): List<String> = try {
        ZipFile(apk).use { z -> z.entries().asSequence().map { it.name }.filter { it.startsWith("lib/") && it.count { c -> c == '/' } >= 2 }.map { it.split('/')[1] }.distinct().sorted().toList() }
    } catch (_: Exception) { emptyList() }

    /** The names of the APK files inside an .apks / .xapk / .apkm bundle. */
    fun bundleApks(f: File): List<String> = try {
        ZipFile(f).use { z -> z.entries().asSequence().map { it.name }.filter { it.endsWith(".apk", true) }.sorted().toList() }
    } catch (_: Exception) { emptyList() }

    private fun signers(p: PackageInfo?): List<Signature> {
        if (p == null) return emptyList()
        return if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners?.toList().orEmpty()
        else @Suppress("DEPRECATION") p.signatures?.toList().orEmpty()
    }

    @Suppress("DEPRECATION")
    fun read(pm: PackageManager, apk: File): ApkDetails? {
        val flags = PackageManager.GET_PERMISSIONS or (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
        val pi = try { pm.getPackageArchiveInfo(apk.path, flags) } catch (_: Exception) { null } ?: return null
        val ai = pi.applicationInfo ?: return null
        ai.sourceDir = apk.path; ai.publicSourceDir = apk.path
        val installed = try { pm.getPackageInfo(pi.packageName, flags) } catch (_: Exception) { null }
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
        val installedCode = installed?.let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else it.versionCode.toLong() }
        val newSigners = signers(pi); val oldSigners = signers(installed)
        return ApkDetails(
            label = runCatching { ai.loadLabel(pm).toString() }.getOrDefault(pi.packageName),
            packageName = pi.packageName, versionName = pi.versionName.orEmpty(), versionCode = code,
            minSdk = if (Build.VERSION.SDK_INT >= 24) ai.minSdkVersion else 0, targetSdk = ai.targetSdkVersion,
            permissions = pi.requestedPermissions?.toList().orEmpty().sorted(),
            certSha256 = newSigners.firstOrNull()?.let(::fingerprint),
            abis = abisOf(apk), state = stateOf(installedCode, code), installedVersion = installed?.versionName,
            sameSigner = if (installed == null || newSigners.isEmpty() || oldSigners.isEmpty()) null else newSigners.map(::fingerprint).toSet() == oldSigners.map(::fingerprint).toSet(),
        )
    }
}
