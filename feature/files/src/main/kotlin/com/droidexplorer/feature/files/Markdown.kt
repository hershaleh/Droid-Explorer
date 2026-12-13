package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droidexplorer.ui.design.FluentTheme

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Item(val marker: String, val text: String, val depth: Int) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val lines: List<String>) : MdBlock
    data class Table(val rows: List<List<String>>) : MdBlock
    object Rule : MdBlock
}

/** A small Markdown reader for the preview: headings, lists, quotes, code blocks, simple tables, rules and bold/italic/code in text. */
object Markdown {
    private val bullet = Regex("^(\\s*)([-*+]|\\d+[.)])\\s+(.*)$")
    private val rule = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")
    private val tableSep = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

    fun parse(text: String): List<MdBlock> {
        val lines = text.replace("\r\n", "\n").split('\n')
        val out = ArrayList<MdBlock>(); val para = StringBuilder()
        fun flush() { if (para.isNotBlank()) out += MdBlock.Paragraph(para.toString().trim()); para.clear() }
        var i = 0
        while (i < lines.size) {
            val l = lines[i]
            when {
                l.trimStart().startsWith("```") -> {
                    flush(); val code = ArrayList<String>(); i++
                    while (i < lines.size && !lines[i].trimStart().startsWith("```")) { code += lines[i]; i++ }
                    out += MdBlock.Code(code)
                }
                l.isBlank() -> flush()
                rule.matches(l) -> { flush(); out += MdBlock.Rule }
                l.startsWith("#") && Regex("^#{1,6}\\s+.*").matches(l) -> { flush(); val n = l.takeWhile { it == '#' }.length; out += MdBlock.Heading(n, l.drop(n).trim().trimEnd('#').trim()) }
                l.trimStart().startsWith(">") -> { flush(); out += MdBlock.Quote(l.trimStart().removePrefix(">").trim()) }
                l.contains('|') && i + 1 < lines.size && tableSep.matches(lines[i + 1]) -> {
                    flush(); val rows = ArrayList<List<String>>()
                    fun cells(s: String) = s.trim().trim('|').split('|').map { it.trim() }
                    rows += cells(l); i += 2
                    while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) { rows += cells(lines[i]); i++ }
                    out += MdBlock.Table(rows); continue
                }
                bullet.matches(l) -> { flush(); val m = bullet.find(l)!!; val mk = m.groupValues[2]; out += MdBlock.Item(if (mk[0].isDigit()) mk else "•", m.groupValues[3], m.groupValues[1].length / 2) }
                else -> { if (para.isNotEmpty()) para.append(' '); para.append(l.trim()) }
            }
            i++
        }
        flush()
        return out
    }

    /** Bold, italic and code spans; links keep their text; other characters are kept as they are. */
    fun inline(s: String, code: SpanStyle = SpanStyle(fontFamily = FontFamily.Monospace)): AnnotatedString = buildAnnotatedString {
        var i = 0
        while (i < s.length) {
            fun until(mark: String, from: Int) = s.indexOf(mark, from).takeIf { it > from }
            when {
                s.startsWith("**", i) && until("**", i + 2) != null -> { val e = until("**", i + 2)!!; withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.substring(i + 2, e)) }; i = e + 2 }
                s.startsWith("`", i) && until("`", i + 1) != null -> { val e = until("`", i + 1)!!; withStyle(code) { append(s.substring(i + 1, e)) }; i = e + 1 }
                (s[i] == '*' || s[i] == '_') && !s.startsWith("**", i) && i + 1 < s.length && !s[i + 1].isWhitespace() && until(s[i].toString(), i + 1)?.let { !s[it - 1].isWhitespace() } == true -> { val e = until(s[i].toString(), i + 1)!!; withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(s.substring(i + 1, e)) }; i = e + 1 }
                s[i] == '[' && Regex("^\\[([^\\]]+)]\\(([^)]*)\\)").find(s.substring(i)) != null -> { val m = Regex("^\\[([^\\]]+)]\\(([^)]*)\\)").find(s.substring(i))!!; append(m.groupValues[1]); i += m.value.length }
                else -> { append(s[i]); i++ }
            }
        }
    }
}

@Composable
fun MarkdownPreview(text: String, modifier: Modifier = Modifier) {
    val c = FluentTheme.colors
    val blocks = androidx.compose.runtime.remember(text) { Markdown.parse(text) }
    val base = TextStyle(color = c.textPrimary, fontSize = 15.sp, textDirection = TextDirection.Content)
    val mono = SpanStyle(fontFamily = FontFamily.Monospace, background = c.textSecondary.copy(alpha = 0.15f))
    Column(modifier.padding(12.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        blocks.forEach { b ->
            when (b) {
                is MdBlock.Heading -> Text(Markdown.inline(b.text, mono), style = base.copy(fontSize = (26 - b.level * 2).sp, fontWeight = FontWeight.Bold), modifier = Modifier.testTag("md-h${b.level}"))
                is MdBlock.Paragraph -> Text(Markdown.inline(b.text, mono), style = base, modifier = Modifier.testTag("md-p"))
                is MdBlock.Item -> Text(Markdown.inline(b.marker + " " + b.text, mono), style = base, modifier = Modifier.padding(start = (16 * b.depth).dp).testTag("md-item"))
                is MdBlock.Quote -> Text(Markdown.inline(b.text, mono), style = base.copy(color = c.textSecondary, fontStyle = FontStyle.Italic), modifier = Modifier.padding(start = 12.dp).testTag("md-quote"))
                is MdBlock.Code -> Text(b.lines.joinToString("\n"), style = base.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp, textDirection = TextDirection.Ltr), modifier = Modifier.fillMaxWidth().background(c.textSecondary.copy(alpha = 0.12f)).horizontalScroll(rememberScrollState()).padding(8.dp).testTag("md-code"))
                is MdBlock.Table -> Column(Modifier.horizontalScroll(rememberScrollState()).testTag("md-table")) {
                    b.rows.forEachIndexed { r, row -> Text(row.joinToString("  │  "), style = base.copy(fontWeight = if (r == 0) FontWeight.Bold else FontWeight.Normal, fontFamily = FontFamily.Monospace, fontSize = 13.sp)) }
                }
                MdBlock.Rule -> Text("────────────", color = c.textSecondary)
            }
        }
    }
}
