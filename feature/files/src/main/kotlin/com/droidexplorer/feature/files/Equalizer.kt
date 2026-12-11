package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.controls.ExplorerDialogButton

/** What the sound equalizer of the phone offers; the real one wraps Android's audio effect, tests use a fake. */
interface EqualizerEngine {
    val bandCount: Int
    /** Lowest and highest level a band can take, in millibels (100 mB = 1 dB). */
    val minLevel: Int
    val maxLevel: Int
    fun centerHz(band: Int): Int
    fun level(band: Int): Int
    fun setLevel(band: Int, millibels: Int)
    fun release()
}

class AndroidEqualizer private constructor(private val eq: android.media.audiofx.Equalizer) : EqualizerEngine {
    override val bandCount get() = eq.numberOfBands.toInt()
    override val minLevel get() = eq.bandLevelRange[0].toInt()
    override val maxLevel get() = eq.bandLevelRange[1].toInt()
    override fun centerHz(band: Int) = eq.getCenterFreq(band.toShort()) / 1000
    override fun level(band: Int) = eq.getBandLevel(band.toShort()).toInt()
    override fun setLevel(band: Int, millibels: Int) { runCatching { eq.setBandLevel(band.toShort(), millibels.coerceIn(minLevel, maxLevel).toShort()) } }
    override fun release() { runCatching { eq.release() } }

    companion object {
        /** The equalizer for one playing audio session, or null when the phone does not give one. */
        fun create(audioSessionId: Int): AndroidEqualizer? = try {
            if (audioSessionId == 0) null else android.media.audiofx.Equalizer(0, audioSessionId).also { it.enabled = true }.let(::AndroidEqualizer)
        } catch (_: Throwable) { null }
    }
}

/** Ready-made sound shapes, spread over however many bands the phone has, and the saved levels. */
object EqPresets {
    const val KEY = "eqLevels"
    /** name key -> shape from -1 (lowest band) ... (highest band) in -1..1 where t runs from 0 (bass) to 1 (treble). */
    val shapes: List<Pair<String, (Double) -> Double>> = listOf(
        "flat" to { _ -> 0.0 },
        "bass" to { t -> (1.0 - 2.0 * t).coerceAtLeast(0.0) },
        "treble" to { t -> (2.0 * t - 1.0).coerceAtLeast(0.0) },
        "vocal" to { t -> if (t in 0.35..0.8) 0.6 else -0.3 },
        "rock" to { t -> Math.abs(2.0 * t - 1.0) * 0.8 - 0.1 },
    )

    fun levels(shape: (Double) -> Double, bands: Int, min: Int, max: Int): List<Int> = List(bands) { i ->
        val t = if (bands == 1) 0.5 else i.toDouble() / (bands - 1)
        val v = shape(t).coerceIn(-1.0, 1.0)
        (if (v >= 0) v * max else -v * min).toInt().coerceIn(min, max)
    }

    fun save(settings: ExplorerSettings?, levels: List<Int>) = settings?.putText(KEY, levels.joinToString(","))
    fun saved(settings: ExplorerSettings?): List<Int>? = settings?.text(KEY)?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.isNotEmpty() }
    /** Puts the saved levels on the engine when they fit its number of bands. */
    fun restore(settings: ExplorerSettings?, engine: EqualizerEngine) {
        val s = saved(settings)?.takeIf { it.size == engine.bandCount } ?: return
        s.forEachIndexed { i, v -> engine.setLevel(i, v) }
    }
}

/** Sound settings: one slider per band and a few presets. [engine] is null when the phone has no equalizer. */
@Composable
fun EqualizerPanel(engine: EqualizerEngine?, settings: ExplorerSettings?) {
    val white = Color.White
    if (engine == null) { Text(stringResource(R.string.eq_none), color = Color(0xFFCCCCCC), modifier = Modifier.padding(12.dp).testTag("eq-none")); return }
    val levels = remember(engine) { mutableStateListOf<Int>().also { l -> repeat(engine.bandCount) { l.add(engine.level(it)) } } }
    fun set(i: Int, v: Int) { engine.setLevel(i, v); levels[i] = v; EqPresets.save(settings, levels.toList()) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).testTag("eq-panel")) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EqPresets.shapes.forEach { (key, shape) ->
                Box(Modifier.testTag("eq-preset-$key")) {
                    ExplorerDialogButton(stringResource(when (key) { "flat" -> R.string.eq_flat; "bass" -> R.string.eq_bass; "treble" -> R.string.eq_treble; "vocal" -> R.string.eq_vocal; else -> R.string.eq_rock }), {
                        EqPresets.levels(shape, engine.bandCount, engine.minLevel, engine.maxLevel).forEachIndexed { i, v -> set(i, v) }
                    })
                }
            }
        }
        for (i in 0 until engine.bandCount) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                val hz = engine.centerHz(i)
                Text(if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz", color = white, modifier = Modifier.padding(end = 8.dp).weight(0.25f))
                Slider(
                    value = levels[i].toFloat(), onValueChange = { set(i, it.toInt()) },
                    valueRange = engine.minLevel.toFloat()..engine.maxLevel.toFloat(), modifier = Modifier.weight(0.75f).testTag("eq-band-$i"),
                )
            }
        }
    }
}
