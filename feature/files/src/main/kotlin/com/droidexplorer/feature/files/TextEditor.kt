package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox
import com.droidexplorer.ui.design.icons.FluentIcon
import com.droidexplorer.ui.design.icons.FluentIcons
import java.io.File

/**
 * A small built-in text editor (spec 6.5): edit and save, undo/redo, find and replace, line numbers (when not wrapping),
 * a wrap switch, and a warning before closing with unsaved changes. The file keeps its own encoding and line ends.
 */
@Composable
fun TextEditor(path: String, onClose: () -> Unit) {
    val file = remember(path) { File(path) }
    val doc = remember(path) { runCatching { TextFile.read(file) }.getOrNull() }
    var value by remember(path) { mutableStateOf(TextFieldValue(doc?.text ?: "")) }
    var saved by remember(path) { mutableStateOf(doc?.text ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var wrap by remember { mutableStateOf(false) }
    var fontSize by remember { mutableStateOf(EditorFont.DEFAULT) }
    var findOpen by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var askClose by remember { mutableStateOf(false) }
    var gotoOpen by remember { mutableStateOf(false) }
    var gotoLine by remember { mutableStateOf("") }
    var autoSave by remember { mutableStateOf(false) }
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val vScroll = rememberScrollState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val autoLang = remember(path) { ConfigTools.langOf(file.name) }
    var langPick by remember(path) { mutableStateOf<Lang?>(null) }
    val lang = langPick ?: autoLang
    val config = remember(path) { ConfigTools.isConfig(file.name) }
    var problem by remember(path) { mutableStateOf<String?>(null) }
    var charset by remember(path) { mutableStateOf(doc?.charsetName ?: "UTF-8") }
    var showDiff by remember(path) { mutableStateOf(false) }
    var preview by remember(path) { mutableStateOf(false) }
    val isMarkdown = file.extension.lowercase() in setOf("md", "markdown")
    var backedUp by remember(path) { mutableStateOf<String?>(null) }
    val original = remember(path) { doc?.text ?: "" }
    val undo = remember(path) { mutableStateListOf<String>() }
    val redo = remember(path) { mutableStateListOf<String>() }
    var lastPush by remember { mutableStateOf(0L) }
    var knownModified by remember(path) { mutableStateOf(file.lastModified()) }
    var externalChange by remember(path) { mutableStateOf(false) }
    var crlf by remember(path) { mutableStateOf(doc?.crlf ?: false) }
    var savedCrlf by remember(path) { mutableStateOf(doc?.crlf ?: false) }
    val dirty = value.text != saved || crlf != savedCrlf
    val c = FluentTheme.colors
    val saveFailed = stringResource(R.string.editor_save_failed)
    val colors = if (c.windowBackground.luminance() < 0.5f) SyntaxColors.Dark else SyntaxColors.Light
    val highlighter = remember(lang, colors) { VisualTransformation { t -> TransformedText(ConfigTools.highlight(t.text, lang, colors), OffsetMapping.Identity) } }
    LaunchedEffect(value.text, lang) {
        delay(300)
        problem = withContext(Dispatchers.Default) { ConfigTools.validate(value.text, lang) }
    }

    fun edit(typed: TextFieldValue) {
        val new = AutoIndent.apply(value, typed)
        if (new.text != value.text) {
            val now = System.currentTimeMillis()
            if (undo.isEmpty() || now - lastPush > 800) { undo.add(value.text); if (undo.size > 200) undo.removeAt(0); lastPush = now }
            redo.clear()
        }
        value = new
    }
    fun doUndo() { undo.removeLastOrNull()?.let { prev -> redo.add(value.text); value = TextFieldValue(prev, TextRange(prev.length)); lastPush = 0 } }
    fun doRedo() { redo.removeLastOrNull()?.let { next -> undo.add(value.text); value = TextFieldValue(next, TextRange(next.length)); lastPush = 0 } }

    fun save() {
        val d = doc ?: return
        try {
            if (config && backedUp == null) backedUp = ConfigTools.backupFile(file)?.name ?: ""
            TextFile.write(file, value.text, TextDoc(d.text, charset, d.bom && charset == "UTF-8", crlf)); saved = value.text; savedCrlf = crlf; error = null
            knownModified = file.lastModified(); externalChange = false
        } catch (_: Exception) { error = saveFailed }
    }
    LaunchedEffect(path) {
        while (true) {
            delay(2000)
            if (file.exists() && file.lastModified() != knownModified) externalChange = true
        }
    }
    LaunchedEffect(value.text, autoSave) {
        if (autoSave && dirty && doc != null) { delay(2000); save() }
    }
    fun goToLine() {
        val n = gotoLine.trim().toIntOrNull() ?: return
        val off = TextFile.lineStart(value.text, n)
        value = value.copy(selection = TextRange(off))
        layout?.let { l -> val ln = TextFile.lineColumn(value.text, off).first - 1; scope.launch { vScroll.animateScrollTo(l.getLineTop(ln.coerceIn(0, l.lineCount - 1)).toInt()) } }
    }
    fun close() { if (dirty) askClose = true else onClose() }
    fun selectMatch() {
        val i = TextFile.findNext(value.text, find, value.selection.max)
        if (i >= 0) value = value.copy(selection = TextRange(i, i + find.length))
    }

    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(c.windowBackground).testTag("text-editor")) {
            Row(
                Modifier.fillMaxWidth().background(c.windowBackgroundSecondary).padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EditorButton(FluentIcons.Close, stringResource(R.string.viewer_close), ::close)
                Text(
                    file.name + if (dirty) " *" else "",
                    color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                EditorButton(FluentIcons.Undo, stringResource(R.string.undo), ::doUndo, enabled = undo.isNotEmpty())
                EditorButton(FluentIcons.Refresh, stringResource(R.string.editor_redo), ::doRedo, enabled = redo.isNotEmpty())
                if (isMarkdown) EditorButton(FluentIcons.View, stringResource(R.string.editor_preview), { preview = !preview; if (preview) showDiff = false })
                EditorButton(FluentIcons.Compare, stringResource(R.string.editor_changes), { showDiff = !showDiff; if (showDiff) preview = false })
                EditorButton(FluentIcons.Search, stringResource(R.string.editor_find), { findOpen = !findOpen })
                EditorButton(FluentIcons.Forward, stringResource(R.string.editor_goto), { gotoOpen = !gotoOpen })
                EditorButton(FluentIcons.List, stringResource(R.string.editor_wrap), { wrap = !wrap })
                ExplorerDialogButton(stringResource(R.string.editor_save), ::save, enabled = dirty && doc != null)
            }
            if (findOpen) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FluentTextBox(find, { find = it }, placeholder = stringResource(R.string.editor_find), modifier = Modifier.weight(1f).testTag("editor-find"))
                    FluentTextBox(replace, { replace = it }, placeholder = stringResource(R.string.editor_replace_with), modifier = Modifier.weight(1f).testTag("editor-replace"))
                    ExplorerDialogButton(stringResource(R.string.editor_next), { selectMatch() }, enabled = find.isNotEmpty())
                    Text(stringResource(R.string.editor_matches, TextFile.count(value.text, find)), color = c.textSecondary, modifier = Modifier.testTag("editor-find-count"))
                    Box(Modifier.testTag("editor-replace-one")) {
                        ExplorerDialogButton(stringResource(R.string.editor_replace_one), {
                            val r = TextFile.replaceSelected(value.text, value.selection.min, value.selection.max, find, replace)
                            if (r != null) { edit(TextFieldValue(r.first, TextRange(r.second))); selectMatch() } else selectMatch()
                        }, enabled = find.isNotEmpty())
                    }
                    ExplorerDialogButton(stringResource(R.string.editor_replace_all), {
                        val (text, _) = TextFile.replaceAll(value.text, find, replace)
                        edit(TextFieldValue(text, TextRange(0)))
                    }, enabled = find.isNotEmpty())
                }
            }
            if (gotoOpen) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FluentTextBox(gotoLine, { gotoLine = it.filter(Char::isDigit).take(7) }, placeholder = stringResource(R.string.editor_goto_hint), modifier = Modifier.weight(1f).testTag("editor-goto-input"))
                    Box(Modifier.testTag("editor-goto-go")) { ExplorerDialogButton(stringResource(R.string.editor_goto_go), { goToLine() }, enabled = gotoLine.isNotEmpty(), isDefault = true) }
                }
            }
            if (config) Text(stringResource(R.string.editor_config_warning), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp).testTag("editor-config-warning"))
            error?.let { Text(it, color = c.textSecondary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) }
            if (externalChange) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).testTag("editor-external"), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.editor_external), color = androidx.compose.ui.graphics.Color(0xFFD1242F), modifier = Modifier.weight(1f))
                Text(stringResource(R.string.editor_reload), color = c.accent, modifier = Modifier.clickable {
                    runCatching { TextFile.read(file) }.getOrNull()?.let { fresh ->
                        value = TextFieldValue(fresh.text); saved = fresh.text; crlf = fresh.crlf; savedCrlf = fresh.crlf; undo.clear(); redo.clear()
                    }
                    knownModified = file.lastModified(); externalChange = false
                }.testTag("editor-reload"))
                Text(stringResource(R.string.editor_keep_mine), color = c.accent, modifier = Modifier.clickable { knownModified = file.lastModified(); externalChange = false }.testTag("editor-keep"))
            }
            if (doc == null) {
                Text(stringResource(R.string.editor_cannot_open), color = c.textPrimary, modifier = Modifier.padding(16.dp))
            } else if (preview) {
                MarkdownPreview(value.text, Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).testTag("editor-preview"))
            } else if (showDiff) {
                val diff = remember(value.text) { ConfigTools.diff(original, value.text) }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp).testTag("editor-diff")) {
                    if (diff == null) Text(stringResource(R.string.editor_diff_too_big), color = c.textSecondary)
                    else if (diff.none { it.kind != ' ' }) Text(stringResource(R.string.editor_no_changes), color = c.textSecondary, modifier = Modifier.testTag("editor-no-changes"))
                    else diff.forEach { l ->
                        Text(
                            "${l.kind} ${l.text}",
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, textDirection = TextDirection.Content),
                            color = when (l.kind) { '+' -> colors.string; '-' -> androidx.compose.ui.graphics.Color(0xFFD1242F); else -> c.textSecondary },
                            modifier = Modifier.testTag("editor-diff-line"),
                        )
                    }
                }
            } else {
                val style = TextStyle(color = c.textPrimary, fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, textDirection = TextDirection.Content)
                val lines = value.text.count { it == '\n' } + 1
                Row(Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll)) {
                    if (!wrap) {
                        Text(
                            (1..lines).joinToString("\n"),
                            style = style.copy(color = c.textSecondary, textDirection = TextDirection.Ltr),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        )
                    }
                    BasicTextField(
                        value = value,
                        onValueChange = ::edit,
                        onTextLayout = { layout = it },
                        textStyle = style,
                        visualTransformation = highlighter,
                        cursorBrush = SolidColor(c.textPrimary),
                        modifier = Modifier.weight(1f).then(if (wrap) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                            .padding(8.dp)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && ev.key == androidx.compose.ui.input.key.Key.Tab && !ev.isCtrlPressed) {
                                    edit(if (ev.isShiftPressed) LineOps.outdent(value) else LineOps.indent(value)); return@onPreviewKeyEvent true
                                }
                                if (ev.type == androidx.compose.ui.input.key.KeyEventType.KeyDown && ev.isAltPressed && !ev.isCtrlPressed && (ev.key == androidx.compose.ui.input.key.Key.DirectionUp || ev.key == androidx.compose.ui.input.key.Key.DirectionDown)) {
                                    edit(LineOps.moveLine(value, ev.key == androidx.compose.ui.input.key.Key.DirectionUp)); return@onPreviewKeyEvent true
                                }
                                if (ev.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || !ev.isCtrlPressed) return@onPreviewKeyEvent false
                                when {
                                    ev.key == androidx.compose.ui.input.key.Key.Z && !ev.isShiftPressed -> { doUndo(); true }
                                    ev.key == androidx.compose.ui.input.key.Key.Y || (ev.key == androidx.compose.ui.input.key.Key.Z && ev.isShiftPressed) -> { doRedo(); true }
                                    ev.key == androidx.compose.ui.input.key.Key.S -> { if (dirty && doc != null) save(); true }
                                    ev.key == androidx.compose.ui.input.key.Key.F -> { findOpen = !findOpen; true }
                                    ev.key == androidx.compose.ui.input.key.Key.G -> { gotoOpen = !gotoOpen; true }
                                    ev.key == androidx.compose.ui.input.key.Key.D && !ev.isShiftPressed -> { edit(LineOps.duplicate(value)); true }
                                    ev.key == androidx.compose.ui.input.key.Key.K && ev.isShiftPressed -> { edit(LineOps.delete(value)); true }
                                    ev.key == androidx.compose.ui.input.key.Key.B -> { edit(LineOps.jumpToBracket(value)); true }
                                    ev.key == androidx.compose.ui.input.key.Key.L -> { edit(LineOps.selectLine(value)); true }
                                    ev.key == androidx.compose.ui.input.key.Key.Slash -> { edit(LineOps.toggleComment(value, LineOps.commentPrefix(path))); true }
                                    else -> false
                                }
                            }
                            .testTag("editor-text"),
                    )
                }
                Row(Modifier.fillMaxWidth().background(c.windowBackgroundSecondary).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        charset, color = c.accent, style = FluentTheme.typography.caption,
                        modifier = Modifier.clickable {
                            val next = TextFile.ENCODINGS[(TextFile.ENCODINGS.indexOf(charset) + 1) % TextFile.ENCODINGS.size]
                            charset = next
                            // Unedited: read the file again in that encoding. Edited: only the encoding used when saving changes.
                            if (!dirty) runCatching { TextFile.readAs(file, next) }.getOrNull()?.let { value = TextFieldValue(it.text); saved = it.text; undo.clear(); redo.clear() }
                        }.testTag("editor-encoding"),
                    )
                    val words = remember(value.text) { value.text.split(Regex("\\s+")).count { it.isNotEmpty() } }
                    val (ln, col) = TextFile.lineColumn(value.text, value.selection.start)
                    var transformOpen by remember { mutableStateOf(false) }
                    Box {
                        Text("Aa", color = c.accent, style = FluentTheme.typography.caption, modifier = Modifier.clickable { transformOpen = true }.padding(end = 8.dp).testTag("editor-transform"))
                        com.droidexplorer.ui.design.controls.FluentDropdownMenu(expanded = transformOpen, onDismissRequest = { transformOpen = false }) {
                            TextTransforms.Kind.values().forEach { k ->
                                com.droidexplorer.ui.design.controls.FluentMenuItem(stringResource(k.label), { transformOpen = false; edit(TextTransforms.apply(k, value)) }, modifier = Modifier.testTag("transform-" + k.name))
                            }
                        }
                    }
                    Text(stringResource(R.string.editor_trim), color = c.accent, style = FluentTheme.typography.caption, modifier = Modifier.clickable { edit(TextFieldValue(TextCleanup.tidy(value.text), TextRange(0))) }.padding(end = 8.dp).testTag("editor-trim"))
                    Text("A $fontSize", color = c.accent, style = FluentTheme.typography.caption, modifier = Modifier.clickable { fontSize = EditorFont.next(fontSize) }.padding(end = 8.dp).testTag("editor-fontsize"))
                    Text(lang.name.lowercase().replaceFirstChar { it.uppercase() }, color = c.accent, style = FluentTheme.typography.caption, modifier = Modifier.clickable { langPick = Lang.values()[(lang.ordinal + 1) % Lang.values().size] }.padding(end = 8.dp).testTag("editor-lang"))
                    Text(if (crlf) "CRLF" else "LF", color = c.accent, style = FluentTheme.typography.caption, modifier = Modifier.clickable { crlf = !crlf }.padding(end = 8.dp).testTag("editor-eol"))
                    Text("$lines  ·  $words words  ·  Ln $ln, Col $col", color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("editor-position"))
                    Text(
                        stringResource(if (autoSave) R.string.editor_autosave_on else R.string.editor_autosave_off),
                        color = if (autoSave) c.accent else c.textSecondary, style = FluentTheme.typography.caption,
                        modifier = Modifier.clickable { autoSave = !autoSave }.testTag("editor-autosave"),
                    )
                    if (lang == Lang.JSON || lang == Lang.XML || lang == Lang.YAML) Text(
                        problem?.let { "✗ $it" } ?: ("✓ " + stringResource(R.string.editor_valid)),
                        color = if (problem == null) c.textSecondary else androidx.compose.ui.graphics.Color(0xFFD1242F),
                        style = FluentTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("editor-validation"),
                    )
                    backedUp?.takeIf { it.isNotEmpty() }?.let { Text(stringResource(R.string.editor_backup_made, it), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("editor-backup")) }
                }
            }
        }
        if (askClose) {
            ClassicQuestionDialog(
                stringResource(R.string.editor_unsaved_title), stringResource(R.string.editor_unsaved_q, file.name),
                onYes = { save(); if (value.text == saved) { askClose = false; onClose() } else askClose = false },
                onNo = { askClose = false; onClose() },
            )
        }
    }
}

