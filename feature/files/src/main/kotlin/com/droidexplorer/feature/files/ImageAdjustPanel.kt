package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** The picture viewer's "Adjust" panel: brightness, contrast, saturation, flips, size, with Undo / Redo. */
@Composable
internal fun ImageAdjustPanel(
    value: ImageEditing.Adjust,
    onLive: (ImageEditing.Adjust) -> Unit,
    onCommit: (ImageEditing.Adjust) -> Unit,
    canUndo: Boolean, canRedo: Boolean, onUndo: () -> Unit, onRedo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().background(Color(0xCC000000)).padding(horizontal = 12.dp, vertical = 6.dp).testTag("adjust-panel")) {
        AdjustSlider(stringResource(R.string.adj_brightness), value.brightness, "adj-brightness", { onLive(value.copy(brightness = it)) }, { onCommit(value) })
        AdjustSlider(stringResource(R.string.adj_contrast), value.contrast, "adj-contrast", { onLive(value.copy(contrast = it)) }, { onCommit(value) })
        AdjustSlider(stringResource(R.string.adj_saturation), value.saturation, "adj-saturation", { onLive(value.copy(saturation = it)) }, { onCommit(value) })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            AdjustChip(stringResource(R.string.adj_flip_h), "adj-flip-h", value.flipH) { onCommit(value.copy(flipH = !value.flipH)) }
            AdjustChip(stringResource(R.string.adj_flip_v), "adj-flip-v", value.flipV) { onCommit(value.copy(flipV = !value.flipV)) }
            AdjustChip(stringResource(R.string.adj_size, value.sizePercent), "adj-size", value.sizePercent != 100) { onCommit(value.copy(sizePercent = ImageEditing.nextSize(value.sizePercent))) }
            AdjustChip(stringResource(R.string.adj_undo), "adj-undo", false, enabled = canUndo, onClick = onUndo)
            AdjustChip(stringResource(R.string.adj_redo), "adj-redo", false, enabled = canRedo, onClick = onRedo)
            AdjustChip(stringResource(R.string.adj_reset), "adj-reset", false, enabled = !value.isDefault) { onCommit(ImageEditing.Adjust()) }
        }
    }
}

@Composable
private fun AdjustSlider(label: String, v: Int, tag: String, onChange: (Int) -> Unit, onDone: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, modifier = Modifier.size(width = 96.dp, height = 24.dp))
        Slider(
            value = v.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = -100f..100f,
            onValueChangeFinished = onDone, modifier = Modifier.weight(1f).testTag(tag),
        )
        Text("$v", color = Color(0xFFCCCCCC), modifier = Modifier.size(width = 40.dp, height = 24.dp))
    }
}

@Composable
private fun AdjustChip(label: String, tag: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.clickable(enabled = enabled, onClick = onClick).background(if (on) Color(0xFF0067C0) else Color(0x33FFFFFF)).padding(horizontal = 10.dp, vertical = 6.dp).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) Color.White else Color(0x66FFFFFF)) }
}
