package com.droidexplorer.storage.network

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * The whole file system of a rooted phone, through the superuser command ([su] is "su", "-c"; tests use "sh", "-c").
 * Every operation is one short shell command, so nothing stays open between operations, and a file is streamed through
 * `cat`. Paths are quoted, so names with spaces or quotes are safe.
 */
class RootRemoteClient(private val su: List<String> = listOf("su", "-c")) : RemoteClient {

    private class Done(val code: Int, val out: String)

    private fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    private fun run(script: String): Done {
        val p = ProcessBuilder(su + script).redirectErrorStream(false).start()
        p.outputStream.close()
        // Standard error is drained on its own thread so a chatty command can never block.
        val err = Thread { runCatching { p.errorStream.readBytes() } }.apply { isDaemon = true; start() }
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        val code = p.waitFor()
        err.join(1000)
        return Done(code, out)
    }

    private fun parse(line: String, nameOverride: String? = null): RemoteEntry? {
        val f = line.split('|', limit = 5)
        if (f.size < 5) return null
        val dirType = f[0].startsWith("directory")
        val link = f[1] == "L"
        val name = nameOverride ?: f[4].removePrefix("./")
        return RemoteEntry(name, dirType, if (dirType) 0L else f[2].toLongOrNull() ?: 0L, (f[3].toLongOrNull() ?: 0L) * 1000, link)
    }

    // %F type of what the link points to (-L); the second command tells whether the name itself is a link.
    private fun statFormat(path: String) =
        "if [ -L $path ]; then L=L; else L=F; fi; stat -L -c \"%F|\$L|%s|%Y|%n\" $path"

    override fun list(path: String): List<RemoteEntry> {
        val dir = quote(path)
        // One shell loop: each name gets its own stat, so one unreadable entry never hides the others.
        val script = "[ -d $dir ] || exit 3; cd $dir || exit 4; for f in .[!.]* ..?* *; do [ -e \"\$f\" ] || [ -L \"\$f\" ] || continue; " +
            "if [ -L \"\$f\" ]; then L=L; else L=F; fi; stat -L -c \"%F|\$L|%s|%Y|%n\" -- \"\$f\" 2>/dev/null; done; exit 0"
        val r = run(script)
        if (r.code == 3) throw IOException("Not a folder: $path")
        if (r.code != 0) throw IOException("Cannot read: $path")
        return r.out.lineSequence().filter { it.isNotBlank() }.mapNotNull { parse(it) }.toList()
    }

    override fun stat(path: String): RemoteEntry? {
        val r = run(statFormat(quote(path)) + " 2>/dev/null")
        if (r.code != 0) return null
        return parse(r.out.trim(), nameOverride = NetPath.name(path))
    }

    private fun must(script: String, what: String) {
        if (run(script).code != 0) throw IOException("$what")
    }

    override fun mkdir(path: String) = must("mkdir ${quote(path)}", "Cannot create: $path")

    override fun rename(from: String, to: String) = must("mv -f ${quote(from)} ${quote(to)}", "Cannot rename: $from")

    /** A shortcut is removed itself (never what it points to). */
    override fun delete(path: String) =
        must("if [ -L ${quote(path)} ]; then rm -f ${quote(path)}; elif [ -d ${quote(path)} ]; then rmdir ${quote(path)}; else rm -f ${quote(path)}; fi", "Cannot delete: $path")

    override fun openRead(path: String): InputStream {
        val p = ProcessBuilder(su + "cat ${quote(path)}").redirectError(ProcessBuilder.Redirect.DISCARD).start()
        p.outputStream.close()
        return object : InputStream() {
            private val s = p.inputStream
            private var ended = false
            override fun read(): Int = s.read().also { if (it < 0) finish() }
            override fun read(b: ByteArray, off: Int, len: Int): Int = s.read(b, off, len).also { if (it < 0) finish() }
            private fun finish() {
                if (ended) return
                ended = true
                if (p.waitFor() != 0) throw IOException("Cannot read: $path")
            }
            override fun close() { s.close(); if (!ended) p.destroy() }
        }
    }

    override fun openWrite(path: String): OutputStream {
        val p = ProcessBuilder(su + "cat > ${quote(path)}").redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        return object : OutputStream() {
            private val s = p.outputStream
            override fun write(b: Int) = s.write(b)
            override fun write(b: ByteArray, off: Int, len: Int) = s.write(b, off, len)
            override fun flush() = s.flush()
            override fun close() {
                runCatching { s.close() }
                if (!p.waitFor(60, TimeUnit.SECONDS)) { p.destroy(); throw IOException("Cannot write: $path") }
                if (p.exitValue() != 0) throw IOException("Cannot write: $path")
            }
        }
    }

    override fun setModified(path: String, millis: Long) {
        // touch -d takes seconds since the epoch in the "@" form on both toybox and GNU touch.
        run("touch -d @${millis / 1000} ${quote(path)} 2>/dev/null")
    }

    companion object {
        /** True when the superuser command exists and was allowed (the root manager may show a question, so wait a while). */
        fun isAvailable(su: List<String> = listOf("su", "-c"), waitSeconds: Long = 30): Boolean = try {
            val p = ProcessBuilder(su + "id -u").redirectErrorStream(true).start()
            p.outputStream.close()
            if (!p.waitFor(waitSeconds, TimeUnit.SECONDS)) { p.destroy(); false } else p.inputStream.readBytes().toString(Charsets.UTF_8).trim().endsWith("0") && p.exitValue() == 0
        } catch (_: Exception) {
            false
        }
    }
}
