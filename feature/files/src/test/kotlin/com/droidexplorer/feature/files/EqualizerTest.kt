package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private class FakeEq(val n: Int = 5) : EqualizerEngine {
    val levels = IntArray(n)
    var released = false
    override val bandCount get() = n
    override val minLevel = -1500
    override val maxLevel = 1500
    override fun centerHz(band: Int) = 60_000 * (band + 1) / 1
    override fun level(band: Int) = levels[band]
    override fun setLevel(band: Int, millibels: Int) { levels[band] = millibels }
    override fun release() { released = true }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w600dp-h900dp-xhdpi")
class EqualizerTest {
    @get:Rule val rule = createComposeRule()

    @Test fun presetsSpreadOverAnyNumberOfBandsAndStayInRange() {
        EqPresets.shapes.forEach { (_, s) -> listOf(1, 3, 5, 10).forEach { n -> EqPresets.levels(s, n, -1500, 1500).forEach { assertTrue(it in -1500..1500) } } }
        val bass = EqPresets.levels(EqPresets.shapes.first { it.first == "bass" }.second, 5, -1500, 1500)
        assertEquals(1500, bass.first()); assertEquals(0, bass.last()); assertTrue(bass.zipWithNext().all { (a, b) -> a >= b })
        assertEquals(List(5) { 0 }, EqPresets.levels(EqPresets.shapes.first { it.first == "flat" }.second, 5, -1500, 1500))
    }

    @Test fun savedLevelsComeBackOnlyForTheSameNumberOfBands() {
        val s = InMemorySettings(); EqPresets.save(s, listOf(100, -200, 0, 300, 400))
        val a = FakeEq(5); EqPresets.restore(s, a); assertEquals(listOf(100, -200, 0, 300, 400), a.levels.toList())
        val b = FakeEq(3); EqPresets.restore(s, b); assertEquals(listOf(0, 0, 0), b.levels.toList())
        EqPresets.restore(null, a)
    }

    @Test fun thePanelChangesAndRemembersTheLevels() {
        val s = InMemorySettings(); val e = FakeEq()
        rule.setContent { DroidExplorerTheme { Column { EqualizerPanel(e, s) } } }
        rule.onNodeWithTag("eq-preset-bass").performClick()
        assertEquals(1500, e.levels[0]); assertEquals(0, e.levels[4])
        assertEquals(e.levels.toList(), EqPresets.saved(s))
        rule.onNodeWithTag("eq-preset-flat").performClick()
        assertEquals(List(5) { 0 }, e.levels.toList())
    }

    @Test fun withoutAnEqualizerThePanelSaysSo() {
        rule.setContent { DroidExplorerTheme { Column { EqualizerPanel(null, null) } } }
        rule.onNodeWithTag("eq-none").assertExists()
    }
}
