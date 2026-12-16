package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerDialogHeading
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.controls.FluentTextBox

/**
 * "Rename multiple items": rules at the top, and a preview of every old and new name below. Nothing is renamed until
 * the preview shows no problem and OK is pressed.
 */
@Composable
fun BulkRenameDialog(
    items: List<StorageItem>,
    siblings: Map<String, Set<String>>,
    onApply: (List<RenamePlan>) -> Unit,
    onClose: () -> Unit,
) {
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var matchCase by remember { mutableStateOf(false) }
    var regex by remember { mutableStateOf(false) }
    var removeFirst by remember { mutableStateOf("") }
    var removeLast by remember { mutableStateOf("") }
    var letters by remember { mutableStateOf(LetterCase.KEEP) }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var numbering by remember { mutableStateOf(false) }
    var numberAtEnd by remember { mutableStateOf(false) }
    var numberStart by remember { mutableStateOf("1") }
    var numberDigits by remember { mutableStateOf("1") }
    var dating by remember { mutableStateOf(false) }
    var dateAtEnd by remember { mutableStateOf(false) }
    val c = FluentTheme.colors

    val rules = BulkRenameRules(
        find = find, replace = replace, matchCase = matchCase, regex = regex,
        removeFirst = removeFirst.toIntOrNull() ?: 0, removeLast = removeLast.toIntOrNull() ?: 0,
        letterCase = letters, prefix = prefix, suffix = suffix,
        number = if (!numbering) Spot.OFF else if (numberAtEnd) Spot.END else Spot.START,
        numberStart = numberStart.toIntOrNull() ?: 1, numberDigits = numberDigits.toIntOrNull() ?: 1,
        date = if (!dating) Spot.OFF else if (dateAtEnd) Spot.END else Spot.START,
    )
    val plans = remember(items, siblings, rules) { BulkRename.plan(items, rules, siblings) }
    val canApply = BulkRename.canApply(plans)
    val changed = plans.count { it.status == PlanStatus.OK }

    ExplorerDialog(
        title = stringResource(R.string.bulk_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.bulk_apply), { onApply(plans) }, isDefault = true, enabled = canApply)
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
        },
    ) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ExplorerDialogHeading(stringResource(R.string.bulk_heading, items.size))
            Row(Modifier.fillMaxWidth()) {
                FluentTextBox(find, { find = it }, Modifier.weight(1f).testTag("bulk-find"), placeholder = stringResource(R.string.bulk_find))
                Spacer(Modifier.width(8.dp))
                FluentTextBox(replace, { replace = it }, Modifier.weight(1f).testTag("bulk-replace"), placeholder = stringResource(R.string.bulk_replace))
            }
            FluentCheckBox(matchCase, { matchCase = it }, label = stringResource(R.string.bulk_match_case), modifier = Modifier.testTag("bulk-match-case"))
            FluentCheckBox(regex, { regex = it }, label = stringResource(R.string.bulk_regex), modifier = Modifier.testTag("bulk-regex"))
            Row(Modifier.fillMaxWidth()) {
                FluentTextBox(removeFirst, { removeFirst = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f).testTag("bulk-remove-first"),
                    placeholder = stringResource(R.string.bulk_remove_first), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Spacer(Modifier.width(8.dp))
                FluentTextBox(removeLast, { removeLast = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f).testTag("bulk-remove-last"),
                    placeholder = stringResource(R.string.bulk_remove_last), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FluentCheckBox(letters == LetterCase.LOWER, { letters = if (it) LetterCase.LOWER else LetterCase.KEEP }, label = stringResource(R.string.bulk_lower), modifier = Modifier.testTag("bulk-lower"))
                FluentCheckBox(letters == LetterCase.UPPER, { letters = if (it) LetterCase.UPPER else LetterCase.KEEP }, label = stringResource(R.string.bulk_upper), modifier = Modifier.testTag("bulk-upper"))
                FluentCheckBox(letters == LetterCase.WORDS, { letters = if (it) LetterCase.WORDS else LetterCase.KEEP }, label = stringResource(R.string.bulk_words), modifier = Modifier.testTag("bulk-words"))
            }
            Row(Modifier.fillMaxWidth()) {
                FluentTextBox(prefix, { prefix = it }, Modifier.weight(1f).testTag("bulk-prefix"), placeholder = stringResource(R.string.bulk_prefix))
                Spacer(Modifier.width(8.dp))
                FluentTextBox(suffix, { suffix = it }, Modifier.weight(1f).testTag("bulk-suffix"), placeholder = stringResource(R.string.bulk_suffix))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FluentCheckBox(numbering, { numbering = it }, label = stringResource(R.string.bulk_number), modifier = Modifier.testTag("bulk-number"))
                if (numbering) {
                    FluentCheckBox(numberAtEnd, { numberAtEnd = it }, label = stringResource(R.string.bulk_at_end), modifier = Modifier.testTag("bulk-number-end"))
                }
            }
            if (numbering) Row(Modifier.fillMaxWidth()) {
                FluentTextBox(numberStart, { numberStart = it.filter(Char::isDigit).take(6) }, Modifier.weight(1f).testTag("bulk-number-start"),
                    placeholder = stringResource(R.string.bulk_number_start), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Spacer(Modifier.width(8.dp))
                FluentTextBox(numberDigits, { numberDigits = it.filter(Char::isDigit).take(1) }, Modifier.weight(1f).testTag("bulk-number-digits"),
                    placeholder = stringResource(R.string.bulk_number_digits), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FluentCheckBox(dating, { dating = it }, label = stringResource(R.string.bulk_date), modifier = Modifier.testTag("bulk-date"))
                if (dating) FluentCheckBox(dateAtEnd, { dateAtEnd = it }, label = stringResource(R.string.bulk_at_end), modifier = Modifier.testTag("bulk-date-end"))
            }

            Text(stringResource(R.string.bulk_preview, changed), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("bulk-summary"))
            plans.forEach { p ->
                val problem = when (p.status) {
                    PlanStatus.INVALID -> stringResource(R.string.bulk_invalid)
                    PlanStatus.DUPLICATE -> stringResource(R.string.bulk_duplicate)
                    PlanStatus.EXISTS -> stringResource(R.string.bulk_exists)
                    else -> null
                }
                Column(Modifier.fillMaxWidth().testTag("bulk-row")) {
                    Text(p.item.name, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = FluentTheme.typography.caption)
                    Text(
                        "→ " + (if (p.status == PlanStatus.UNCHANGED) stringResource(R.string.bulk_unchanged) else p.newName) + (problem?.let { "   ($it)" } ?: ""),
                        color = if (problem != null) c.critical else c.textPrimary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = FluentTheme.typography.body,
                    )
                }
            }
        }
    }
}