@Composable
private fun EditorButton(icon: FluentIcons, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val c = FluentTheme.colors
    Box(
        Modifier.size(40.dp).clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }.testTag("editor-" + label),
        contentAlignment = Alignment.Center,
    ) { FluentIcon(icon, size = 18.dp, tint = if (enabled) c.textPrimary else c.textDisabled) }
}

/** Text size steps for the editor; one click on the size label moves to the next, wrapping around. */
object EditorFont {
    val SIZES = listOf(12, 14, 16, 20, 24)
    const val DEFAULT = 14
    fun next(current: Int): Int = SIZES.firstOrNull { it > current } ?: SIZES.first()
}

/** One-click tidy-up for text files: no spaces at the end of lines, and a single line break at the end of the file. */
object TextCleanup {
    fun tidy(text: String): String {
        if (text.isEmpty()) return text
        val crlf = text.contains("\r\n")
        val lines = text.replace("\r\n", "\n").split("\n").map { it.trimEnd(' ', '\t') }
        val body = lines.dropLastWhile { it.isEmpty() }.joinToString("\n")
        val out = if (body.isEmpty()) "" else body + "\n"
        return if (crlf) out.replace("\n", "\r\n") else out
    }
}

/** Line shortcuts for the editor (Ctrl+D duplicates the line, Ctrl+Shift+K deletes it). The caret keeps its column. */
object LineOps {
    private fun bounds(text: String, at: Int): Pair<Int, Int> {
        val pos = at.coerceIn(0, text.length)
        val start = text.lastIndexOf('\n', pos - 1).let { if (pos == 0) 0 else it + 1 }
        val end = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
        return start to end
    }

