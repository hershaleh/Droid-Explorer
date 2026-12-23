package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Puts pictures into a new PDF, one per page, each scaled to fit an A4 page. Never overwrites.
 * The PDF is written by hand (pictures as JPEG streams), so it does not depend on the device's PDF classes.
 */
object ImagesToPdf {
    private const val PAGE_W = 595
    private const val PAGE_H = 842

    /** Returns the number of pages written; throws IllegalArgumentException with a short reason. */
    fun create(images: List<File>, out: File): Int {
        require(images.isNotEmpty()) { "no pictures given" }
        require(!out.exists()) { "${out.name} already exists" }
        val jpegs = images.map { f ->
            require(f.isFile) { "not a file: ${f.name}" }
            val bmp = BitmapFactory.decodeFile(f.path) ?: throw IllegalArgumentException("not a picture: ${f.name}")
            try {
                val flat = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                Canvas(flat).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
                val bytes = ByteArrayOutputStream().also { flat.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
                flat.recycle()
                Triple(bmp.width, bmp.height, bytes)
            } finally { bmp.recycle() }
        }
        out.writeBytes(build(jpegs))
        return images.size
    }

    /** Builds the PDF bytes from (width, height, jpeg) triples. */
    internal fun build(pics: List<Triple<Int, Int, ByteArray>>): ByteArray {
        val buf = ByteArrayOutputStream()
        val offsets = ArrayList<Int>()
        fun w(s: String) = buf.write(s.toByteArray(Charsets.ISO_8859_1))
        fun obj(n: Int, body: () -> Unit) { while (offsets.size < n) offsets.add(0); offsets[n - 1] = buf.size(); w("$n 0 obj\n"); body(); w("\nendobj\n") }
        w("%PDF-1.4\n")
        val pageIds = pics.indices.map { 3 + it * 3 }
        obj(1) { w("<< /Type /Catalog /Pages 2 0 R >>") }
        obj(2) { w("<< /Type /Pages /Kids [" + pageIds.joinToString(" ") { "$it 0 R" } + "] /Count ${pics.size} >>") }
        pics.forEachIndexed { i, (pw, ph, jpeg) ->
            val landscape = pw > ph
            val pageW = if (landscape) PAGE_H else PAGE_W
            val pageH = if (landscape) PAGE_W else PAGE_H
            val scale = minOf(pageW.toDouble() / pw, pageH.toDouble() / ph)
            val dw = pw * scale; val dh = ph * scale
            val content = "q %.2f 0 0 %.2f %.2f %.2f cm /Im0 Do Q".format(java.util.Locale.US, dw, dh, (pageW - dw) / 2, (pageH - dh) / 2)
            val page = 3 + i * 3
            obj(page) { w("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageW $pageH] /Contents ${page + 1} 0 R /Resources << /XObject << /Im0 ${page + 2} 0 R >> >> >>") }
            obj(page + 1) { w("<< /Length ${content.length} >>\nstream\n$content\nendstream") }
            obj(page + 2) {
                w("<< /Type /XObject /Subtype /Image /Width $pw /Height $ph /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.size} >>\nstream\n")
                buf.write(jpeg); w("\nendstream")
            }
        }
        val xref = buf.size()
        w("xref\n0 ${offsets.size + 1}\n0000000000 65535 f \n")
        offsets.forEach { w("%010d 00000 n \n".format(it)) }
        w("trailer\n<< /Size ${offsets.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        return buf.toByteArray()
    }
}
