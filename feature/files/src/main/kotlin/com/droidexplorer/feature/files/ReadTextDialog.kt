package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Shows the text found in a picture, with a button that copies it. */
@Composable
fun ReadTextDialog(path: String, reader: TextReader, onCopy: (String) -> Unit, onClose: () -> Unit, alternate: TextReader? = null) {
    val c = FluentTheme.colors
    var text by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var useAlternate by remember { mutableStateOf(false) }
    LaunchedEffect(path, useAlternate) {
        text = null; error = null
        val r = withContext(Dispatchers.IO) { runCatching { (if (useAlternate && alternate != null) alternate else reader).read(File(path)).trim() } }
        r.onSuccess { text = it }.onFailure { error = it.message ?: "?" }
    }
    ExplorerDialog(
        title = stringResource(R.string.ocr_title),
        onDismissRequest = onClose,
        buttons = {
            if (alternate != null) Box(Modifier.testTag("ocr-switch")) { ExplorerDialogButton(stringResource(if (useAlternate) R.string.ocr_use_latin else R.string.ocr_use_hebrew), { useAlternate = !useAlternate }) }
            Box(Modifier.testTag("ocr-copy")) { ExplorerDialogButton(stringResource(R.string.ocr_copy), { text?.let(onCopy) }, enabled = !text.isNullOrEmpty()) }
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
        },
    ) {
        when {
            error != null -> Text(stringResource(R.string.ocr_failed, error!!), color = c.textPrimary, modifier = Modifier.testTag("ocr-error"))
            text == null -> Text(stringResource(R.string.ocr_working), color = c.textPrimary, modifier = Modifier.testTag("ocr-working"))
            text!!.isEmpty() -> Text(stringResource(R.string.ocr_none), color = c.textPrimary, modifier = Modifier.testTag("ocr-none"))
            else -> Box(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(text!!, color = c.textPrimary, modifier = Modifier.fillMaxWidth().testTag("ocr-text"))
            }
        }
        Text(stringResource(R.string.ocr_note), color = c.textSecondary)
    }
}