    fun duplicate(v: androidx.compose.ui.text.input.TextFieldValue): androidx.compose.ui.text.input.TextFieldValue {
        val (start, end) = bounds(v.text, v.selection.start)
        val line = v.text.substring(start, end)
        val text = v.text.substring(0, end) + "\n" + line + v.text.substring(end)
        return androidx.compose.ui.text.input.TextFieldValue(text, TextRange(v.selection.start + line.length + 1))
    }

    /** Tab: four spaces at the caret (replacing a selection). */
    fun indent(v: androidx.compose.ui.text.input.TextFieldValue): androidx.compose.ui.text.input.TextFieldValue {
        val a = v.selection.min; val b = v.selection.max
        return androidx.compose.ui.text.input.TextFieldValue(v.text.substring(0, a) + "    " + v.text.substring(b), TextRange(a + 4))
    }

    /** Shift+Tab: takes up to four spaces (or one tab) off the start of the current line. */
    fun outdent(v: androidx.compose.ui.text.input.TextFieldValue): androidx.compose.ui.text.input.TextFieldValue {
        val (start, _) = bounds(v.text, v.selection.start)
        val lead = v.text.substring(start).takeWhile { it == ' ' || it == '\t' }
        val cut = if (lead.startsWith("\t")) 1 else lead.takeWhile { it == ' ' }.length.coerceAtMost(4)
        if (cut == 0) return v
        return androidx.compose.ui.text.input.TextFieldValue(v.text.removeRange(start, start + cut), TextRange((v.selection.start - cut).coerceAtLeast(start)))
    }

