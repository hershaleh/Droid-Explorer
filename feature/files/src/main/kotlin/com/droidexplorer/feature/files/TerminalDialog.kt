package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The internal command line (see [TerminalSession]): type a command, Run, Tab to complete, arrows for earlier commands. */
@Composable
fun TerminalDialog(session: TerminalSession, onClose: () -> Unit) {
    val c = FluentTheme.colors
    val out = remember { mutableStateListOf<String>() }
    var input by remember { mutableStateOf("") }
    var histPos by remember { mutableIntStateOf(-1) }
    var cwd by remember { mutableStateOf(session.cwd) }
    var busy by remember { mutableStateOf(false) }
    var queued by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val hint = stringResource(R.string.tm_hint)
    LaunchedEffect(Unit) { out.add(hint) }
    LaunchedEffect(queued) {
        val line = queued ?: return@LaunchedEffect
        busy = true
        out.add("${session.cwd}> $line")
        if (line.trim().equals("clear", true)) out.clear() else out.addAll(withContext(Dispatchers.IO) { session.exec(line) })
        cwd = session.cwd; busy = false; queued = null
        scroll.animateScrollTo(scroll.maxValue)
    }
    val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, textDirection = TextDirection.Ltr)
    ExplorerDialog(
        title = stringResource(R.string.term_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(scroll).testTag("term-out")) {
            out.forEach { Text(it, style = mono, color = c.textPrimary, modifier = Modifier.testTag("term-line")) }
        }
        Text(cwd, style = mono, color = c.textSecondary, modifier = Modifier.testTag("term-cwd"))
        FluentTextBox(input, { input = it; histPos = -1 }, Modifier.fillMaxWidth().testTag("term-input"))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.testTag("term-run")) { ExplorerDialogButton(stringResource(R.string.tm_run), { if (!busy && input.isNotBlank()) { queued = input; input = ""; histPos = -1 } }, isDefault = true) }
            Box(Modifier.testTag("term-tab")) { ExplorerDialogButton("Tab", {
                val options = session.complete(input)
                when {
                    options.size == 1 -> input = session.applyCompletion(input, options[0]) + if (options[0].endsWith("/")) "" else " "
                    options.size > 1 -> {
                        val common = options.reduce { x, y -> x.commonPrefixWith(y, ignoreCase = true) }
                        if (common.length > (input.split(' ').last().length)) input = session.applyCompletion(input, common)
                        out.add(options.joinToString("   "))
                    }
                }
            }) }
            Box(Modifier.testTag("term-up")) { ExplorerDialogButton("↑", { val h = session.history; if (h.isNotEmpty()) { histPos = if (histPos < 0) h.lastIndex else (histPos - 1).coerceAtLeast(0); input = h[histPos] } }) }
            Box(Modifier.testTag("term-down")) { ExplorerDialogButton("↓", { val h = session.history; if (histPos >= 0) { histPos++; if (histPos > h.lastIndex) { histPos = -1; input = "" } else input = h[histPos] } }) }
        }
    }
}
