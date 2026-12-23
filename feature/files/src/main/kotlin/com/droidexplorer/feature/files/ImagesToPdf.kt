package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.File

/** Puts pictures into a new PDF, one per page, each scaled to fit an A4 page. Never overwrites. */
object ImagesToPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842

    /** Returns the number of pages written; throws IllegalArgumentException with a short reason. */
    fun create(images: List<File>, out: File): Int {
        require(images.isNotEmpty()) { "no pictures given" }
        require(!out.exists()) { "${out.name} already exists" }
        val doc = PdfDocument()
        try {
            images.forEachIndexed { i, f ->
                require(f.isFile) { "not a file: ${f.name}" }
                val bmp = BitmapFactory.decodeFile(f.path) ?: throw IllegalArgumentException("not a picture: ${f.name}")
                try {
                    val landscape = bmp.width > bmp.height
                    val pw = if (landscape) PAGE_H else PAGE_W
                    val ph = if (landscape) PAGE_W else PAGE_H
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                    val scale = minOf(pw.toFloat() / bmp.width, ph.toFloat() / bmp.height)
                    val w = bmp.width * scale; val h = bmp.height * scale
                    val dst = android.graphics.RectF((pw - w) / 2, (ph - h) / 2, (pw + w) / 2, (ph + h) / 2)
                    page.canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                } finally { bmp.recycle() }
            }
            out.outputStream().use { doc.writeTo(it) }
        } finally { runCatching { doc.close() } }
        return images.size
    }
}
