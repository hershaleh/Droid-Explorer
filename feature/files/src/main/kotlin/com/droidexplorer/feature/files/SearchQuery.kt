package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * What the search box understands, modelled on Windows search syntax (without any indexing):
 *  - words: every word must be in the name; `a OR b` accepts either; `"two words"` keeps them together; `-word` excludes
 *  - `kind:` folder, image, video, audio, document, pdf, text, archive, app
 *  - `ext:` a file extension, for example `ext:txt`
 *  - `size:` `>10mb`, `<500kb`, or a Windows size name: tiny small medium large huge gigantic
 *  - `path:` (or `folder:`) a word that must be in the folders above the item, for example `path:WhatsApp kind:image`
 *  - `content:` words that must appear inside the file (text files, Word .docx and .odt), for example `content:"budget"`
 *  - `regex:` (or `re:`) a regular expression the name must contain a match for, e.g. `re:^IMG_\\d{4}`
 *  - `modified:` (or `date:`) today, yesterday, thisweek, lastweek, thismonth, lastmonth, thisyear, lastyear,
 *    a date such as `2026-11-29`, or `>2026-01-01` / `<2026-06-30`
 * The same words in Hebrew work as well (סוג, גודל, שונה, סיומת, תמונה, היום...).
 */
class SearchQuery private constructor(
    private val clauses: List<List<Term>>,
    private val excluded: List<Term>,
    private val kinds: List<(StorageItem) -> Boolean>?,
    private val extensions: Set<String>?,
    private val minSize: Long?,
    private val maxSize: Long?,
    private val from: Long?,
    private val until: Long?,
    /** Words that must all appear inside the file (`content:`); checked separately by [ContentSearch]. */
    val contentTerms: List<String> = emptyList(),
    /** Labels (`tag:`) the item must carry, all of them; [tagsOf] says which labels an item has. */
    private val tagTerms: List<String> = emptyList(),
    private val tagsOf: (String) -> List<String> = { emptyList() },
    /** Words (`path:`) that must all be in the folder part of the item's location, name excluded. */
    private val pathTerms: List<Term> = emptyList(),
    /** Patterns (`regex:`) the name must match anywhere in it, ignoring case. A pattern that is not valid never matches. */
    private val patterns: List<Regex?> = emptyList(),
) {
    val needsContent: Boolean get() = contentTerms.isNotEmpty()

    val isEmpty: Boolean
        get() = clauses.isEmpty() && excluded.isEmpty() && kinds == null && extensions == null &&
            minSize == null && maxSize == null && from == null && until == null && contentTerms.isEmpty() && tagTerms.isEmpty() && pathTerms.isEmpty() && patterns.isEmpty()

    fun matches(item: StorageItem): Boolean {
        val name = item.name
        if (contentTerms.isNotEmpty() && item.isDirectory) return false
        if (excluded.any { it.test(name) }) return false
        if (patterns.isNotEmpty() && !patterns.all { it != null && it.containsMatchIn(name) }) return false
        if (!clauses.all { alternatives -> alternatives.any { it.test(name) } }) return false
        kinds?.let { tests -> if (tests.none { it(item) }) return false }
        extensions?.let { if (item.isDirectory || item.name.substringAfterLast('.', "").lowercase() !in it) return false }
        if (minSize != null || maxSize != null) {
            if (item.isDirectory) return false
            if (minSize != null && item.sizeBytes < minSize) return false
            if (maxSize != null && item.sizeBytes >= maxSize) return false
        }
        if (pathTerms.isNotEmpty()) {
            val folder = item.path.substringBeforeLast('/', "")
            if (!pathTerms.all { it.test(folder) }) return false
        }
        if (tagTerms.isNotEmpty()) {
            val have = tagsOf(item.path)
            if (!tagTerms.all { t -> have.any { it.equals(t, ignoreCase = true) } }) return false
        }
        if (from != null && item.modifiedMillis < from) return false
        if (until != null && item.modifiedMillis >= until) return false
        return true
    }

    /**
     * A word of the name search. Letters are compared without case, accents and Hebrew points, and with Hebrew final
     * letters equal to the normal ones. `*` (any text) and `?` (one character) work like in Windows: `IMG_*.jpg` must match
     * the whole name, while a plain word may be anywhere in it.
     */
    class Term(raw: String) {
        private val folded = fold(raw)
        private val glob: Regex? = if (raw.contains('*') || raw.contains('?'))
            Regex(folded.map { when (it) { '*' -> ".*"; '?' -> "."; else -> Regex.escape(it.toString()) } }.joinToString(""), RegexOption.DOT_MATCHES_ALL) else null
        fun test(name: String): Boolean { val n = fold(name); return if (glob != null) glob.matches(n) else n.contains(folded) }
    }

    companion object {
        private val finals = mapOf('ך' to 'כ', 'ם' to 'מ', 'ן' to 'נ', 'ף' to 'פ', 'ץ' to 'צ')

        /** Lower case, without accents and Hebrew points, final Hebrew letters as normal ones. */
        fun fold(s: String): String {
            if (s.all { it.code < 128 }) return s.lowercase()
            val d = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
            val sb = StringBuilder(d.length)
            for (ch in d) {
                val type = Character.getType(ch)
                if (type == Character.NON_SPACING_MARK.toInt() || type == Character.COMBINING_SPACING_MARK.toInt() || ch.code in 0x0591..0x05C7) continue
                sb.append(finals[ch] ?: ch.lowercaseChar())
            }
            return sb.toString()
        }

        private val tokenPattern = Regex("""[^\s":]*:?-?"[^"]*"|\S+""")

        private val keyAliases = mapOf(
            "kind" to "kind", "type" to "kind", "סוג" to "kind",
            "size" to "size", "גודל" to "size",
            "modified" to "modified", "date" to "modified", "datemodified" to "modified", "שונה" to "modified", "תאריך" to "modified",
            "ext" to "ext", "extension" to "ext", "סיומת" to "ext",
            "content" to "content", "contents" to "content", "תוכן" to "content",
            "path" to "path", "folder" to "path", "נתיב" to "path", "בתיקייה" to "path",
            "regex" to "regex", "re" to "regex", "ביטוי" to "regex",
            "tag" to "tag", "tags" to "tag", "label" to "tag", "תגית" to "tag", "תגיות" to "tag",
        )

        val textExtensions = setOf("txt", "md", "log", "csv", "json", "xml", "html", "htm", "css", "js", "kt", "java", "py", "c", "cpp", "h", "sh", "ini", "yml", "yaml")

        private fun tokens(text: String) = tokenPattern.findAll(text).map { it.value }.toList()

        private fun unquote(s: String) = s.trim().removeSurrounding("\"")

        /** The filter name a token belongs to ("kind", "size", "modified", "ext"), or null for ordinary words. */
        private fun keyOf(token: String): String? {
            val i = token.indexOf(':')
            if (i <= 0) return null
            return keyAliases[token.substring(0, i).lowercase()]
        }

        /** [text] with the [key] filter set to [value] (replacing an earlier one); null [value] removes it. */
        fun withFilter(text: String, key: String, value: String?): String {
            val kept = tokens(text).filter { keyOf(it) != key }
            return (if (value == null) kept else kept + "$key:$value").joinToString(" ")
        }

        /** True when [text] already has a [key] filter equal to [value]; for the check marks in the options menu. */
        fun hasFilter(text: String, key: String, value: String) =
            tokens(text).any { keyOf(it) == key && unquote(it.substringAfter(':')).equals(value, ignoreCase = true) }

        /**
         * Earlier searches ("folder<TAB>query" entries) worth offering while [text] is being typed: their query contains
         * what was typed but is not identical to it. Each query appears once, best (earliest in [entries]) first.
         */
        fun suggestions(text: String, entries: List<String>, limit: Int = 5): List<String> {
            val typed = text.trim()
            if (typed.isEmpty()) return emptyList()
            return entries.filter { e ->
                val q = e.substringAfter('\t', "").trim()
                q.contains(typed, ignoreCase = true) && !q.equals(typed, ignoreCase = true)
            }.distinctBy { it.substringAfter('\t', "").trim().lowercase() }.take(limit)
        }

        /** Turns every plain word of [text] into a `content:` search (the "search in file contents" menu item). */
        fun asContentSearch(text: String): String =
            tokens(text).joinToString(" ") { t ->
                if (keyOf(t) != null || t.startsWith("-") || t.equals("OR", true) || t == "או") t
                else "content:" + (if (t.startsWith("\"")) t else "\"$t\"")
            }

        fun parse(text: String, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(), tagsOf: (String) -> List<String> = { emptyList() }): SearchQuery {
            val clauses = mutableListOf<MutableList<Term>>()
            val excluded = mutableListOf<Term>()
            var kinds: MutableList<(StorageItem) -> Boolean>? = null
            var extensions: MutableSet<String>? = null
            var minSize: Long? = null
            var maxSize: Long? = null
            var from: Long? = null
            var until: Long? = null
            val content = mutableListOf<String>()
            val tagWords = mutableListOf<String>()
            val pathWords = mutableListOf<Term>()
            val patterns = mutableListOf<Regex?>()
            var orNext = false
            for (token in tokens(text)) {
                if (token.equals("OR", ignoreCase = true) || token == "או") { orNext = clauses.isNotEmpty(); continue }
                val key = keyOf(token)
                val value = if (key != null) unquote(token.substringAfter(':')) else ""
                when {
                    token.startsWith("-") && token.length > 1 && key == null -> excluded += Term(unquote(token.substring(1)))
                    key == "kind" -> (kinds ?: mutableListOf<(StorageItem) -> Boolean>().also { kinds = it }) += kindTest(value)
                    key == "content" -> if (value.isNotEmpty()) content += value
                    key == "tag" -> if (value.isNotEmpty()) tagWords += value
                    key == "path" -> if (value.isNotEmpty()) pathWords += Term(value)
                    key == "regex" -> if (value.isNotEmpty()) patterns += runCatching { Regex(value, RegexOption.IGNORE_CASE) }.getOrNull()
                    key == "ext" -> (extensions ?: mutableSetOf<String>().also { extensions = it }) += value.trimStart('.').lowercase()
                    key == "size" -> sizeRange(value)?.let { (lo, hi) -> minSize = lo; maxSize = hi }
                    key == "modified" -> dateRange(value, now, zone)?.let { (a, b) -> from = a; until = b }
                    else -> {
                        val word = unquote(token)
                        if (word.isEmpty()) continue
                        val term = Term(word)
                        if (orNext && clauses.isNotEmpty()) clauses.last() += term else clauses += mutableListOf(term)
                        orNext = false
                    }
                }
            }
            return SearchQuery(clauses, excluded, kinds, extensions, minSize, maxSize, from, until, content, tagWords, tagsOf, pathWords, patterns)
        }

        private fun kindTest(value: String): (StorageItem) -> Boolean {
            fun kind(vararg k: ItemKind): (StorageItem) -> Boolean = { item -> ItemMapping.kindOf(item) in k }
            return when (value.lowercase()) {
                "folder", "folders", "תיקייה", "תיקיה", "תיקיות" -> kind(ItemKind.Folder)
                "image", "images", "picture", "pictures", "photo", "תמונה", "תמונות" -> kind(ItemKind.Image)
                "video", "videos", "movie", "וידאו", "סרטון", "סרטונים" -> kind(ItemKind.Video)
                "audio", "music", "song", "שמע", "מוזיקה", "שיר" -> kind(ItemKind.Audio)
                "document", "documents", "doc", "מסמך", "מסמכים" -> kind(ItemKind.Document, ItemKind.Pdf)
                "pdf" -> kind(ItemKind.Pdf)
                "archive", "archives", "zip", "ארכיון", "ארכיונים" -> kind(ItemKind.Zip)
                "app", "apps", "apk", "אפליקציה" -> kind(ItemKind.Apk)
                "text", "code", "טקסט" -> { item -> !item.isDirectory && item.name.substringAfterLast('.', "").lowercase() in textExtensions }
                else -> { _ -> false }
            }
        }

        private const val KB = 1024L
        private const val MB = KB * 1024
        private const val GB = MB * 1024

        private fun sizeRange(value: String): Pair<Long?, Long?>? {
            if (value.contains("..")) {
                val lo = sizeRange(value.substringBefore("..").trim().ifEmpty { return null })?.first
                val hi = sizeRange(value.substringAfter("..").trim().ifEmpty { return null })?.second
                return if (lo != null && hi != null) lo to hi else null
            }
            when (value.lowercase()) {
                "empty", "ריק" -> return 0L to 1L
                "tiny" -> return 1L to 10 * KB
                "small" -> return 10 * KB to 100 * KB
                "medium" -> return 100 * KB to MB
                "large" -> return MB to 16 * MB
                "huge" -> return 16 * MB to 128 * MB
                "gigantic" -> return 128 * MB to null
            }
            val m = Regex("""^(>=|<=|>|<|=)?(\d+(?:\.\d+)?)\s*(b|kb|mb|gb|tb)?$""", RegexOption.IGNORE_CASE).find(value.trim()) ?: return null
            val unit = when (m.groupValues[3].lowercase()) { "kb" -> KB; "mb" -> MB; "gb" -> GB; "tb" -> GB * 1024; else -> 1L }
            val n = (m.groupValues[2].toDouble() * unit).toLong()
            return when (m.groupValues[1]) {
                ">" -> (n + 1) to null
                ">=" -> n to null
                "<" -> null to n
                "<=" -> null to (n + 1)
                else -> n to (n + 1)
            }
        }

        private fun dateRange(value: String, now: Long, zone: ZoneId): Pair<Long?, Long?>? {
            if (value.contains("..")) {
                val lo = dateRange(value.substringBefore("..").trim().ifEmpty { return null }, now, zone)?.first
                val hi = dateRange(value.substringAfter("..").trim().ifEmpty { return null }, now, zone)?.second
                return if (lo != null && hi != null) lo to hi else null
            }
            fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val weekStart = today.with(TemporalAdjusters.previousOrSame(firstDayOfWeek()))
            when (value.lowercase()) {
                "today", "היום" -> return ms(today) to ms(today.plusDays(1))
                "yesterday", "אתמול" -> return ms(today.minusDays(1)) to ms(today)
                "thisweek", "השבוע" -> return ms(weekStart) to ms(weekStart.plusDays(7))
                "lastweek", "שבועשעבר" -> return ms(weekStart.minusDays(7)) to ms(weekStart)
                "thismonth", "החודש" -> return ms(today.withDayOfMonth(1)) to ms(today.withDayOfMonth(1).plusMonths(1))
                "lastmonth", "חודששעבר" -> return ms(today.withDayOfMonth(1).minusMonths(1)) to ms(today.withDayOfMonth(1))
                "thisyear", "השנה" -> return ms(today.withDayOfYear(1)) to ms(today.withDayOfYear(1).plusYears(1))
                "lastyear", "שנהשעברה" -> return ms(today.withDayOfYear(1).minusYears(1)) to ms(today.withDayOfYear(1))
            }
            val m = Regex("""^(>=|<=|>|<|=)?(\d{4}-\d{2}-\d{2})$""").find(value.trim()) ?: return null
            val day = runCatching { LocalDate.parse(m.groupValues[2]) }.getOrNull() ?: return null
            return when (m.groupValues[1]) {
                ">" -> ms(day.plusDays(1)) to null
                ">=" -> ms(day) to null
                "<" -> null to ms(day)
                "<=" -> null to ms(day.plusDays(1))
                else -> ms(day) to ms(day.plusDays(1))
            }
        }

        private fun firstDayOfWeek(): DayOfWeek =
            java.time.temporal.WeekFields.of(Locale.getDefault()).firstDayOfWeek
    }
}
