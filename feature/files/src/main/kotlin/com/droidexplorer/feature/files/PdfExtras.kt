package com.droidexplorer.feature.files

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/** Page bookmarks per PDF file, kept in the settings (page numbers start at 1). */
class PdfBookmarks(private val settings: ExplorerSettings?) {
    private fun key(path: String) = "pdfmarks:$path"
    fun pages(path: String): List<Int> = settings?.list(key(path))?.mapNotNull { it.toIntOrNull() }?.sorted().orEmpty()
    /** Adds the page, or removes it if it is already marked. Returns the new list. */
    fun toggle(path: String, page: Int): List<Int> {
        val now = pages(path).toMutableList()
        if (!now.remove(page)) now += page
        val sorted = now.sorted()
        settings?.putList(key(path), sorted.map { it.toString() })
        return sorted
    }
}

object PdfPrint {
    /** Hands the file to Android's print service (which can also save it as a PDF). */
    fun print(context: Context, file: File) {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        pm.print(file.name, object : PrintDocumentAdapter() {
            override fun onLayout(o: PrintAttributes?, n: PrintAttributes?, c: CancellationSignal?, cb: LayoutResultCallback, e: Bundle?) {
                if (c?.isCanceled == true) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }
            override fun onWrite(pages: Array<out PageRange>?, dest: ParcelFileDescriptor, c: CancellationSignal?, cb: WriteResultCallback) {
                try {
                    FileInputStream(file).use { i -> FileOutputStream(dest.fileDescriptor).use { o -> i.copyTo(o) } }
                    cb.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (ex: Exception) { cb.onWriteFailed(ex.message) }
            }
        }, null)
    }
}

/** Keyboard use of the PDF viewer: which page (0-based) a key goes to, or null when the key is not for the viewer. */
object PdfKeys {
    fun target(key: androidx.compose.ui.input.key.Key, ctrl: Boolean, current: Int, count: Int): Int? {
        if (count <= 0) return null
        return when {
            key == androidx.compose.ui.input.key.Key.PageDown -> (current + 1).coerceAtMost(count - 1)
            key == androidx.compose.ui.input.key.Key.PageUp -> (current - 1).coerceAtLeast(0)
            ctrl && key == androidx.compose.ui.input.key.Key.MoveHome -> 0
            ctrl && key == androidx.compose.ui.input.key.Key.MoveEnd -> count - 1
            else -> null
        }
    }
}