    /** Alt+Up / Alt+Down: swaps the current line with its neighbour; the caret stays on the moved line. */
    fun moveLine(v: androidx.compose.ui.text.input.TextFieldValue, up: Boolean): androidx.compose.ui.text.input.TextFieldValue {
        val (start, end) = bounds(v.text, v.selection.start)
        val col = v.selection.start - start
        if (up) {
            if (start == 0) return v
            val (ps, pe) = bounds(v.text, start - 1)
            val text = v.text.substring(0, ps) + v.text.substring(start, end) + "\n" + v.text.substring(ps, pe) + v.text.substring(end)
            return androidx.compose.ui.text.input.TextFieldValue(text, TextRange(ps + col))
        }
        if (end >= v.text.length) return v
        val (ns, ne) = bounds(v.text, end + 1)
        val text = v.text.substring(0, start) + v.text.substring(ns, ne) + "\n" + v.text.substring(start, end) + v.text.substring(ne)
        return androidx.compose.ui.text.input.TextFieldValue(text, TextRange(start + (ne - ns) + 1 + col))
    }

    /** Ctrl+L: selects the whole current line. */
    fun selectLine(v: androidx.compose.ui.text.input.TextFieldValue): androidx.compose.ui.text.input.TextFieldValue {
        val (start, end) = bounds(v.text, v.selection.start)
        return androidx.compose.ui.text.input.TextFieldValue(v.text, TextRange(start, end))
    }

