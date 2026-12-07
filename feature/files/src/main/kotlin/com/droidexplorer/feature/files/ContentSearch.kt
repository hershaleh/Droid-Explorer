package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Looks for words inside files (the `content:` search). No index: the file is read when asked.
 * Supports plain text files, Word (.docx), OpenDocument text (.odt) and PDF (its text layer; scanned pages have none). Large files are skipped,
 * so a search never freezes the device.
 */
object ContentSearch {
    const val MAX_TEXT_BYTES = 5L * 1024 * 1024
    private const val MAX_XML_BYTES = 20L * 1024 * 1024

    fun canRead(item: StorageItem): Boolean {
        if (item.isDirectory) return false
        val ext = item.name.substringAfterLast('.', "").lowercase()
        return ext in SearchQuery.textExtensions || ext == "docx" || ext == "odt" || ext == "pdf"
    }

    /** True when every word in [terms] appears in the file (case-insensitive). False when it cannot be read. */
    fun containsAll(item: StorageItem, terms: List<String>, isActive: () -> Boolean = { true }): Boolean {
        if (terms.isEmpty()) return true
        if (!canRead(item)) return false
        val file = File(item.path)
        if (!file.isFile) return false
        return try {
            val ext = item.name.substringAfterLast('.', "").lowercase()
            when (ext) {
                "docx" -> zipText(file, "word/document.xml", terms, isActive)
                "odt" -> zipText(file, "content.xml", terms, isActive)
                "pdf" -> PdfText.pages(file, isActive)?.let { PdfText.matchingPages(listOf(it.joinToString("\n")), terms).isNotEmpty() } ?: false
                else -> if (file.length() > MAX_TEXT_BYTES) false else file.inputStream().use { scan(it, terms, isActive, xml = false) }
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun zipText(file: File, entryName: String, terms: List<String>, isActive: () -> Boolean): Boolean =
        ZipFile(file).use { zip ->
            val entry = zip.getEntry(entryName) ?: return false
            if (entry.size > MAX_XML_BYTES) return false
            zip.getInputStream(entry).use { scan(it, terms, isActive, xml = true) }
        }

    private fun scan(input: InputStream, terms: List<String>, isActive: () -> Boolean, xml: Boolean): Boolean {
        val text = StringBuilder()
        val reader = input.reader(Charsets.UTF_8)
        val buf = CharArray(16 * 1024)
        while (true) {
            if (!isActive()) return false
            val n = reader.read(buf)
            if (n < 0) break
            text.append(buf, 0, n)
        }
        val plain = if (xml) stripXml(text.toString()) else text.toString()
        return terms.all { plain.contains(it, ignoreCase = true) }
    }

    /** Removes XML tags (paragraph ends become spaces) and decodes the common entities. */
    internal fun stripXml(xml: String): String =
        xml.replace(Regex("</(w:p|text:p|text:h)>"), " ")
            .replace(Regex("<[^>]*>"), "")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
}
