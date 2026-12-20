package com.droidexplorer.feature.files

import java.io.File
import java.util.zip.ZipFile

/**
 * "Check file": simple local checks of one file. It never uploads anything and never says a file is safe:
 * finding nothing only means these checks found nothing.
 */
object FileSecurity {
    enum class Kind {
        DOUBLE_EXTENSION, HIDDEN_DIRECTION, TYPE_MISMATCH, INSTALLER, SCRIPT, ARCHIVE_TRAVERSAL, ARCHIVE_EXECUTABLE, ARCHIVE_BOMB, UNREADABLE_ARCHIVE,
    }
    enum class Level { INFO, WARNING }
    data class Finding(val kind: Kind, val level: Level, val detail: String = "")
    /** [type] is the real type found from the first bytes ("jpeg", "pdf", "exe", ...), or null when unknown. */
    data class Report(val name: String, val size: Long, val type: String?, val findings: List<Finding>) {
        val warnings: Int get() = findings.count { it.level == Level.WARNING }
    }

    private val executable = setOf("exe", "scr", "bat", "cmd", "com", "msi", "vbs", "js", "jse", "ps1", "jar", "apk", "lnk", "sh", "pif", "wsf", "hta", "dll")
    private val scripts = setOf("bat", "cmd", "vbs", "js", "jse", "ps1", "sh", "wsf", "hta")
    private val installers = setOf("apk", "apks", "xapk", "apkm", "msi", "exe")
    private val harmless = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "rtf", "jpg", "jpeg", "png", "gif", "bmp", "webp", "mp3", "mp4", "mkv", "avi", "mov", "zip", "rar", "7z", "csv", "odt")
    /** Extensions whose content type is known well enough to compare with the real one. */
    private val claimed = mapOf(
        "jpg" to "jpeg", "jpeg" to "jpeg", "png" to "png", "gif" to "gif", "pdf" to "pdf", "zip" to "zip", "7z" to "7z", "rar" to "rar", "docx" to "zip", "xlsx" to "zip", "pptx" to "zip", "apk" to "zip",
    )
    private const val RLO = '\u202E'
    private const val MAX_ENTRIES = 20000

    /** The real type from the first bytes, or null when not recognised. */
    fun sniff(f: File): String? {
        val b = ByteArray(16)
        val n = try { f.inputStream().use { it.read(b) } } catch (e: Exception) { return null }
        if (n < 4) return null
        fun starts(vararg x: Int) = n >= x.size && x.indices.all { (b[it].toInt() and 0xFF) == x[it] }
        return when {
            starts(0xFF, 0xD8, 0xFF) -> "jpeg"
            starts(0x89, 0x50, 0x4E, 0x47) -> "png"
            starts(0x47, 0x49, 0x46, 0x38) -> "gif"
            starts(0x25, 0x50, 0x44, 0x46) -> "pdf"
            starts(0x50, 0x4B, 0x03, 0x04) || starts(0x50, 0x4B, 0x05, 0x06) -> "zip"
            starts(0x37, 0x7A, 0xBC, 0xAF) -> "7z"
            starts(0x52, 0x61, 0x72, 0x21) -> "rar"
            starts(0x4D, 0x5A) -> "exe"
            starts(0x7F, 0x45, 0x4C, 0x46) -> "elf"
            starts(0x23, 0x21) -> "script"
            else -> null
        }
    }

    fun inspect(f: File): Report {
        val findings = ArrayList<Finding>()
        val name = f.name
        val parts = name.lowercase().split('.')
        val ext = if (parts.size > 1) parts.last() else ""
        val type = sniff(f)

        if (name.contains(RLO)) findings.add(Finding(Kind.HIDDEN_DIRECTION, Level.WARNING))
        if (parts.size >= 3 && ext in executable && parts[parts.size - 2] in harmless) findings.add(Finding(Kind.DOUBLE_EXTENSION, Level.WARNING, ".${parts[parts.size - 2]}.$ext"))

        val expected = claimed[ext]
        if (type != null && expected != null && type != expected) {
            findings.add(Finding(Kind.TYPE_MISMATCH, if (type in setOf("exe", "elf", "script")) Level.WARNING else Level.INFO, type))
        } else if (type != null && ext in harmless && ext !in claimed && type in setOf("exe", "elf", "script")) {
            findings.add(Finding(Kind.TYPE_MISMATCH, Level.WARNING, type))
        }

        if (ext in installers || type == "exe") findings.add(Finding(Kind.INSTALLER, Level.INFO))
        if (ext in scripts || type == "script") findings.add(Finding(Kind.SCRIPT, Level.INFO))

        if (type == "zip") findings.addAll(inspectZip(f))
        return Report(name, f.length(), type, findings)
    }

    private fun inspectZip(f: File): List<Finding> {
        val out = ArrayList<Finding>()
        try {
            ZipFile(f).use { z ->
                var count = 0; var total = 0L; var traversal: String? = null; var exe: String? = null
                val en = z.entries()
                while (en.hasMoreElements() && count < MAX_ENTRIES) {
                    val e = en.nextElement(); count++
                    if (e.size > 0) total += e.size
                    val n = e.name
                    if (traversal == null && (n.startsWith("/") || n.split('/', '\\').contains(".."))) traversal = n
                    if (exe == null && !e.isDirectory && n.substringAfterLast('.', "").lowercase() in executable && !f.name.endsWith(".apk", true)) exe = n
                }
                if (traversal != null) out.add(Finding(Kind.ARCHIVE_TRAVERSAL, Level.WARNING, traversal))
                if (exe != null) out.add(Finding(Kind.ARCHIVE_EXECUTABLE, Level.INFO, exe))
                val packed = f.length().coerceAtLeast(1)
                if (total > 1L shl 30 && total / packed > 100) out.add(Finding(Kind.ARCHIVE_BOMB, Level.WARNING, total.toString()))
            }
        } catch (e: Exception) {
            out.add(Finding(Kind.UNREADABLE_ARCHIVE, Level.INFO))
        }
        return out
    }

    /** A SHA-256 page on VirusTotal; opening it sends only this hash, and only when the person agrees. */
    fun virusTotalUrl(sha256: String) = "https://www.virustotal.com/gui/file/$sha256"
}
