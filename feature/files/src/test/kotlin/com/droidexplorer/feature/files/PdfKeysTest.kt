package com.droidexplorer.feature.files

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfKeysTest {
    @Test fun pageKeysMoveBetweenPagesAndStayInRange() {
        assertEquals(3, PdfKeys.target(Key.PageDown, false, 2, 10))
        assertEquals(9, PdfKeys.target(Key.PageDown, false, 9, 10))
        assertEquals(1, PdfKeys.target(Key.PageUp, false, 2, 10))
        assertEquals(0, PdfKeys.target(Key.PageUp, false, 0, 10))
        assertEquals(0, PdfKeys.target(Key.MoveHome, true, 5, 10))
        assertEquals(9, PdfKeys.target(Key.MoveEnd, true, 5, 10))
        assertNull(PdfKeys.target(Key.MoveHome, false, 5, 10))
        assertNull(PdfKeys.target(Key.A, false, 5, 10))
        assertNull(PdfKeys.target(Key.PageDown, false, 0, 0))
    }
}
