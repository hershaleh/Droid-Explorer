package com.droidexplorer.feature.files

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/**
 * The text of a PDF, for searching inside it (the page pictures come from Android's own renderer; this only reads
 * words). Password-protected, damaged, huge or scanned files give null or empty text, never a crash.
 */
object PdfText {
    const val MAX_BYTES = 50L * 1024 * 1024
    const val MAX_PAGES = 2000
    @Volatile private var ready = false

    fun init(context: Context) {
        if (ready) return
        PDFBoxResourceLoader.init(context.applicationContext)
        ready = true
    }

    /** The text of each page, in order; null when the file cannot be read. [isActive] false stops early (null). */
    fun pages(file: File, isActive: () -> Boolean = { true }): List<String>? {
        if (!ready || !file.isFile || file.length() > MAX_BYTES) return null
        return try {
            PDDocument.load(file).use { doc ->
                if (doc.isEncrypted) return null
                val count = doc.numberOfPages.coerceAtMost(MAX_PAGES)
                val stripper = PDFTextStripper()
                val out = ArrayList<String>(count)
                for (page in 1..count) {
                    if (!isActive()) return null
                    stripper.startPage = page
                    stripper.endPage = page
                    out += stripper.getText(doc)
                }
                out
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** The 1-based page numbers whose text contains every one of [terms] (case-insensitive). */
    fun matchingPages(pages: List<String>, terms: List<String>): List<Int> =
        if (terms.isEmpty()) emptyList()
        else pages.withIndex().filter { (_, t) -> terms.all { t.contains(it, ignoreCase = true) } }.map { it.index + 1 }

    /** Splits what a person typed into words, like the content search does. */
    fun terms(query: String): List<String> = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
}
