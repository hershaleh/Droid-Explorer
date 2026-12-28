package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentShapes
import com.droidexplorer.ui.design.FluentTheme
import kotlin.math.roundToInt

/**
 * Shown in split view while files are selected: drag it onto the other pane to copy the selection there.
 * [onDropAt] gets the release point in window coordinates and returns whether a pane took the files.
 */
@Composable
fun PaneDragChip(count: Int, modifier: Modifier = Modifier, onDropAt: (Offset) -> Boolean) {
    val c = FluentTheme.colors
    var origin by remember { mutableStateOf(Offset.Zero) }
    var drag by remember { mutableStateOf(Offset.Zero) }
    var start by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .padding(bottom = 36.dp)
            .offset { IntOffset(drag.x.roundToInt(), drag.y.roundToInt()) }
            .onGloballyPositioned { origin = it.positionInRoot() - drag }
            .background(c.accent, FluentShapes.control)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start = it; drag = Offset.Zero },
                    onDragEnd = { onDropAt(origin + start + drag); drag = Offset.Zero },
                    onDragCancel = { drag = Offset.Zero },
                ) { change, amount -> change.consume(); drag += amount }
            }
            .testTag("pane-drag-chip"),
    ) {
        Text(androidx.compose.ui.res.stringResource(R.string.pane_drag_chip, count), color = c.textOnAccent)
    }
}
