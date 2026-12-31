package com.droidexplorer.feature.files

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The language files Tesseract needs, kept in "[dir]/tessdata" and downloaded once. */
object TessData {
    var baseUrl = "https://github.com/tesseract-ocr/tessdata_fast/raw/main"

    fun file(dir: File, lang: String) = File(File(dir, "tessdata"), "$lang.traineddata")

    fun missing(dir: File, langs: List<String>) = langs.filter { !file(dir, it).let { f -> f.isFile && f.length() > MIN_BYTES } }

    /** Downloads what is missing; throws IOException when there is no connection or the file looks wrong. */
    fun ensure(dir: File, langs: List<String>) {
        for (lang in missing(dir, langs)) {
            val target = file(dir, lang)
            target.parentFile?.mkdirs()
            val part = File(target.path + ".part")
            try {
                val c = URL("$baseUrl/$lang.traineddata").openConnection() as HttpURLConnection
                c.connectTimeout = 15000; c.readTimeout = 30000; c.instanceFollowRedirects = true
                if (c.responseCode != 200) throw IOException("Download of the $lang language file failed (${c.responseCode})")
                c.inputStream.use { i -> part.outputStream().use { o -> i.copyTo(o) } }
                if (part.length() <= MIN_BYTES) throw IOException("The $lang language file is incomplete")
                if (!part.renameTo(target)) throw IOException("Could not save the $lang language file")
            } finally { part.delete() }
        }
    }

    private const val MIN_BYTES = 100_000L
}
