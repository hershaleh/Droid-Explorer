package com.droidexplorer.storage.network

/** A tiny JSON reader/writer (objects, arrays, strings, numbers, booleans, null) so no extra library is needed. */
object MiniJson {
    fun parse(text: String): Any? = Reader(text).run { val v = value(); ws(); if (i != s.length) error("extra text"); v }

    @Suppress("UNCHECKED_CAST")
    fun obj(v: Any?): Map<String, Any?> = (v as? Map<String, Any?>) ?: emptyMap()

    @Suppress("UNCHECKED_CAST")
    fun list(v: Any?): List<Any?> = (v as? List<Any?>) ?: emptyList()

    fun quote(s: String): String = buildString {
        append('"')
        for (ch in s) when {
            ch == '"' -> append("\\\"")
            ch == '\\' -> append("\\\\")
            ch == '\n' -> append("\\n")
            ch == '\r' -> append("\\r")
            ch == '\t' -> append("\\t")
            ch < ' ' -> append("\\u%04x".format(ch.code))
            else -> append(ch)
        }
        append('"')
    }

    /** Writes a map of strings, numbers, booleans, nulls, lists and maps. */
    fun write(v: Any?): String = when (v) {
        null -> "null"
        is String -> quote(v)
        is Number, is Boolean -> v.toString()
        is Map<*, *> -> v.entries.joinToString(",", "{", "}") { quote(it.key.toString()) + ":" + write(it.value) }
        is List<*> -> v.joinToString(",", "[", "]") { write(it) }
        else -> quote(v.toString())
    }

    private class Reader(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun error(m: String): Nothing = throw IllegalArgumentException("JSON: $m at $i")

        fun value(): Any? {
            ws()
            if (i >= s.length) error("end")
            return when (val c = s[i]) {
                '{' -> { i++; val m = LinkedHashMap<String, Any?>(); ws()
                    if (s[i] == '}') { i++; return m }
                    while (true) { ws(); val k = string(); ws(); if (s[i++] != ':') error("colon"); m[k] = value(); ws()
                        when (s[i++]) { ',' -> continue; '}' -> return m; else -> error("object") } }
                    @Suppress("UNREACHABLE_CODE") m }
                '[' -> { i++; val l = ArrayList<Any?>(); ws()
                    if (s[i] == ']') { i++; return l }
                    while (true) { l += value(); ws(); when (s[i++]) { ',' -> continue; ']' -> return l; else -> error("array") } }
                    @Suppress("UNREACHABLE_CODE") l }
                '"' -> string()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) number() else error("unexpected '$c'")
            }
        }

        fun lit(word: String, v: Any?): Any? { if (!s.startsWith(word, i)) error("literal"); i += word.length; return v }

        fun number(): Any {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(st, i)
            return t.toLongOrNull() ?: t.toDouble()
        }

        fun string(): String {
            if (s[i] != '"') error("string")
            i++
            val b = StringBuilder()
            while (true) {
                if (i >= s.length) error("unterminated string")
                val c = s[i++]
                if (c == '"') return b.toString()
                if (c != '\\') { b.append(c); continue }
                when (val e = s[i++]) {
                    'n' -> b.append('\n'); 'r' -> b.append('\r'); 't' -> b.append('\t'); 'b' -> b.append('\b'); 'f' -> b.append('\u000c')
                    'u' -> { b.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    else -> b.append(e)
                }
            }
        }
    }
}