    /** Index of the bracket matching the one at [pos], or -1 when there is none. */
    fun matchingBracket(text: String, pos: Int): Int {
        if (pos !in text.indices) return -1
        val open = "([{"; val close = ")]}"
        val c = text[pos]
        val forward = open.indexOf(c)
        val back = close.indexOf(c)
        if (forward < 0 && back < 0) return -1
        var depth = 0
        if (forward >= 0) {
            for (i in pos until text.length) {
                if (text[i] == c) depth++ else if (text[i] == close[forward]) { depth--; if (depth == 0) return i }
            }
        } else {
            for (i in pos downTo 0) {
                if (text[i] == c) depth++ else if (text[i] == open[back]) { depth--; if (depth == 0) return i }
            }
        }
        return -1
    }

    /** Ctrl+B: jumps the caret to the bracket matching the one at or just before it. */
    fun jumpToBracket(v: androidx.compose.ui.text.input.TextFieldValue): androidx.compose.ui.text.input.TextFieldValue {
        val at = v.selection.start
        for (p in intArrayOf(at, at - 1)) {
            val m = matchingBracket(v.text, p)
            if (m >= 0) return androidx.compose.ui.text.input.TextFieldValue(v.text, TextRange(if (m > p) m + 1 else m))
        }
        return v
    }

