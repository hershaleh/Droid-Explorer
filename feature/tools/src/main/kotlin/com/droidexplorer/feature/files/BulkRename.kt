package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.NameRules
import com.droidexplorer.storage.api.StorageItem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LetterCase { KEEP, LOWER, UPPER, WORDS }

/** Where an added number or date goes in the name. */
enum class Spot { OFF, START, END }

/** What to do to every name. The extension (".jpg") is never changed. */
data class BulkRenameRules(
    val find: String = "",
    val replace: String = "",
    val matchCase: Boolean = false,
    /** [find] is a regular expression and [replace] may use $1, $2 for its groups; one that is not valid leaves names as they are. */
    val regex: Boolean = false,
    val removeFirst: Int = 0,
    val removeLast: Int = 0,
    val letterCase: LetterCase = LetterCase.KEEP,
    val prefix: String = "",
    val suffix: String = "",
    val number: Spot = Spot.OFF,
    val numberStart: Int = 1,
    val numberDigits: Int = 1,
    val date: Spot = Spot.OFF,
    val datePattern: String = "yyyy-MM-dd",
)

enum class PlanStatus {
    /** Will be renamed. */
    OK,
    /** The new name is the same as the old one. */
    UNCHANGED,
    /** The new name is empty or not allowed. */
    INVALID,
    /** Two items would get the same new name. */
    DUPLICATE,
    /** A different item in that folder already has the new name. */
    EXISTS,
}

class RenamePlan(val item: StorageItem, val newName: String, val status: PlanStatus) {
    val parent: String get() = item.path.substringBeforeLast('/')
    val newPath: String get() = parent + "/" + newName
}

object BulkRename {
    /** Splits "photo.final.jpg" into "photo.final" and ".jpg"; folders and dot-files have no extension. */
    fun split(item: StorageItem): Pair<String, String> {
        val name = item.name
        val dot = name.lastIndexOf('.')
        return if (item.isDirectory || dot <= 0) name to "" else name.substring(0, dot) to name.substring(dot)
    }

    private fun titleCase(s: String): String = buildString {
        var startOfWord = true
        for (ch in s) {
            append(if (startOfWord && ch.isLetter()) ch.uppercaseChar() else if (ch.isLetter()) ch.lowercaseChar() else ch)
            startOfWord = !ch.isLetterOrDigit() && ch != '\''
        }
    }

    /** The new name of one item; [index] is its position (0-based) in the chosen order. */
    fun newName(item: StorageItem, index: Int, r: BulkRenameRules): String {
        val (base0, ext) = split(item)
        var base = base0
        if (r.removeFirst > 0) base = base.drop(r.removeFirst)
        if (r.removeLast > 0) base = base.dropLast(r.removeLast)
        if (r.find.isNotEmpty()) base = if (r.regex) {
            runCatching { Regex(r.find, if (r.matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)).replace(base, r.replace) }.getOrDefault(base)
        } else base.replace(r.find, r.replace, ignoreCase = !r.matchCase)
        base = when (r.letterCase) {
            LetterCase.KEEP -> base
            LetterCase.LOWER -> base.lowercase(Locale.ROOT)
            LetterCase.UPPER -> base.uppercase(Locale.ROOT)
            LetterCase.WORDS -> titleCase(base)
        }
        val number = if (r.number == Spot.OFF) null else (r.numberStart + index).toString().padStart(r.numberDigits.coerceIn(1, 9), '0')
        val date = if (r.date == Spot.OFF) null else runCatching { SimpleDateFormat(r.datePattern, Locale.ROOT).format(Date(item.modifiedMillis)) }.getOrNull()
        val left = listOfNotNull(number.takeIf { r.number == Spot.START }, date.takeIf { r.date == Spot.START }).joinToString(" ")
        val right = listOfNotNull(date.takeIf { r.date == Spot.END }, number.takeIf { r.number == Spot.END }).joinToString(" ")
        val core = buildString {
            if (left.isNotEmpty()) append(left).append(' ')
            append(r.prefix).append(base).append(r.suffix)
            if (right.isNotEmpty()) append(' ').append(right)
        }
        return if (core.isBlank()) "" else core + ext // nothing left of the name: shown as invalid
    }

    /**
     * Previews the whole batch. [siblings] maps a folder path to the names that already exist in it (all of them, not
     * only the selected ones) so a clash with an item that is not being renamed is found before anything is touched.
     */
    fun plan(items: List<StorageItem>, rules: BulkRenameRules, siblings: Map<String, Set<String>>): List<RenamePlan> {
        val names = items.mapIndexed { i, it -> newName(it, i, rules) }
        // Items that keep their name still occupy it; only items that really change give their old name up.
        val leavingPaths = items.filterIndexed { i, it -> names[i] != it.name }.map { it.path }.toSet()
        val taken = HashMap<String, Int>() // folder + lower-case new name -> count among the batch
        items.forEachIndexed { i, it -> taken.merge(it.path.substringBeforeLast('/') + "\u0000" + names[i].lowercase(), 1, Int::plus) }
        return items.mapIndexed { i, item ->
            val name = names[i]
            val parent = item.path.substringBeforeLast('/')
            val status = when {
                name == item.name -> PlanStatus.UNCHANGED
                NameRules.validate(name) != null -> PlanStatus.INVALID
                taken.getValue(parent + "\u0000" + name.lowercase()) > 1 -> PlanStatus.DUPLICATE
                siblings[parent].orEmpty().any { it.equals(name, ignoreCase = true) && (parent + "/" + it) !in leavingPaths } -> PlanStatus.EXISTS
                else -> PlanStatus.OK
            }
            RenamePlan(item, name, status)
        }
    }

    /** True when the batch can be applied as shown: something changes and nothing is wrong. */
    fun canApply(plans: List<RenamePlan>): Boolean =
        plans.any { it.status == PlanStatus.OK } && plans.none { it.status == PlanStatus.INVALID || it.status == PlanStatus.DUPLICATE || it.status == PlanStatus.EXISTS }
}
