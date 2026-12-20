package com.droidexplorer.feature.files

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import java.io.File
import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

enum class Lang { PLAIN, JSON, XML, YAML, INI, SHELL, CLIKE, PYTHON }

/** Colors for the parts of a configuration file. */
data class SyntaxColors(val key: Color, val string: Color, val number: Color, val keyword: Color, val comment: Color) {
    companion object {
        val Light = SyntaxColors(Color(0xFF0B5CAD), Color(0xFF1A7F37), Color(0xFFB35900), Color(0xFF8250DF), Color(0xFF6E7781))
        val Dark = SyntaxColors(Color(0xFF79C0FF), Color(0xFF7EE787), Color(0xFFFFA657), Color(0xFFD2A8FF), Color(0xFF8B949E))
    }
}

/** One line of a comparison: [kind] is ' ' (same), '+' (added) or '-' (removed). */
data class DiffLine(val kind: Char, val text: String)

/** What the config editor adds to the text editor: language, checks, backup, comparison and syntax colors. */
object ConfigTools {
    private val CONFIG_EXT = setOf("json", "xml", "yml", "yaml", "ini", "conf", "cfg", "properties", "toml", "prop", "env", "rc", "service", "list")
    val editableExtras = CONFIG_EXT + setOf("gradle", "kts", "sql", "bat", "cmd", "ps1", "svg", "gitignore")

    fun isConfig(name: String) = name.substringAfterLast('.', "").lowercase() in CONFIG_EXT

    fun langOf(name: String): Lang = when (name.substringAfterLast('.', "").lowercase()) {
        "json" -> Lang.JSON
        "xml", "html", "htm", "svg" -> Lang.XML
        "yml", "yaml" -> Lang.YAML
        "ini", "conf", "cfg", "properties", "toml", "prop", "env", "rc", "service", "list" -> Lang.INI
        "sh", "bat", "cmd" -> Lang.SHELL
        "js", "mjs", "ts", "java", "kt", "kts", "c", "h", "cpp", "hpp", "cc", "cs", "go", "rs", "swift", "php", "dart", "scala", "gradle", "css" -> Lang.CLIKE
        "py" -> Lang.PYTHON
        else -> Lang.PLAIN
    }

    // ---- Checking

    /** A short message ("line 3: ...") when [text] is not well-formed for [lang]; null when it is fine or cannot be checked. */
    fun validate(text: String, lang: Lang): String? = when (lang) {
        Lang.JSON -> if (text.isBlank()) null else JsonCheck(text).run()
        Lang.XML -> if (text.isBlank() || text.trimStart().startsWith("<!DOCTYPE html", ignoreCase = true)) null else checkXml(text)
        Lang.YAML -> text.lineSequence().withIndex().firstOrNull { (_, l) -> l.startsWith("\t") || Regex("^ *\\t").containsMatchIn(l) }?.let { "line ${it.index + 1}: tab used for indentation" }
        else -> null
    }

    private fun checkXml(text: String): String? = try {
        val f = SAXParserFactory.newInstance()
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
        val p = f.newSAXParser()
        val r = p.xmlReader
        r.entityResolver = org.xml.sax.EntityResolver { _, _ -> InputSource(StringReader("")) }
        r.contentHandler = DefaultHandler()
        r.parse(InputSource(StringReader(text)))
        null
    } catch (e: org.xml.sax.SAXParseException) {
        "line ${e.lineNumber}: ${e.message?.substringAfter(": ")?.take(120) ?: "invalid XML"}"
    } catch (e: Exception) { e.message?.take(120) ?: "invalid XML" }