    /** The comment marker for a file name: # for scripts and config files, // for everything else. */
    fun commentPrefix(name: String): String =
        if (name.substringAfterLast('.', "").lowercase() in setOf("py", "sh", "yml", "yaml", "conf", "ini", "properties", "toml", "cfg", "env")) "# " else "// "

    /** Ctrl+/: comments the current line, or removes the comment marker when it is already there. */
    fun toggleComment(v: androidx.compose.ui.text.input.TextFieldValue, prefix: String): androidx.compose.ui.text.input.TextFieldValue {
        val (start, end) = bounds(v.text, v.selection.start)
        val line = v.text.substring(start, end)
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val body = line.substring(indent.length)
        val (newBody, delta) = when {
            body.startsWith(prefix) -> body.removePrefix(prefix) to -prefix.length
            body.startsWith(prefix.trimEnd()) -> body.removePrefix(prefix.trimEnd()) to -prefix.trimEnd().length
            else -> (prefix + body) to prefix.length
        }
        return androidx.compose.ui.text.input.TextFieldValue(v.text.substring(0, start) + indent + newBody + v.text.substring(end), TextRange((v.selection.start + delta).coerceAtLeast(start)))
    }

    fun delete(v: androidx.compose.ui.text.input.TextFieldValue): androidx.compose.ui.text.input.TextFieldValue {
        val (start, end) = bounds(v.text, v.selection.start)
        val text = when {
            end < v.text.length -> v.text.removeRange(start, end + 1)
            start > 0 -> v.text.removeRange(start - 1, end)
            else -> ""
        }
        return androidx.compose.ui.text.input.TextFieldValue(text, TextRange(start.coerceAtMost(text.length)))
    }
}

