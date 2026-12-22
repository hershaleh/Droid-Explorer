package com.droidexplorer.feature.files

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix

object Wallpapers {
    /** The picture turned by [quarterTurns] clockwise; the same bitmap when no turn is needed. */
    fun turned(bitmap: Bitmap, quarterTurns: Int): Bitmap {
        val t = ((quarterTurns % 4) + 4) % 4
        if (t == 0) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(t * 90f) }, true)
    }

    /** Sets the picture as the wallpaper (home and lock screen). Returns false if Android refused. */
    fun set(context: Context, bitmap: Bitmap, quarterTurns: Int = 0): Boolean = try {
        val wm = WallpaperManager.getInstance(context)
        if (!wm.isWallpaperSupported || !wm.isSetWallpaperAllowed) false
        else { wm.setBitmap(turned(bitmap, quarterTurns)); true }
    } catch (_: Exception) { false }
}
