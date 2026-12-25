package com.droidexplorer.feature.files

import android.view.KeyEvent as AKeyEvent
import androidx.compose.ui.input.key.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExplorerKeysTest {
    private fun key(code: Int, meta: Int = 0) = KeyEvent(AKeyEvent(0, 0, AKeyEvent.ACTION_DOWN, code, 0, meta))
    private val ctrl = AKeyEvent.META_CTRL_ON
    private val shift = AKeyEvent.META_SHIFT_ON
    private val alt = AKeyEvent.META_ALT_ON

    @Test fun newFolderPropertiesTabsAndViewsHaveKeys() {
        val log = ArrayList<String>()
        val a = ExplorerActions(
            selectedCount = 1, tabTitles = listOf("a", "b", "c"), selectedTab = 2,
            onNewFolder = { log.add("folder") }, onProperties = { log.add("props") },
            onSelectTab = { log.add("tab$it") }, onViewMode = { log.add("view-$it") },
        )
        assertTrue(handleExplorerKey(key(AKeyEvent.KEYCODE_N, ctrl or shift), a) {})
        assertTrue(handleExplorerKey(key(AKeyEvent.KEYCODE_ENTER, alt), a) {})
        assertTrue(handleExplorerKey(key(AKeyEvent.KEYCODE_TAB, ctrl), a) {})
        assertTrue(handleExplorerKey(key(AKeyEvent.KEYCODE_TAB, ctrl or shift), a) {})
        assertTrue(handleExplorerKey(key(AKeyEvent.KEYCODE_3, ctrl or shift), a) {})
        assertFalse(handleExplorerKey(key(AKeyEvent.KEYCODE_3, ctrl), a) {})
        assertEquals(listOf("folder", "props", "tab0", "tab1", "view-Tiles"), log)
    }
}
