package com.droidexplorer.feature.files

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerKeysTest {
    @Test fun keysMapToPlayerActions() {
        assertEquals(PlayerKey.TOGGLE, PlayerKeys.action(Key.Spacebar, false))
        assertEquals(PlayerKey.BACK10, PlayerKeys.action(Key.DirectionLeft, false))
        assertEquals(PlayerKey.FORWARD10, PlayerKeys.action(Key.DirectionRight, false))
        assertEquals(PlayerKey.PREVIOUS, PlayerKeys.action(Key.DirectionLeft, true))
        assertEquals(PlayerKey.NEXT, PlayerKeys.action(Key.DirectionRight, true))
        assertEquals(PlayerKey.NEXT, PlayerKeys.action(Key.N, false))
        assertEquals(PlayerKey.PREVIOUS, PlayerKeys.action(Key.P, false))
        assertNull(PlayerKeys.action(Key.Q, false))
    }
}
