package com.droidexplorer.feature.files

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import java.io.File

/** Home-screen shortcuts that open Droid Explorer on a folder (for a file: the folder that holds it). */
object Shortcuts {
    const val EXTRA_PATH = "com.droidexplorer.OPEN_PATH"

    /** The folder a shortcut to [path] opens. */
    fun folderFor(path: String): String = File(path).let { if (it.isDirectory) it.path else it.parent ?: it.path }

    /** The id Android uses to tell shortcuts apart, so pinning the same place twice does not duplicate it. */
    fun idFor(path: String) = "open:" + folderFor(path)

    fun supported(context: Context) = ShortcutManagerCompat.isRequestPinShortcutSupported(context)

    /** Asks Android to pin a shortcut to [path]; false when the launcher cannot. Android shows its own confirmation. */
    fun pin(context: Context, path: String): Boolean {
        if (!supported(context)) return false
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return false
        launch.setAction(Intent.ACTION_MAIN).putExtra(EXTRA_PATH, folderFor(path)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val label = File(folderFor(path)).name.ifEmpty { "/" }
        val info = ShortcutInfoCompat.Builder(context, idFor(path))
            .setShortLabel(label).setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, context.applicationInfo.icon))
            .setIntent(launch).build()
        return ShortcutManagerCompat.requestPinShortcut(context, info, null)
    }
}
