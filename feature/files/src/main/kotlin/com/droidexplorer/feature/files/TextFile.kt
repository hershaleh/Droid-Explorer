package com.droidexplorer.feature.files

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * A text file as the editor sees it: [text] always uses `\n` line ends; [charsetName], [bom] and [crlf] remember how the
 * file was written so saving it changes nothing but what the person edited.
 */
class TextDoc(val text: String, val charsetName: String, val bom: Boolean, val crlf: Boolean)

object TextFile {
    const val MAX_BYTES = 1024L * 1024

    /** The offset where line [line] (counted from 1) starts; before the first line gives 0, after the last gives the start of the last. */
    fun lineStart(text: String, line: Int): Int {
        var offset = 0
        var n = 1
        while (n < line) {
            val i = text.indexOf('\n', offset)
            if (i < 0) return offset
            offset = i + 1; n++
        }
        return offset
    }

    /** 1-based line and column of [offset]. */
    fun lineColumn(text: String, offset: Int): Pair<Int, Int> {
        val o = offset.coerceIn(0, text.length)
        val before = text.substring(0, o)
        return (before.count { it == '\n' } + 1) to (o - (before.lastIndexOf('\n') + 1) + 1)
    }

    fun canEdit(file: File) = file.isFile && file.length() <= MAX_BYTES &&
        file.name.substringAfterLast('.', "").lowercase().let { it in SearchQuery.textExtensions || it in ConfigTools.editableExtras }

    /** The encodings the editor offers; the first is the usual one. */
    val ENCODINGS = listOf("UTF-8", "windows-1255", "windows-1252", "ISO-8859-1")

    /** The file read as [charsetName] (a BOM is dropped for UTF-8 and remembered). */
    fun readAs(file: File, charsetName: String): TextDoc {
        var bytes = file.readBytes()
        val bom = charsetName == "UTF-8" && bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        if (bom) bytes = bytes.copyOfRange(3, bytes.size)
        val raw = String(bytes, Charset.forName(charsetName))
        return TextDoc(raw.replace("\r\n", "\n"), charsetName, bom, raw.contains("\r\n"))
    }

    /** UTF-8 when the bytes are valid UTF-8, otherwise Windows-1255 (the Hebrew code page older files use). */
    fun read(file: File): TextDoc {
        var bytes = file.readBytes()
        val bom = bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        if (bom) bytes = bytes.copyOfRange(3, bytes.size)
        val (raw, charset) = try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString() to "UTF-8"
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1255")) to "windows-1255"
        }
        val crlf = raw.contains("\r\n")
        return TextDoc(raw.replace("\r\n", "\n"), charset, bom && charset == "UTF-8", crlf)
    }

    /** Writes [text] back in the file's own style, through a temporary file so a failure never leaves half a file. */
    fun write(file: File, text: String, doc: TextDoc) {
        val body = if (doc.crlf) text.replace("\n", "\r\n") else text
        val tmp = File(file.parentFile, file.name + ".saving")
        tmp.outputStream().use { out ->
            if (doc.bom) out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            out.write(body.toByteArray(Charset.forName(doc.charsetName)))
        }
        if (!tmp.renameTo(file)) {
            tmp.delete()
            throw java.io.IOException("Cannot save: ${file.path}")
        }
    }

    /** Start index of the next case-insensitive match of [find] at or after [from], wrapping around; -1 when none. */
    fun findNext(text: String, find: String, from: Int): Int {
        if (find.isEmpty()) return -1
        val i = text.indexOf(find, from.coerceIn(0, text.length), ignoreCase = true)
        return if (i >= 0) i else text.indexOf(find, 0, ignoreCase = true)
    }

    /** How many times [find] occurs (ignoring case, not overlapping). */
    fun count(text: String, find: String): Int {
        if (find.isEmpty()) return 0
        var n = 0; var i = 0
        while (true) { val j = text.indexOf(find, i, ignoreCase = true); if (j < 0) return n; n++; i = j + find.length }
    }

    /** Replaces the selected range with [with] when it is exactly a match of [find]; returns the new text and caret, or null. */
    fun replaceSelected(text: String, selStart: Int, selEnd: Int, find: String, with: String): Pair<String, Int>? {
        if (find.isEmpty() || selStart < 0 || selEnd > text.length || selEnd - selStart != find.length) return null
        if (!text.regionMatches(selStart, find, 0, find.length, ignoreCase = true)) return null
        return (text.substring(0, selStart) + with + text.substring(selEnd)) to (selStart + with.length)
    }

    fun replaceAll(text: String, find: String, with: String): Pair<String, Int> {
        if (find.isEmpty()) return text to 0
        var count = 0
        val sb = StringBuilder()
        var i = 0
        while (true) {
            val j = text.indexOf(find, i, ignoreCase = true)
            if (j < 0) { sb.append(text, i, text.length); break }
            sb.append(text, i, j).append(with); i = j + find.length; count++
        }
        return sb.toString() to count
    }
}