/** Pressing Enter keeps the indentation (spaces or tabs) of the line you were on. */
object AutoIndent {
    fun apply(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
        val caret = new.selection.start
        if (new.text.length != old.text.length + 1 || !new.selection.collapsed || caret < 1 || new.text[caret - 1] != '\n') return new
        if (new.text.removeRange(caret - 1, caret) != old.text) return new
        val lineStart = new.text.lastIndexOf('\n', caret - 2) + 1
        val indent = new.text.substring(lineStart, caret - 1).takeWhile { it == ' ' || it == '\t' }
        if (indent.isEmpty()) return new
        return TextFieldValue(new.text.substring(0, caret) + indent + new.text.substring(caret), TextRange(caret + indent.length))
    }
}

/** Quick rewrites for the editor: upper/lower case, sort lines, remove repeated lines. They work on the selection, or on the whole text when nothing is selected. */
object TextTransforms {
    enum class Kind(val label: Int) {
        UPPER(R.string.tt_upper), LOWER(R.string.tt_lower), SORT(R.string.tt_sort), UNIQUE(R.string.tt_unique), TRIM(R.string.tt_trim), REVERSE(R.string.tt_reverse), NOBLANK(R.string.tt_noblank), NUMBER(R.string.tt_number), TABS(R.string.tt_tabs), TRIMLINES(R.string.tt_trimlines), TITLE(R.string.tt_title), JOIN(R.string.tt_join), SWAP(R.string.tt_swap), SORTDESC(R.string.tt_sortdesc)
    }

    fun apply(kind: Kind, v: TextFieldValue): TextFieldValue {
        val whole = v.selection.collapsed
        val a = if (whole) 0 else v.selection.min
        val b = if (whole) v.text.length else v.selection.max
        val part = v.text.substring(a, b)
        val out = when (kind) {
            Kind.UPPER -> part.uppercase()
            Kind.LOWER -> part.lowercase()
            Kind.SORT -> mapLines(part) { it.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { l -> l }) }
            Kind.UNIQUE -> mapLines(part) { it.distinct() }
            Kind.SORTDESC -> mapLines(part) { it.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { l -> l }) }
            Kind.SWAP -> part.map { c -> if (c.isUpperCase()) c.lowercaseChar() else if (c.isLowerCase()) c.uppercaseChar() else c }.joinToString("")
            Kind.JOIN -> part.trimEnd('\n').split("\n").joinToString(" ") + (if (part.endsWith("\n")) "\n" else "")
            Kind.TITLE -> Regex("(^|\\s)(\\p{L})").replace(part) { m -> m.groupValues[1] + m.groupValues[2].uppercase() }
            Kind.TRIMLINES -> mapLines(part) { it.map { l -> l.trim() } }
            Kind.TABS -> part.replace("\t", "    ")
            Kind.NUMBER -> mapLines(part) { it.mapIndexed { i, l -> "${i + 1}. $l" } }
            Kind.NOBLANK -> mapLines(part) { it.filter { l -> l.isNotBlank() } }
            Kind.REVERSE -> mapLines(part) { it.reversed() }
            Kind.TRIM -> mapLines(part) { it.map { l -> l.trimEnd() } }
        }
        return TextFieldValue(v.text.substring(0, a) + out + v.text.substring(b), TextRange(a + out.length))
    }

    private fun mapLines(text: String, f: (List<String>) -> List<String>): String {
        val trailing = text.endsWith("\n")
        val lines = (if (trailing) text.dropLast(1) else text).split("\n")
        return f(lines).joinToString("\n") + if (trailing) "\n" else ""
    }
}
