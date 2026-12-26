package com.droidexplorer.feature.files

import java.io.File
import java.security.MessageDigest

/**
 * The internal command line: a small set of file commands, not a system shell. It cannot run programs, never overwrites,
 * never deletes, and refuses to write into protected system folders.
 */
class TerminalSession(
    start: String,
    private val tags: TagStore? = null,
    private val rules: AutomationStore? = null,
    private val bin: com.droidexplorer.storage.api.RecycleBin? = null,
    /** Opens a file with the app Android picks; null in places that cannot (the `open` command then says so). */
    private val opener: ((String) -> Unit)? = null,
) {
    var cwd: String = File(start).path; private set
    val history = ArrayList<String>()

    companion object {
        val COMMANDS = listOf("base64", "basename", "cat", "cal", "calc", "cd", "clear", "cmp", "comm", "cp", "cut", "date", "df", "diff", "dirname", "du", "echo", "expand", "file", "find", "fold", "free", "grep", "hash", "head", "help", "hexdump", "history", "join", "ls", "mkdir", "mv", "nl", "nproc", "open", "paste", "pwd", "realpath", "rev", "rm", "rule", "sed", "seq", "size", "sort", "split", "strings", "tag", "stat", "tags", "tac", "tail", "topdf", "touch", "tr", "tree", "uniq", "unzip", "untag", "uptime", "wc", "which", "zip")
        const val MAX_FIND = 200
        const val MAX_GREP = 100
        const val MAX_CAT = 200
        private const val MAX_TEXT_BYTES = 2L * 1024 * 1024
        private val HELP = mapOf(
            "cd" to "cd <folder>  –  go to a folder (.. goes up)",
            "ls" to "ls [-l] [-t] [-S] [-r] [-d] [folder]  –  list a folder; -d shows only folders, -l adds size and date, -t newest first, -S biggest first, -r reverses",
            "pwd" to "pwd  –  show the current folder",
            "find" to "find <text|*> [folder] [-size +10m|-1k] [-days N] [-type f|d] [-empty]  –  names containing the text (* = any), in the folder and below, optionally only bigger/smaller, changed in the last N days, files or folders, only empty ones with -empty (at most $MAX_FIND)",
            "cp" to "cp <from> <to>  –  copy a file or folder; never overwrites",
            "mv" to "mv <from> <to>  –  move or rename; never overwrites",
            "grep" to "grep [-c] [-l] [-s] [-v] <text> [folder]  –  lines containing the text in text files, in the folder and below (at most $MAX_GREP); -c counts per file, -l lists file names only, -s matches letter case, -v shows the lines without the text",
            "du" to "du [-s] [folder]  –  the biggest items directly inside a folder; -s gives one total instead",
            "cat" to "cat [-n] <file>  –  the first $MAX_CAT lines of a text file; -n numbers them",
            "head" to "head [-n N] <file>  –  the first N lines of a text file (10 by default)",
            "tail" to "tail [-n N] <file>  –  the last N lines of a text file (10 by default); tail -n +N starts from line N",
            "hexdump" to "hexdump [-n BYTES] <file>  –  the bytes of any file in hex and text (the first 256 bytes by default, at most 4096)",
            "basename" to "basename <path>  –  the last part of a path",
            "dirname" to "dirname <path>  –  a path without its last part",
            "date" to "date [+format]  –  today's date and time; a format such as +%F %T uses %Y %m %d %H %M %S %F %T %A %a %B %b %y",
            "fold" to "fold [-w N] <file>  –  wrap long lines of a text file at N characters (80 by default)",
            "cmp" to "cmp <file1> <file2>  –  say whether two files are identical, or where they first differ",
            "paste" to "paste <file1> <file2>  –  join the lines of two text files side by side, separated by a tab",
            "seq" to "seq <last>  or  seq <first> <last>  –  print a range of numbers (at most 1000)",
            "realpath" to "realpath <path>  –  the full path of a file or folder",
            "expand" to "expand [-t N] <file>  –  show a text file with tabs turned into spaces (8 by default)",
            "tr" to "tr <from> <to> <file>  –  show a text file with each character in <from> replaced by the same-place character in <to>",
            "which" to "which <command>  –  tell whether a command exists and what it does",
            "sed" to "sed s/old/new/[g] <file>  –  show a text file with text replaced (the file itself is not changed)",
            "strings" to "strings [-n N] <file>  –  readable text inside any file, such as a program or a picture (runs of at least N characters, 4 by default)",
            "calc" to "calc <sum>  –  a quick calculation, e.g. calc 2+3*4 (numbers, + - * / and brackets)",
            "comm" to "comm <file1> <file2>  –  the lines that appear in both text files",
            "nproc" to "nproc  –  how many processor cores the phone has",
            "cal" to "cal [month year]  –  a calendar of the month (this month by default)",
            "base64" to "base64 [-d] <file>  –  show a file (up to 1 MB) as base64 text; -d decodes a base64 text file",
            "tac" to "tac <file>  –  the lines of a text file, last first",
            "nl" to "nl <file>  –  the lines of a text file with numbers",
            "split" to "split <file> <size>  –  cut a file into parts of that size (for example 10m, 500k) named file.001, file.002 …",
            "join" to "join <file.001>  –  put the parts file.001, file.002 … back together into file",
            "topdf" to "topdf <out.pdf> <picture>...  –  a new PDF with one picture per page; never overwrites",
            "cut" to "cut -d <char> -f <N[,M…]> <file>  –  chosen columns of every line, split at a character (a comma, for example); columns count from 1",
            "rev" to "rev <file>  –  every line written backwards",
            "free" to "free  –  total, used and available memory of the device",
            "uptime" to "uptime  –  how long the device has been running",
            "open" to "open <file>  –  open a file with the app Android chooses for it (the same as tapping it)",
            "wc" to "wc [-l] [-w] [-c] [-L] <file>...  –  lines, words and bytes (-L: the longest line) of text files (just the ones you ask for with the options; a total for several files)",
            "stat" to "stat <path>  –  type, size, modified date and rights of one item",
            "df" to "df  –  total, used and free space of the storage that holds the current folder",
            "diff" to "diff <file1> <file2>  –  lines that differ between two text files (at most $MAX_CAT)",
            "tree" to "tree [-L depth] [folder]  –  folders and files below a folder, two levels deep unless -L says 1 to 6 (at most $MAX_FIND lines)",
            "rm" to "rm <item>...  –  moves files or folders to the recycle bin (restorable); the terminal never deletes for good",
            "touch" to "touch <name>  –  new empty file; never overwrites",
            "mkdir" to "mkdir [-p] <name>...  –  new folders (several at once; missing parent folders are created as well)",
            "hash" to "hash [md5|sha1|sha256] <file>  –  checksum (sha256 by default)",
            "size" to "size <path>  –  total size of a file or folder",
            "tag" to "tag <path> <label>  –  put a label on an item",
            "untag" to "untag <path> <label>  –  take a label off",
            "tags" to "tags [label]  –  all labels, or the items with a label",
            "rule" to "rule list | rule run <name>  –  automation rules",
            "sort" to "sort [-r] [-n] [-u] <file>  –  the lines of a text file in order; -r reverses, -n sorts by number, -u drops repeated lines",
            "uniq" to "uniq [-c] [-d] <file>  –  removes repeated lines that follow each other; -c counts them, -d shows only the repeated ones",
            "zip" to "zip <archive.zip> <item>...  –  put files and folders into a new ZIP; never overwrites",
            "unzip" to "unzip <archive> [folder]  –  extract an archive (zip, 7z, rar, tar, iso) into a folder (a folder named after it by default)",
            "file" to "file <path>  –  what kind of file it is, judged by its content",
            "help" to "help [command]  –  list the commands, or explain one",
            "echo" to "echo <text> [> <new file>]  –  print text, or write it into a new file (never overwrites)",
            "history" to "history  –  earlier commands; !! runs the last one again and !N runs number N",
            "clear" to "clear  –  clear the screen",
        )
    }

    /** Splits a line into words; "double quotes" keep spaces together. */
    fun split(line: String): List<String> {
        val out = ArrayList<String>(); val cur = StringBuilder(); var q = false; var has = false
        for (ch in line) when {
            ch == '"' -> { q = !q; has = true }
            ch.isWhitespace() && !q -> if (has || cur.isNotEmpty()) { out.add(cur.toString()); cur.clear(); has = false }
            else -> cur.append(ch)
        }
        if (has || cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    private fun resolve(p: String): File {
        val f = if (p.startsWith("/")) File(p) else File(cwd, p)
        return File(f.toPath().normalize().toString())
    }
    private fun protectedPath(f: File) = SystemLocations.isSystemPath(f.path)
    private fun wcLine(show: Set<Char>, l: Int, w: Int, c: Long, longest: Int = 0) =
        listOfNotNull(if ('l' in show) "$l lines" else null, if ('w' in show) "$w words" else null, if ('c' in show) "$c bytes" else null, if ('L' in show) "$longest longest" else null).joinToString("  ")

    private fun err(t: String) = listOf("error: $t")
    /** A NUL byte in the first 4 KB means binary. */
    private fun looksBinary(f: File): Boolean = try { f.inputStream().use { i -> val b = ByteArray(4096); val n = i.read(b); (0 until maxOf(n, 0)).any { b[it] == 0.toByte() } } } catch (e: Exception) { true }

    /** Runs one line and returns what to print. `clear` returns an empty list and the screen should be cleared by the caller. */
    fun exec(typed: String): List<String> {
        val line = if (typed.trim().startsWith("!")) {
            val ref = typed.trim().drop(1)
            val found = if (ref == "!") history.lastOrNull() else ref.toIntOrNull()?.let { history.getOrNull(it - 1) }
            found ?: return err("no such command in the history: ${typed.trim()}")
        } else typed
        val words = split(line.trim()); if (words.isEmpty()) return emptyList()
        if (history.lastOrNull() != line.trim()) history.add(line.trim())
        val cmd = words[0].lowercase(); val a = words.drop(1)
        return try { run(cmd, a) } catch (e: Exception) { err(e.message ?: e.javaClass.simpleName) }
    }

    private fun run(cmd: String, a: List<String>): List<String> {
      return when (cmd) {
        "help" -> if (a.isEmpty()) listOf("Commands: " + COMMANDS.joinToString(" "), "help <command> explains one. This is not a full shell: it cannot run programs or delete.") else listOf(HELP[a[0].lowercase()] ?: "no such command: ${a[0]}")
        "pwd" -> listOf(cwd)
        "echo" -> {
            val at = a.indexOf(">")
            if (at < 0) listOf(a.joinToString(" "))
            else {
                val t = resolve(a.getOrNull(at + 1) ?: return err("usage: echo <text> > <new file>"))
                when {
                    a.size > at + 2 -> err("only one file name after >")
                    protectedPath(t) -> err("protected folder")
                    t.exists() -> err("already exists (the terminal never overwrites)")
                    t.parentFile?.isDirectory != true -> err("no such folder: ${t.parent}")
                    else -> { t.writeText(a.take(at).joinToString(" ") + "\n"); listOf("wrote ${t.path}") }
                }
            }
        }
        "history" -> history.mapIndexed { i, h -> "${i + 1}  $h" }
        "clear" -> emptyList()
        "cd" -> {
            val t = resolve(a.firstOrNull() ?: cwd)
            if (!t.isDirectory) err("not a folder: ${t.path}") else { cwd = t.path; listOf(cwd) }
        }
        "ls" -> {
            val long = a.contains("-l"); val target = resolve(a.firstOrNull { !it.startsWith("-") } ?: cwd)
            val list = target.listFiles() ?: return err("cannot read ${target.path}")
            val byName = compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })
            val order = when {
                a.contains("-t") -> compareBy<File>({ !it.isDirectory }, { -it.lastModified() }).then(byName)
                a.contains("-S") -> compareBy<File>({ !it.isDirectory }, { -it.length() }).then(byName)
                else -> byName
            }
            list.filter { !a.contains("-d") || it.isDirectory }.sortedWith(if (a.contains("-r")) order.reversed() else order).map { f ->
                val n = f.name + if (f.isDirectory) "/" else ""
                if (long) "%10s  %s  %s".format(if (f.isDirectory) "<dir>" else formatBytes(f.length()), java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(f.lastModified())), n) else n
            }.ifEmpty { listOf("(empty)") }
        }
        "find" -> {
            val pos = ArrayList<String>(); var minSize = -1L; var maxSize = Long.MAX_VALUE; var days = -1; var type = ' '; var empty = false
            var k = 0
            while (k < a.size) {
                when (a[k]) {
                    "-size" -> {
                        val m = Regex("([+-])(\\d+)([kmg]?)", RegexOption.IGNORE_CASE).matchEntire(a.getOrNull(k + 1) ?: "") ?: return err("-size needs +10m (bigger) or -10m (smaller)")
                        val unit = when (m.groupValues[3].lowercase()) { "k" -> 1024L; "m" -> 1024L * 1024; "g" -> 1024L * 1024 * 1024; else -> 1L }
                        val bytes = m.groupValues[2].toLong() * unit
                        if (m.groupValues[1] == "+") minSize = bytes else maxSize = bytes
                        k += 2
                    }
                    "-empty" -> { empty = true; k++ }
                    "-days" -> { days = a.getOrNull(k + 1)?.toIntOrNull()?.takeIf { it >= 0 } ?: return err("-days needs a number"); k += 2 }
                    "-type" -> { type = a.getOrNull(k + 1)?.singleOrNull()?.takeIf { it == 'f' || it == 'd' } ?: return err("-type needs f (files) or d (folders)"); k += 2 }
                    else -> { pos.add(a[k]); k++ }
                }
            }
            val text = pos.firstOrNull() ?: return err("usage: find <text|*> [folder] [-size +10m] [-days N] [-type f|d] [-empty]")
            val root = resolve(pos.getOrNull(1) ?: cwd)
            if (!root.isDirectory) return err("not a folder: ${root.path}")
            val since = if (days >= 0) System.currentTimeMillis() - days * 86_400_000L else Long.MIN_VALUE
            val hits = ArrayList<String>(); val queue = ArrayDeque(listOf(root))
            while (queue.isNotEmpty() && hits.size < MAX_FIND) {
                val d = queue.removeFirst()
                for (c in d.listFiles().orEmpty()) {
                    val ok = (text == "*" || c.name.contains(text, ignoreCase = true)) &&
                        (type == ' ' || (type == 'd') == c.isDirectory) &&
                        c.lastModified() >= since &&
                        (!empty || (if (c.isDirectory) c.list().isNullOrEmpty() else c.length() == 0L)) &&
                        (c.isDirectory && minSize < 0 && maxSize == Long.MAX_VALUE || !c.isDirectory && c.length() >= maxOf(minSize, 0) && c.length() <= maxSize)
                    if (ok) hits.add(c.path)
                    if (c.isDirectory && !java.nio.file.Files.isSymbolicLink(c.toPath())) queue.addLast(c)
                    if (hits.size >= MAX_FIND) break
                }
            }
            hits.ifEmpty { listOf("(nothing found)") } + if (hits.size >= MAX_FIND) listOf("… stopped at $MAX_FIND results") else emptyList()
        }
        "grep" -> {
            val flags = a.takeWhile { it.length == 2 && it[0] == '-' }.map { it[1] }.toSet()
            if (flags.any { it !in "clsv" }) return err("grep options: -c (count per file), -l (file names only), -s (match case), -v (lines without the text)")
            val rest = a.drop(a.takeWhile { it.length == 2 && it[0] == '-' }.size)
            val text = rest.firstOrNull() ?: return err("usage: grep [-c] [-l] [-s] [-v] <text> [folder]")
            val root = resolve(rest.getOrNull(1) ?: cwd)
            if (!root.exists()) return err("not found: ${root.path}")
            val ignore = 's' !in flags
            val hits = ArrayList<String>()
            val files = if (root.isFile) sequenceOf(root) else root.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }.filter { it.isFile }
            for (f in files) {
                if (hits.size >= MAX_GREP) break
                if (f.length() > MAX_TEXT_BYTES || f.length() == 0L || looksBinary(f)) continue
                var n = 0; var count = 0
                try {
                    f.bufferedReader().useLines { lines ->
                        for (l in lines) {
                            n++
                            if (l.contains(text, ignoreCase = ignore) == ('v' in flags)) continue
                            count++
                            if ('c' in flags || 'l' in flags) { if ('l' in flags) break else continue }
                            hits.add("${f.path}:$n: ${l.trim().take(160)}"); if (hits.size >= MAX_GREP) break
                        }
                    }
                } catch (e: Exception) { /* unreadable file: skip */ }
                if (count > 0) { if ('l' in flags) hits.add(f.path) else if ('c' in flags) hits.add("${f.path}: $count") }
            }
            hits.ifEmpty { listOf("(nothing found)") } + if (hits.size >= MAX_GREP) listOf("… stopped at $MAX_GREP results") else emptyList()
        }
        "du" -> {
            val summary = a.contains("-s")
            val t = resolve(a.firstOrNull { it != "-s" } ?: cwd)
            if (summary) {
                if (!t.exists()) return err("not found: ${t.path}")
                val total = if (t.isDirectory) t.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }.filter { it.isFile }.sumOf { it.length() } else t.length()
                return listOf("%10s  %s".format(formatBytes(total), t.name.ifEmpty { t.path }))
            }
            if (!t.isDirectory) return err("not a folder: ${t.path}")
            val rows = (t.listFiles() ?: return err("cannot read ${t.path}")).map { c ->
                val bytes = if (c.isDirectory && !java.nio.file.Files.isSymbolicLink(c.toPath())) c.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }.filter { it.isFile }.sumOf { it.length() } else c.length()
                c to bytes
            }.sortedByDescending { it.second }.take(15)
            rows.map { (c, b) -> "%10s  %s".format(formatBytes(b), c.name + if (c.isDirectory) "/" else "") }.ifEmpty { listOf("(empty)") }
        }
        "cat" -> {
            val numbered = a.contains("-n")
            val f = resolve(a.firstOrNull { it != "-n" } ?: return err("usage: cat [-n] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val lines = f.bufferedReader().useLines { it.take(MAX_CAT + 1).toList() }
            lines.take(MAX_CAT).let { l -> if (numbered) l.mapIndexed { i, x -> "%6d  %s".format(i + 1, x) } else l } + if (lines.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "head", "tail" -> {
            var n = 10; var rest = a; var from = 0
            if (cmd == "tail" && rest.size >= 2 && rest[0] == "-n" && rest[1].startsWith("+")) { from = rest[1].drop(1).toIntOrNull()?.takeIf { it >= 1 } ?: return err("-n +N needs a line number from 1"); rest = rest.drop(2) }
            else if (rest.size >= 2 && rest[0] == "-n") { n = rest[1].toIntOrNull()?.takeIf { it in 1..MAX_CAT } ?: return err("-n needs a number from 1 to $MAX_CAT"); rest = rest.drop(2) }
            val f = resolve(rest.firstOrNull() ?: return err("usage: $cmd [-n N] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            if (cmd == "head") f.bufferedReader().useLines { it.take(n).toList() } else if (from > 0) f.readLines().drop(from - 1).take(MAX_CAT) else f.readLines().takeLast(n)
        }
        "hexdump" -> {
            var n = 256; var rest = a
            if (rest.size >= 2 && rest[0] == "-n") { n = rest[1].toIntOrNull()?.takeIf { it in 1..4096 } ?: return err("-n needs a number from 1 to 4096"); rest = rest.drop(2) }
            val f = resolve(rest.firstOrNull() ?: return err("usage: hexdump [-n BYTES] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            val buf = ByteArray(n)
            val got = f.inputStream().use { it.read(buf).coerceAtLeast(0) }
            if (got == 0) listOf("(empty)") else HexDump.format(buf.copyOf(got))
        }
        "basename" -> listOf(File(a.firstOrNull() ?: return err("usage: basename <path>")).name)
        "dirname" -> listOf(File(a.firstOrNull() ?: return err("usage: dirname <path>")).parent ?: ".")
        "date" -> {
            val now = java.util.Date()
            val fmt = a.firstOrNull()?.takeIf { it.startsWith("+") }
            if (fmt == null) listOf(java.text.SimpleDateFormat("EEE yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(now))
            else {
                val map = mapOf('Y' to "yyyy", 'm' to "MM", 'd' to "dd", 'H' to "HH", 'M' to "mm", 'S' to "ss", 'F' to "yyyy-MM-dd", 'T' to "HH:mm:ss", 'A' to "EEEE", 'a' to "EEE", 'B' to "MMMM", 'b' to "MMM", 'y' to "yy")
                val sb = StringBuilder(); val lit = StringBuilder(); var i = 1
                fun flushLit() { if (lit.isNotEmpty()) { sb.append('\'').append(lit.toString().replace("'", "''")).append('\''); lit.setLength(0) } }
                while (i < fmt.length) {
                    val c = fmt[i]
                    if (c == '%' && i + 1 < fmt.length) {
                        val k = fmt[i + 1]
                        if (k == '%') lit.append('%') else { flushLit(); sb.append(map[k] ?: return err("date: unknown %$k")) }
                        i += 2
                    } else { lit.append(c); i++ }
                }
                flushLit()
                listOf(java.text.SimpleDateFormat(sb.toString(), java.util.Locale.US).format(now))
            }
        }
        "tac", "nl" -> {
            val f = resolve(a.firstOrNull() ?: return err("usage: $cmd <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val lines = f.readLines()
            val shown = if (cmd == "tac") lines.reversed() else lines.mapIndexed { i, l -> "%6d  %s".format(i + 1, l) }
            shown.take(MAX_CAT) + if (shown.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "split" -> {
            if (a.size < 2) return err("usage: split <file> <size>")
            val m = Regex("(\\d+)([kmg]?)", RegexOption.IGNORE_CASE).matchEntire(a[1]) ?: return err("size looks like 500k, 10m or 1g")
            val unit = when (m.groupValues[2].lowercase()) { "k" -> 1024L; "m" -> 1024L * 1024; "g" -> 1024L * 1024 * 1024; else -> 1L }
            try { FileSplitter.split(resolve(a[0]), m.groupValues[1].toLong() * unit).let { listOf("${it.size} parts: ${it.first().name} … ${it.last().name}") } }
            catch (e: IllegalArgumentException) { err(e.message ?: "cannot split") }
        }
        "join" -> try { listOf("created ${FileSplitter.join(resolve(a.firstOrNull() ?: return err("usage: join <file.001>"))).name}") } catch (e: IllegalArgumentException) { err(e.message ?: "cannot join") }
        "topdf" -> {
            if (a.size < 2) return err("usage: topdf <out.pdf> <picture>...")
            try { ImagesToPdf.create(a.drop(1).map { resolve(it) }, resolve(a[0])).let { listOf("$it pages written to ${a[0]}") } }
            catch (e: IllegalArgumentException) { err(e.message ?: "cannot create the PDF") }
        }
        "cut" -> {
            val di = a.indexOf("-d"); val fi = a.indexOf("-f")
            val delim = a.getOrNull(di + 1)?.takeIf { di >= 0 && it.length == 1 } ?: return err("usage: cut -d <char> -f <N[,M…]> <file>")
            val cols = a.getOrNull(fi + 1)?.takeIf { fi >= 0 }?.split(',')?.map { it.toIntOrNull()?.takeIf { n -> n >= 1 } ?: return err("-f needs column numbers from 1, like 1,3") } ?: return err("usage: cut -d <char> -f <N[,M…]> <file>")
            val name = a.filterIndexed { i, _ -> i != di && i != di + 1 && i != fi && i != fi + 1 }.firstOrNull() ?: return err("usage: cut -d <char> -f <N[,M…]> <file>")
            val f = resolve(name)
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val rows = f.readLines().map { line -> val parts = line.split(delim[0]); cols.mapNotNull { parts.getOrNull(it - 1) }.joinToString(delim.toString()) }
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "fold" -> {
            var width = 80
            val rest = a.toMutableList()
            if (rest.firstOrNull() == "-w") {
                rest.removeAt(0)
                width = rest.firstOrNull()?.toIntOrNull()?.takeIf { it > 0 } ?: return err("usage: fold [-w N] <file>")
                rest.removeAt(0)
            }
            val f = resolve(rest.firstOrNull() ?: return err("usage: fold [-w N] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val rows = f.readLines().flatMap { l -> if (l.isEmpty()) listOf("") else l.chunked(width) }
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "cmp" -> {
            if (a.size != 2) return err("usage: cmp <file1> <file2>")
            val f1 = resolve(a[0]); val f2 = resolve(a[1])
            if (!f1.isFile) return err("not a file: ${f1.path}")
            if (!f2.isFile) return err("not a file: ${f2.path}")
            var at = -1L
            f1.inputStream().buffered().use { x -> f2.inputStream().buffered().use { y ->
                var i = 0L
                while (true) {
                    val p = x.read(); val q = y.read()
                    if (p != q) { at = i; break }
                    if (p < 0) break
                    i++
                }
            } }
            listOf(if (at < 0) "identical" else "differ at byte ${at + 1}")
        }
        "paste" -> {
            if (a.size != 2) return err("usage: paste <file1> <file2>")
            val fs = a.map { resolve(it) }
            fs.forEach { if (!it.isFile) return err("not a file: ${it.path}") }
            if (fs.any { it.length() > MAX_TEXT_BYTES || looksBinary(it) }) return err("not a text file")
            val l1 = fs[0].readLines(); val l2 = fs[1].readLines()
            val rows = (0 until maxOf(l1.size, l2.size)).map { (l1.getOrNull(it) ?: "") + "\t" + (l2.getOrNull(it) ?: "") }
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "seq" -> {
            val n = a.map { it.toLongOrNull() ?: return err("usage: seq <last>  or  seq <first> <last>") }
            if (n.isEmpty() || n.size > 2) return err("usage: seq <last>  or  seq <first> <last>")
            val first = if (n.size == 2) n[0] else 1L
            val last = n.last()
            if (last < first) emptyList()
            else if (last - first >= 1000) err("too many numbers (at most 1000)")
            else (first..last).map { it.toString() }
        }
        "realpath" -> {
            val p = a.firstOrNull() ?: return err("usage: realpath <path>")
            val f = resolve(p)
            if (!f.exists()) return err("no such file or folder: ${f.path}")
            listOf(f.canonicalPath)
        }
        "expand" -> {
            var w = 8
            val rest = a.toMutableList()
            if (rest.firstOrNull() == "-t") {
                rest.removeAt(0)
                w = rest.firstOrNull()?.toIntOrNull()?.takeIf { it in 1..32 } ?: return err("usage: expand [-t N] <file>")
                rest.removeAt(0)
            }
            val f = resolve(rest.firstOrNull() ?: return err("usage: expand [-t N] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val rows = f.readLines().map { l ->
                val sb = StringBuilder()
                for (c in l) if (c == '\t') repeat(w - sb.length % w) { sb.append(' ') } else sb.append(c)
                sb.toString()
            }
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "tr" -> {
            if (a.size != 3) return err("usage: tr <from> <to> <file>")
            val from = a[0]; val to = a[1]
            if (from.isEmpty() || from.length != to.length) return err("<from> and <to> must have the same length")
            val f = resolve(a[2])
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val rows = f.readLines().map { l -> l.map { c -> from.indexOf(c).let { i -> if (i >= 0) to[i] else c } }.joinToString("") }
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "which" -> {
            val c = a.firstOrNull() ?: return err("usage: which <command>")
            val h = HELP[c] ?: return err("$c: no such command")
            listOf("$c: built-in", h)
        }
        "sed" -> {
            if (a.size != 2) return err("usage: sed s/old/new/[g] <file>")
            val m = Regex("^s/([^/]+)/([^/]*)/(g?)$").matchEntire(a[0]) ?: return err("usage: sed s/old/new/[g] <file>")
            val (old, new, g) = m.destructured
            val f = resolve(a[1])
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val rows = f.readLines().map { l -> if (g == "g") l.replace(old, new) else l.replaceFirst(old, new) }
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "strings" -> {
            var min = 4
            val rest = a.toMutableList()
            if (rest.firstOrNull() == "-n") {
                rest.removeAt(0)
                min = rest.firstOrNull()?.toIntOrNull()?.takeIf { it in 1..100 } ?: return err("usage: strings [-n N] <file>")
                rest.removeAt(0)
            }
            val f = resolve(rest.firstOrNull() ?: return err("usage: strings [-n N] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            val out = ArrayList<String>()
            val cur = StringBuilder()
            fun flush() { if (cur.length >= min) out.add(cur.toString()); cur.setLength(0) }
            f.inputStream().buffered().use { s ->
                var n = 0L
                while (out.size <= MAX_CAT && n < 16L * 1024 * 1024) {
                    val b = s.read(); if (b < 0) break
                    n++
                    if (b in 32..126) cur.append(b.toChar()) else flush()
                }
                flush()
            }
            out.take(MAX_CAT) + if (out.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "calc" -> {
            val src = a.joinToString("").replace(" ", "")
            if (src.isEmpty()) return err("usage: calc <sum>")
            val v = try { Calc(src).run() } catch (e: IllegalArgumentException) { return err(e.message ?: "bad sum") }
            listOf(if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else v.toString())
        }
        "comm" -> {
            if (a.size != 2) return err("usage: comm <file1> <file2>")
            val fs = a.map { resolve(it) }
            fs.forEach { if (!it.isFile) return err("not a file: ${it.path}") }
            if (fs.any { it.length() > MAX_TEXT_BYTES || looksBinary(it) }) return err("not a text file")
            val other = fs[1].readLines().toHashSet()
            val rows = fs[0].readLines().filter { it in other }.distinct()
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "nproc" -> listOf(Runtime.getRuntime().availableProcessors().toString())
        "cal" -> {
            val today = java.time.LocalDate.now()
            val (m, y) = when (a.size) {
                0 -> today.monthValue to today.year
                2 -> (a[0].toIntOrNull()?.takeIf { it in 1..12 } ?: return err("usage: cal [month year]")) to (a[1].toIntOrNull()?.takeIf { it in 1..9999 } ?: return err("usage: cal [month year]"))
                else -> return err("usage: cal [month year]")
            }
            val first = java.time.LocalDate.of(y, m, 1)
            val title = first.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) + " " + y
            val rows = ArrayList<String>()
            rows.add(title.padStart((20 + title.length) / 2))
            rows.add("Mo Tu We Th Fr Sa Su")
            val sb = StringBuilder("   ".repeat(first.dayOfWeek.value - 1))
            for (d in 1..first.lengthOfMonth()) {
                sb.append(d.toString().padStart(2))
                if ((first.dayOfWeek.value - 1 + d) % 7 == 0) { rows.add(sb.toString().trimEnd()); sb.setLength(0) } else sb.append(' ')
            }
            if (sb.isNotBlank()) rows.add(sb.toString().trimEnd())
            rows
        }
        "base64" -> {
            val dec = a.contains("-d")
            val f = resolve(a.firstOrNull { !it.startsWith("-") } ?: return err("usage: base64 [-d] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > 1024 * 1024) return err("the file is too big (1 MB at most)")
            if (dec) {
                val bytes = try { java.util.Base64.getDecoder().decode(f.readText().filter { !it.isWhitespace() }) } catch (e: IllegalArgumentException) { return err("not valid base64") }
                if (looksBinaryBytes(bytes)) return err("the decoded data is not text")
                bytes.toString(Charsets.UTF_8).lines().take(MAX_CAT)
            } else {
                java.util.Base64.getEncoder().encodeToString(f.readBytes()).chunked(76).take(MAX_CAT)
            }
        }
        "rev" -> {
            val f = resolve(a.firstOrNull() ?: return err("usage: rev <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val rows = f.readLines().map { it.reversed() }
            rows.take(MAX_CAT) + if (rows.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "free" -> SysInfo.readMemory() ?: err("memory information is not available here")
        "uptime" -> listOf(SysInfo.readUptime() ?: return err("uptime is not available here"))
        "open" -> {
            val go = opener ?: return err("open is not available here")
            val f = resolve(a.firstOrNull() ?: return err("usage: open <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            go(f.path); listOf("opening ${f.name}")
        }
        "wc" -> {
            val flags = a.filter { it.length == 2 && it[0] == '-' }.map { it[1] }.toSet()
            if (flags.any { it !in "lwcL" }) return err("wc options: -l (lines), -w (words), -c (bytes), -L (longest line)")
            val names = a.filter { !(it.length == 2 && it[0] == '-') }
            if (names.isEmpty()) return err("usage: wc [-l] [-w] [-c] [-L] <file>...")
            val show = if (flags.isEmpty()) setOf('l', 'w', 'c') else flags
            val rows = ArrayList<String>(); var tl = 0; var tw = 0; var tc = 0L; var tm = 0
            for (n in names) {
                val f = resolve(n)
                if (!f.isFile) return err("not a file: ${f.path}")
                if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
                val text = f.readText()
                val l = text.count { it == '\n' }; val w = text.split(Regex("\\s+")).count { it.isNotEmpty() }
                val m = text.lines().maxOfOrNull { it.length } ?: 0
                tl += l; tw += w; tc += f.length(); tm = maxOf(tm, m)
                rows.add(wcLine(show, l, w, f.length(), m) + if (names.size > 1) "  ${f.name}" else "")
            }
            if (names.size > 1) rows.add(wcLine(show, tl, tw, tc, tm) + "  total")
            rows
        }
        "df" -> {
            val f = resolve(cwd)
            val total = f.totalSpace; val free = f.usableSpace
            listOf("total: ${formatBytes(total)}", "used:  ${formatBytes(total - free)}", "free:  ${formatBytes(free)}")
        }
        "diff" -> {
            if (a.size != 2) return err("usage: diff <file1> <file2>")
            val (x, y) = a.map { resolve(it) }
            for (f in listOf(x, y)) {
                if (!f.isFile) return err("not a file: ${f.path}")
                if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file: ${f.name}")
            }
            val lx = x.readLines(); val ly = y.readLines()
            val out = ArrayList<String>()
            for (i in 0 until maxOf(lx.size, ly.size)) {
                val p = lx.getOrNull(i); val q = ly.getOrNull(i)
                if (p != q) { p?.let { out.add("${i + 1}< $it") }; q?.let { out.add("${i + 1}> $it") } }
            }
            if (out.isEmpty()) listOf("(the files are the same)")
            else out.take(MAX_CAT) + if (out.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "stat" -> {
            val t = resolve(a.firstOrNull() ?: return err("usage: stat <path>"))
            if (!t.exists()) return err("not found: ${t.path}")
            val link = java.nio.file.Files.isSymbolicLink(t.toPath())
            listOf(
                "path:     ${t.path}",
                "type:     " + if (link) "link" else if (t.isDirectory) "folder" else "file",
                "size:     " + if (t.isFile) "${formatBytes(t.length())} (${t.length()} bytes)" else "-",
                "modified: " + java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(t.lastModified())),
                "rights:   " + (if (t.canRead()) "r" else "-") + (if (t.canWrite()) "w" else "-") + (if (t.canExecute()) "x" else "-"),
            )
        }
        "tree" -> {
            var maxDepth = 2; var rest = a
            if (rest.size >= 2 && rest[0] == "-L") { maxDepth = rest[1].toIntOrNull()?.takeIf { it in 1..6 } ?: return err("-L needs a depth from 1 to 6"); rest = rest.drop(2) }
            val t = resolve(rest.firstOrNull() ?: cwd)
            if (!t.isDirectory) return err("not a folder: ${t.path}")
            val out = ArrayList<String>()
            fun walk(d: File, depth: Int) {
                val kids = (d.listFiles() ?: return).sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                for (k in kids) {
                    if (out.size > MAX_FIND) return
                    out.add("  ".repeat(depth) + k.name + if (k.isDirectory) "/" else "")
                    if (k.isDirectory && depth < maxDepth - 1 && !java.nio.file.Files.isSymbolicLink(k.toPath())) walk(k, depth + 1)
                }
            }
            walk(t, 0)
            out.take(MAX_FIND) + if (out.size > MAX_FIND) listOf("… only the first $MAX_FIND lines are shown") else emptyList()
        }
        "rm" -> {
            if (a.isEmpty()) return err("usage: rm <item>...")
            val b = bin ?: return err("no recycle bin here, so nothing was removed")
            val items = a.filter { !it.startsWith("-") }.map { resolve(it) }
            when {
                items.any { !it.exists() } -> err("not found: ${items.first { !it.exists() }.path}")
                items.any { protectedPath(it) } -> err("protected folder: ${items.first { protectedPath(it) }.path}")
                items.any { it.path == cwd || File(cwd).path.startsWith(it.path + File.separator) } -> err("that would remove the folder you are in")
                items.any { !b.supports(it.path) } -> err("cannot move to the recycle bin: ${items.first { !b.supports(it.path) }.path}")
                else -> {
                    var moved = 0
                    val out = ArrayList<String>()
                    for (f in items) try { b.moveToBin(f.path); moved++ } catch (e: com.droidexplorer.storage.api.StorageException) { out += "failed: ${f.name}" }
                    listOf("moved $moved item(s) to the recycle bin") + out
                }
            }
        }
        "touch" -> {
            val t = resolve(a.firstOrNull() ?: return err("usage: touch <name>"))
            when {
                protectedPath(t) -> err("protected folder")
                t.exists() -> err("already exists")
                t.parentFile?.isDirectory != true -> err("no such folder: ${t.parent}")
                t.createNewFile() -> listOf("created ${t.path}")
                else -> err("could not create it")
            }
        }
        "mkdir" -> {
            val names = a.filter { it != "-p" }
            if (names.isEmpty()) return err("usage: mkdir [-p] <name>...")
            val out = ArrayList<String>()
            for (n in names) {
                val t = resolve(n)
                when {
                    protectedPath(t) -> return out + err("protected folder")
                    t.exists() -> return out + err("already exists: ${t.path}")
                    t.mkdirs() -> out.add("created ${t.path}")
                    else -> return out + err("could not create ${t.path}")
                }
            }
            out
        }
        "cp", "mv" -> {
            if (a.size != 2) return err("usage: $cmd <from> <to>")
            val src = resolve(a[0]); var dst = resolve(a[1])
            if (!src.exists()) return err("not found: ${src.path}")
            if (dst.isDirectory) dst = File(dst, src.name)
            when {
                protectedPath(dst) || (cmd == "mv" && protectedPath(src)) -> err("protected folder")
                dst.exists() -> err("already exists: ${dst.path} (nothing is overwritten)")
                src.isDirectory && dst.canonicalPath.startsWith(src.canonicalPath + File.separator) -> err("cannot put a folder inside itself")
                cmd == "cp" -> { if (src.isDirectory) check(src.copyRecursively(dst)) { "copy failed" } else src.copyTo(dst); listOf("copied to ${dst.path}") }
                else -> {
                    dst.parentFile?.mkdirs()
                    if (src.renameTo(dst)) { tags?.moved(src.path, dst.path); listOf("moved to ${dst.path}") }
                    else if (src.isFile) { src.copyTo(dst); check(dst.length() == src.length()) { "copy failed" }; check(src.delete()) { "copied, but the original could not be removed" }; tags?.moved(src.path, dst.path); listOf("moved to ${dst.path}") }
                    else err("cannot move a folder to another storage; use cp")
                }
            }
        }
        "sort" -> {
            val rev = a.contains("-r"); val num = a.contains("-n")
            val f = resolve(a.firstOrNull { !it.startsWith("-") } ?: return err("usage: sort [-r] [-n] [-u] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val lines = f.readLines()
            var sorted = if (num) lines.sortedBy { it.trim().takeWhile { c -> c.isDigit() || c == '.' || c == '-' }.toDoubleOrNull() ?: Double.MAX_VALUE } else lines.sortedBy { it.lowercase() }
            if (a.contains("-u")) sorted = sorted.distinct()
            if (rev) sorted = sorted.reversed()
            sorted.take(MAX_CAT) + if (sorted.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "uniq" -> {
            val count = a.contains("-c"); val dupOnly = a.contains("-d")
            val f = resolve(a.firstOrNull { !it.startsWith("-") } ?: return err("usage: uniq [-c] [-d] <file>"))
            if (!f.isFile) return err("not a file: ${f.path}")
            if (f.length() > MAX_TEXT_BYTES || looksBinary(f)) return err("not a text file")
            val out = ArrayList<String>(); var prev: String? = null; var n = 0
            fun flush() { prev?.let { if (!dupOnly || n > 1) out += if (count) "%5d %s".format(n, it) else it } }
            for (l in f.readLines()) { if (l == prev) n++ else { flush(); prev = l; n = 1 } }
            flush()
            out.take(MAX_CAT) + if (out.size > MAX_CAT) listOf("… only the first $MAX_CAT lines are shown") else emptyList()
        }
        "file" -> {
            val f = resolve(a.firstOrNull() ?: return err("usage: file <path>"))
            when {
                !f.exists() -> err("not found: ${f.path}")
                f.isDirectory -> listOf("${f.name}: folder")
                else -> listOf("${f.name}: " + (FileSecurity.sniff(f) ?: if (f.length() == 0L) "empty" else if (looksBinary(f)) "binary data" else "text"))
            }
        }
        "zip" -> {
            if (a.size < 2) return err("usage: zip <archive.zip> <item>...")
            val target = resolve(a[0].let { if (it.endsWith(".zip", true)) it else "$it.zip" })
            val sources = a.drop(1).map { resolve(it) }
            when {
                protectedPath(target) -> err("protected folder")
                target.exists() -> err("already exists: ${target.path} (nothing is overwritten)")
                sources.any { !it.exists() } -> err("not found: ${sources.first { !it.exists() }.path}")
                else -> try {
                    com.droidexplorer.storage.archive.ZipArchive.create(sources, target)
                    listOf("created ${target.path} (${formatBytes(target.length())})")
                } catch (e: com.droidexplorer.storage.archive.ArchiveException) { err("${e.error.name.lowercase()}: ${e.detail}") }
            }
        }
        "unzip" -> {
            val src = resolve(a.firstOrNull() ?: return err("usage: unzip <archive> [folder]"))
            if (!src.isFile || !com.droidexplorer.storage.archive.Archives.isArchive(src.name)) return err("not an archive: ${src.path}")
            val dest = if (a.size >= 2) resolve(a[1]) else File(src.parentFile, com.droidexplorer.storage.archive.Archives.baseName(src.name))
            if (protectedPath(dest)) return err("protected folder")
            try {
                val r = com.droidexplorer.storage.archive.Archives.extract(src, dest)
                listOf("extracted to ${dest.path}" + if (r.skipped > 0) " (${r.skipped} skipped)" else "")
            } catch (e: com.droidexplorer.storage.archive.ArchiveException) { err("${e.error.name.lowercase()}: ${e.detail}") }
        }
        "hash" -> {
            val algo = when (a.firstOrNull()?.lowercase()) { "md5" -> "MD5"; "sha1" -> "SHA-1"; "sha256" -> "SHA-256"; else -> null }
            val file = resolve((if (algo != null) a.getOrNull(1) else a.firstOrNull()) ?: return err("usage: hash [md5|sha1|sha256] <file>"))
            if (!file.isFile) return err("not a file: ${file.path}")
            val md = MessageDigest.getInstance(algo ?: "SHA-256")
            file.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
            listOf(md.digest().joinToString("") { "%02x".format(it) } + "  " + file.name)
        }
        "size" -> {
            val t = resolve(a.firstOrNull() ?: cwd)
            if (!t.exists()) return err("not found: ${t.path}")
            var total = 0L; var files = 0
            t.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }.filter { it.isFile }.forEach { total += it.length(); files++ }
            listOf("${formatBytes(total)}  ($files files)")
        }
        "tag", "untag" -> {
            val store = tags ?: return err("labels are not available")
            if (a.size != 2) return err("usage: $cmd <path> <label>")
            val t = resolve(a[0]); if (!t.exists()) return err("not found: ${t.path}")
            if (cmd == "tag") { if (store.add(listOf(t.path), a[1])) listOf("tagged ${t.name}: ${store.clean(a[1])}") else err("not a usable label") }
            else { store.remove(listOf(t.path), a[1]); listOf("removed ${a[1]} from ${t.name}") }
        }
        "tags" -> {
            val store = tags ?: return err("labels are not available")
            if (a.isEmpty()) store.all().map { "${it.first}  (${it.second})" }.ifEmpty { listOf("(no labels yet)") } else store.pathsWith(a[0]).ifEmpty { listOf("(nothing has this label)") }
        }
        "rule" -> {
            val store = rules ?: return err("rules are not available")
            when (a.firstOrNull()?.lowercase()) {
                "list" -> store.all().map { (if (it.enabled) "  " else "x ") + it.name.ifBlank { it.id } }.ifEmpty { listOf("(no rules yet)") }
                "run" -> {
                    val name = a.drop(1).joinToString(" ")
                    val r = store.all().firstOrNull { it.name.equals(name, true) || it.id == name } ?: return err("no rule called \"$name\"")
                    if (!r.enabled) return err("the rule is turned off")
                    val res = AutomationStore.run(r, tags)
                    if (res.done == 0 && res.failed == 0 && res.firstError != null) err("rule not run: ${res.firstError}") else listOf("${res.done} done" + if (res.failed > 0) ", ${res.failed} failed (${res.firstError})" else "")
                }
                else -> err("usage: rule list | rule run <name>")
            }
        }
        else -> err("unknown command: $cmd (try help)")
      }
    }

    /** Command names or paths that continue [line] at its end; used by the Tab button. */
    fun complete(line: String): List<String> {
        val words = split(line.trimStart()); val endsSpace = line.endsWith(" ")
        if (words.isEmpty() || (words.size == 1 && !endsSpace)) return COMMANDS.filter { it.startsWith(words.firstOrNull()?.lowercase().orEmpty()) }
        val part = if (endsSpace) "" else words.last()
        val dirPart = part.substringBeforeLast('/', "").let { if (part.contains('/')) "$it/" else "" }
        val base = if (dirPart.isEmpty()) File(cwd) else resolve(dirPart)
        val name = part.substringAfterLast('/')
        return base.listFiles().orEmpty().filter { it.name.startsWith(name, ignoreCase = true) }.sortedBy { it.name.lowercase() }
            .map { dirPart + it.name + if (it.isDirectory) "/" else "" }
    }

    /** [line] with its last word replaced by [completion] (quoted when it has spaces). */
    fun applyCompletion(line: String, completion: String): String {
        val endsSpace = line.endsWith(" ")
        val head = if (endsSpace) line else line.substringBeforeLast(' ', "").let { if (it.isEmpty() && !line.contains(' ')) "" else "$it " }
        val word = if (completion.contains(' ')) "\"$completion\"" else completion
        return head + word
    }
}

/** A tiny recursive-descent calculator for the terminal's "calc". */
internal class Calc(private val s: String) {
    private var i = 0
    fun run(): Double {
        val v = expr()
        if (i != s.length) throw IllegalArgumentException("unexpected '${s[i]}'")
        if (v.isNaN() || v.isInfinite()) throw IllegalArgumentException("cannot divide by zero")
        return v
    }
    private fun expr(): Double {
        var v = term()
        while (i < s.length && (s[i] == '+' || s[i] == '-')) { val op = s[i++]; val r = term(); v = if (op == '+') v + r else v - r }
        return v
    }
    private fun term(): Double {
        var v = unary()
        while (i < s.length && (s[i] == '*' || s[i] == '/')) { val op = s[i++]; val r = unary(); v = if (op == '*') v * r else v / r }
        return v
    }
    private fun unary(): Double {
        if (i < s.length && s[i] == '-') { i++; return -unary() }
        return atom()
    }
    private fun atom(): Double {
        if (i < s.length && s[i] == '(') {
            i++
            val v = expr()
            if (i >= s.length || s[i] != ')') throw IllegalArgumentException("missing )")
            i++
            return v
        }
        val st = i
        while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
        return s.substring(st, i).toDoubleOrNull() ?: throw IllegalArgumentException("not a number at position ${st + 1}")
    }
}

private fun looksBinaryBytes(b: ByteArray): Boolean = b.take(4096).any { it.toInt() == 0 }
