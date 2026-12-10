package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.PosixFilePermission

/** Changing who may read, write and run a file: rights for owner, group and others, and (with Root) owner and group. */
object Permissions {
    data class Outcome(val ok: Boolean, val message: String)

    /** "rwxr-x---" style text for the low nine bits. */
    fun symbolic(mode: Int): String = buildString {
        for (shift in intArrayOf(6, 3, 0)) {
            append(if (mode shr shift and 4 != 0) 'r' else '-'); append(if (mode shr shift and 2 != 0) 'w' else '-'); append(if (mode shr shift and 1 != 0) 'x' else '-')
        }
    }

    fun octal(mode: Int): String = (mode and 0xFFF).toString(8).padStart(3, '0')

    /** 3 or 4 octal digits ("644", "0755", "2775"), or null. */
    fun parseOctal(text: String): Int? {
        val t = text.trim()
        if (t.length !in 3..4 || !t.all { it in '0'..'7' }) return null
        return t.toInt(8)
    }

    /** [mode] with one right switched: [shift] is 6 (owner), 3 (group) or 0 (others); [bit] is 4, 2 or 1. */
    fun toggle(mode: Int, shift: Int, bit: Int): Int = mode xor (bit shl shift)

    private val NAME = Regex("[A-Za-z0-9_.][A-Za-z0-9_.-]*")
    fun validOwner(text: String) = text.isEmpty() || NAME.matches(text)

    private val PROTECTED_ROOTS = listOf("/system", "/vendor", "/product", "/proc", "/sys", "/dev", "/apex", "/odm", "/boot", "/sbin")

    /** Why a change with Root is refused, or null when it is allowed. System areas and shallow folders are never changed in bulk. */
    fun refusal(path: String, recursive: Boolean): String? {
        val parts = File(path).path.split('/').filter { it.isNotEmpty() }
        if (PROTECTED_ROOTS.any { path == it || path.startsWith("$it/") }) return "system"
        if (parts.size < 2) return "shallow"
        if (recursive && parts.size < 3) return "shallow"
        return null
    }

    private fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    /**
     * Applies [mode] (and, with Root, [owner] and [group], given by name or number) to [path].
     * Without [su] only the nine basic rights are changed, and only on files the app may change; with it the whole mode
     * (including setuid/setgid/sticky) is. [recursive] covers everything inside a folder. Links are never followed.
     */
    fun apply(path: String, mode: Int, recursive: Boolean, owner: String = "", group: String = "", su: List<String>? = null): Outcome {
        if (su != null) refusal(path, recursive)?.let { return Outcome(false, it) }
        val f = File(path)
        if (!f.exists() && !Files.isSymbolicLink(f.toPath())) return Outcome(false, "missing")
        if (su == null) {
            if (owner.isNotEmpty() || group.isNotEmpty()) return Outcome(false, "needs-root")
            return try {
                var n = 0
                val targets = if (recursive && f.isDirectory) f.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }.toList() else listOf(f)
                for (t in targets) {
                    if (Files.isSymbolicLink(t.toPath())) continue
                    Files.setPosixFilePermissions(t.toPath(), toSet(mode)); n++
                }
                Outcome(true, n.toString())
            } catch (e: Exception) { Outcome(false, "denied") }
        }
        if (!validOwner(owner) || !validOwner(group)) return Outcome(false, "bad-name")
        val r = if (recursive) "-R " else ""
        val script = buildString {
            append("chmod ${r}${octal(mode).padStart(4, '0')} ${quote(path)}")
            if (owner.isNotEmpty() || group.isNotEmpty()) append(" && chown ${r}${if (group.isEmpty()) owner else "$owner:$group"} ${quote(path)}")
        }
        return try {
            val p = ProcessBuilder(su + script).redirectErrorStream(true).start()
            p.outputStream.close()
            val out = p.inputStream.readBytes().toString(Charsets.UTF_8).trim()
            if (p.waitFor() == 0) Outcome(true, "") else Outcome(false, out.ifEmpty { "denied" })
        } catch (e: Exception) { Outcome(false, "no-root") }
    }

    private fun toSet(mode: Int): Set<PosixFilePermission> {
        val all = listOf(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
            PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_WRITE, PosixFilePermission.GROUP_EXECUTE,
            PosixFilePermission.OTHERS_READ, PosixFilePermission.OTHERS_WRITE, PosixFilePermission.OTHERS_EXECUTE,
        )
        return all.filterIndexed { i, _ -> mode shr (8 - i) and 1 != 0 }.toSet()
    }
}
