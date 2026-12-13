package com.droidexplorer.ui.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Accent colours the person can choose (the Windows 11 accent set). All keep white text readable on top. */
object AccentPalette {
    val colors: LinkedHashMap<String, Color> = linkedMapOf(
        "blue" to Color(0xFF0067C0), "teal" to Color(0xFF038387), "green" to Color(0xFF107C10), "olive" to Color(0xFF498205),
        "orange" to Color(0xFFCA5010), "red" to Color(0xFFD13438), "pink" to Color(0xFFC239B3), "purple" to Color(0xFF744DA9), "gray" to Color(0xFF69797E),
    )

    /** The colour for a saved key, or null (the standard accent) for an unknown or empty key. */
    fun color(key: String?): Color? = key?.let { colors[it] }

    /** The colour used for accent-coloured text: darker than the fill on light themes, lighter on dark ones. */
    fun textFor(accent: Color, dark: Boolean): Color = if (dark) lerp(accent, Color.White, 0.55f) else lerp(accent, Color.Black, 0.2f)
}