    /** A strict, small JSON checker that reports the line of the first mistake. */
    private class JsonCheck(val s: String) {
        var i = 0
        class Bad(val at: Int, val why: String) : Exception()
        fun run(): String? = try {
            ws(); value(0); ws(); if (i < s.length) throw Bad(i, "unexpected text after the value"); null
        } catch (b: Bad) { "line ${s.take(b.at.coerceAtMost(s.length)).count { it == '\n' } + 1}: ${b.why}" }
        fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }
        fun value(depth: Int) {
            if (depth > 200) throw Bad(i, "nested too deeply")
            if (i >= s.length) throw Bad(i, "unexpected end")
            when (s[i]) {
                '{' -> { i++; ws(); if (peek('}')) { i++; return }
                    while (true) { ws(); string(); ws(); expect(':'); ws(); value(depth + 1); ws(); if (peek(',')) { i++; continue }; expect('}'); return } }
                '[' -> { i++; ws(); if (peek(']')) { i++; return }
                    while (true) { ws(); value(depth + 1); ws(); if (peek(',')) { i++; continue }; expect(']'); return } }
                '"' -> string()
                't' -> word("true"); 'f' -> word("false"); 'n' -> word("null")
                else -> number()
            }
        }
        fun peek(c: Char) = i < s.length && s[i] == c
        fun expect(c: Char) { if (!peek(c)) throw Bad(i, "expected '$c'"); i++ }
        fun word(w: String) { if (!s.startsWith(w, i)) throw Bad(i, "unexpected text"); i += w.length }
        fun string() {
            if (!peek('"')) throw Bad(i, "expected a quoted text")
            i++
            while (i < s.length) {
                val c = s[i]
                when {
                    c == '"' -> { i++; return }
                    c == '\\' -> { if (i + 1 >= s.length) throw Bad(i, "unfinished text"); if (s[i + 1] == 'u') { if (i + 5 >= s.length || !s.substring(i + 2, i + 6).all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) throw Bad(i, "bad \\u escape"); i += 6 } else if (s[i + 1] in "\"\\/bfnrt") i += 2 else throw Bad(i, "bad escape") }
                    c < ' ' -> throw Bad(i, "line break inside a text")
                    else -> i++
                }
            }
            throw Bad(i, "unfinished text")
        }
        fun number() {
            val m = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?").matchAt(s, i) ?: throw Bad(i, "unexpected character '${s[i]}'")
            i += m.value.length
        }
    }

    // ---- Backup

    /** Copies [file] next to itself as name.bak (name.bak2, ... if taken) before it is changed; null if it cannot be copied. */
    fun backupFile(file: File): File? {
        if (!file.isFile) return null
        var dst = File(file.parentFile, file.name + ".bak"); var n = 2
        while (dst.exists()) { dst = File(file.parentFile, file.name + ".bak$n"); n++ }
        return try { file.copyTo(dst); dst } catch (_: java.io.IOException) { null }
    }

    // ---- Comparison

    /** Line-by-line differences between [old] and [new]; null when the texts are too large to compare quickly. */
    fun diff(old: String, new: String): List<DiffLine>? {
        val a = old.split('\n'); val b = new.split('\n')
        var pre = 0
        while (pre < a.size && pre < b.size && a[pre] == b[pre]) pre++
        var suf = 0
        while (suf < a.size - pre && suf < b.size - pre && a[a.size - 1 - suf] == b[b.size - 1 - suf]) suf++
        val x = a.subList(pre, a.size - suf); val y = b.subList(pre, b.size - suf)
        if (x.size.toLong() * y.size > 4_000_000L) return null
        val lcs = Array(x.size + 1) { IntArray(y.size + 1) }
        for (i in x.indices.reversed()) for (j in y.indices.reversed()) lcs[i][j] = if (x[i] == y[j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        val out = ArrayList<DiffLine>()
        a.subList(0, pre).forEach { out.add(DiffLine(' ', it)) }
        var i = 0; var j = 0
        while (i < x.size || j < y.size) {
            when {
                i < x.size && j < y.size && x[i] == y[j] -> { out.add(DiffLine(' ', x[i])); i++; j++ }
                i < x.size && (j == y.size || lcs[i + 1][j] >= lcs[i][j + 1]) -> { out.add(DiffLine('-', x[i])); i++ }
                else -> { out.add(DiffLine('+', y[j])); j++ }
            }
        }
        a.subList(a.size - suf, a.size).forEach { out.add(DiffLine(' ', it)) }
        return out
    }

    // ---- Syntax colors

    private val RX = mapOf(
        "str" to Regex("\"(\\\\.|[^\"\\\\\\n])*\"|'[^'\\n]*'"),
        "num" to Regex("(?<![\\w.])-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?(?![\\w.])"),
        "kw" to Regex("\\b(true|false|null|yes|no|on|off)\\b", RegexOption.IGNORE_CASE),
        "jsonKey" to Regex("\"(\\\\.|[^\"\\\\\\n])*\"(?=\\s*:)"),
        "xmlComment" to Regex("<!--[\\s\\S]*?-->"),
        "xmlTag" to Regex("</?[\\w:.-]+|/?>"),
        "xmlAttr" to Regex("[\\w:.-]+(?==)"),
        "yamlKey" to Regex("(?m)^[ \\t]*(-[ \\t]+)?[\\w.\"'/-]+(?=[ \\t]*:)"),
        "hash" to Regex("(?m)(^|[ \\t])#.*$"),
        "semi" to Regex("(?m)^[ \\t]*[;#].*$"),
        "section" to Regex("(?m)^[ \\t]*\\[[^\\]\\n]*\\]"),
        "iniKey" to Regex("(?m)^[ \\t]*[^=:#;\\s\\[][^=:\\n]*(?=[=:])"),
        "shKw" to Regex("\\b(if|then|else|elif|fi|for|while|do|done|case|esac|function|in|echo|export|exit|return)\\b"),
    )

    /** [text] with colors for [lang]; the same length as the text, so the cursor is unaffected. Skipped for very large files. */
    private val NUM_RX = Regex("\\b\\d+(?:\\.\\d+)?\\b")
    private val STR_RX = Regex("\"(?:[^\"\\\\\\n]|\\\\.)*\"|'(?:[^'\\\\\\n]|\\\\.)*'")
    private val SLASH_COMMENT = Regex("//[^\\n]*|/\\*[\\s\\S]*?\\*/")
    private val HASH_COMMENT = Regex("#[^\\n]*")
    private val CLIKE_KW = Regex("\\b(abstract|as|async|await|break|case|catch|class|const|continue|data|default|do|else|enum|export|extends|false|final|finally|for|fun|function|if|implements|import|in|interface|is|let|new|null|object|override|package|private|protected|public|return|static|struct|super|switch|this|throw|true|try|val|var|void|when|while|yield|fn|impl|mut|pub|use|mod|func|defer|type|int|long|float|double|boolean|string|char|byte)\\b")
    private val PY_KW = Regex("\\b(and|as|assert|async|await|break|class|continue|def|del|elif|else|except|False|finally|for|from|global|if|import|in|is|lambda|None|nonlocal|not|or|pass|raise|return|True|try|while|with|yield)\\b")

    fun highlight(text: String, lang: Lang, colors: SyntaxColors): AnnotatedString {
        if (lang == Lang.PLAIN || text.length > 200_000) return AnnotatedString(text)
        return buildAnnotatedString {
            append(text)
            fun paint(rx: Regex, color: Color) { rx.findAll(text).forEach { addStyle(SpanStyle(color = color), it.range.first, it.range.last + 1) } }
            fun paint(name: String, color: Color) { RX.getValue(name).findAll(text).forEach { addStyle(SpanStyle(color = color), it.range.first, it.range.last + 1) } }
            when (lang) {
                Lang.JSON -> { paint("num", colors.number); paint("kw", colors.keyword); paint("str", colors.string); paint("jsonKey", colors.key) }
                Lang.XML -> { paint("str", colors.string); paint("xmlAttr", colors.key); paint("xmlTag", colors.keyword); paint("xmlComment", colors.comment) }
                Lang.YAML -> { paint("num", colors.number); paint("kw", colors.keyword); paint("str", colors.string); paint("yamlKey", colors.key); paint("hash", colors.comment) }
                Lang.INI -> { paint("num", colors.number); paint("kw", colors.keyword); paint("iniKey", colors.key); paint("section", colors.keyword); paint("semi", colors.comment) }
                Lang.SHELL -> { paint("num", colors.number); paint("str", colors.string); paint("shKw", colors.keyword); paint("hash", colors.comment) }
                Lang.CLIKE -> { paint(NUM_RX, colors.number); paint(CLIKE_KW, colors.keyword); paint(STR_RX, colors.string); paint(SLASH_COMMENT, colors.comment) }
                Lang.PYTHON -> { paint(NUM_RX, colors.number); paint(PY_KW, colors.keyword); paint(STR_RX, colors.string); paint(HASH_COMMENT, colors.comment) }
                Lang.PLAIN -> {}
            }
        }
    }
}
