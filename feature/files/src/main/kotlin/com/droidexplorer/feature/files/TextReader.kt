package com.droidexplorer.feature.files

import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.io.IOException

/** Reads the text in a picture. Blocks: call from a background thread. Replaceable so tests need no recogniser. */
fun interface TextReader {
    fun read(file: File): String

    companion object {
        /** Hebrew and English with Tesseract; the language files are downloaded once into [dir] on first use. */
        fun hebrew(dir: File) = TextReader { file ->
            TessData.ensure(dir, listOf("heb", "eng"))
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, opts)
            var sample = 1
            while (maxOf(opts.outWidth, opts.outHeight) / sample > 3000) sample *= 2
            val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: throw IOException("Not a picture")
            val api = com.googlecode.tesseract.android.TessBaseAPI()
            try {
                if (!api.init(dir.path, "heb+eng")) throw IOException("Could not start the Hebrew reader")
                api.setImage(bmp)
                api.getUTF8Text().orEmpty()
            } finally { api.recycle(); bmp.recycle() }
        }

        /** On-device recognition with ML Kit (English and other Latin-script languages). */
        val default = TextReader { file ->
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, opts)
            var sample = 1
            while (maxOf(opts.outWidth, opts.outHeight) / sample > 4096) sample *= 2
            val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: throw IOException("Not a picture")
            val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try { Tasks.await(client.process(InputImage.fromBitmap(bmp, 0))).text } finally { client.close(); bmp.recycle() }
        }
    }
}
