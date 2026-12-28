package com.droidexplorer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ButtonStyle
import com.droidexplorer.ui.design.controls.FluentButton

/**
 * The first-run guide, in Windows setup style: welcome, language, theme, access to files, start folder, a short tour.
 * Nothing here is mandatory except what the app cannot work without (access to files), and that is asked for only
 * at its own step. [onLanguage] and [onTheme] apply the choice at once; the current step survives the restart a
 * language change causes.
 */
@Composable
fun FirstRunWizard(
    prefs: AppPrefs,
    hasAccess: Boolean,
    onRequestAccess: () -> Unit,
    onLanguage: (String) -> Unit,
    onTheme: (String) -> Unit,
    onFinish: () -> Unit,
    /** How many settings backups were found on the phone, and a way to restore the newest; hidden when there are none. */
    backups: Int = 0,
    onRestore: () -> Boolean = { false },
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var language by rememberSaveable { mutableStateOf(prefs.language) }
    var theme by rememberSaveable { mutableStateOf(prefs.theme) }
    var start by rememberSaveable { mutableStateOf(prefs.startFolder) }
    val last = 5
    var restoreResult by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val c = FluentTheme.colors

    @Composable
    fun choice(selected: Boolean, label: String, tag: String, onClick: () -> Unit) {
        FluentButton(onClick = onClick, style = if (selected) ButtonStyle.Accent else ButtonStyle.Standard, modifier = Modifier.fillMaxWidth().testTag(tag)) { Text((if (selected) "● " else "○ ") + label) }
    }

    Column(Modifier.fillMaxSize().background(c.layer).padding(24.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.wz_step_of, step + 1, last + 1), style = FluentTheme.typography.caption, color = c.textSecondary, modifier = Modifier.testTag("wz-step"))
            when (step) {
                0 -> {
                    Text(stringResource(R.string.wz_welcome_title), style = FluentTheme.typography.title, color = c.textPrimary, modifier = Modifier.testTag("wz-title-0"))
                    Text(stringResource(R.string.wz_welcome_body), color = c.textSecondary)
                    if (backups > 0) {
                        FluentButton(onClick = { restoreResult = onRestore() }, modifier = Modifier.fillMaxWidth().testTag("wz-restore")) { Text(stringResource(R.string.wz_restore, backups)) }
                        when (restoreResult) {
                            true -> Text(stringResource(R.string.wz_restored), color = c.textPrimary, modifier = Modifier.testTag("wz-restored"))
                            false -> Text(stringResource(R.string.wz_restore_failed), color = c.textSecondary, modifier = Modifier.testTag("wz-restore-failed"))
                            null -> {}
                        }
                    }
                }
                1 -> {
                    Text(stringResource(R.string.wz_language_title), style = FluentTheme.typography.subtitle, color = c.textPrimary, modifier = Modifier.testTag("wz-title-1"))
                    choice(language == "he", "עברית", "wz-lang-he") { language = "he"; prefs.language = "he"; onLanguage("he") }
                    choice(language == "en", "English", "wz-lang-en") { language = "en"; prefs.language = "en"; onLanguage("en") }
                    choice(language == "system", stringResource(R.string.wz_follow_phone), "wz-lang-system") { language = "system"; prefs.language = "system"; onLanguage("system") }
                }
                2 -> {
                    Text(stringResource(R.string.wz_theme_title), style = FluentTheme.typography.subtitle, color = c.textPrimary, modifier = Modifier.testTag("wz-title-2"))
                    choice(theme == "system", stringResource(R.string.wz_follow_phone), "wz-theme-system") { theme = "system"; prefs.theme = "system"; onTheme("system") }
                    choice(theme == "light", stringResource(R.string.wz_light), "wz-theme-light") { theme = "light"; prefs.theme = "light"; onTheme("light") }
                    choice(theme == "dark", stringResource(R.string.wz_dark), "wz-theme-dark") { theme = "dark"; prefs.theme = "dark"; onTheme("dark") }
                }
                3 -> {
                    Text(stringResource(R.string.wz_access_title), style = FluentTheme.typography.subtitle, color = c.textPrimary, modifier = Modifier.testTag("wz-title-3"))
                    Text(stringResource(R.string.wz_access_body), color = c.textSecondary)
                    if (hasAccess) Text(stringResource(R.string.wz_access_ok), color = c.textPrimary, modifier = Modifier.testTag("wz-access-ok"))
                    else FluentButton(onClick = onRequestAccess, style = ButtonStyle.Accent, modifier = Modifier.testTag("wz-access")) { Text(stringResource(R.string.perm_button)) }
                }
                4 -> {
                    Text(stringResource(R.string.wz_start_title), style = FluentTheme.typography.subtitle, color = c.textPrimary, modifier = Modifier.testTag("wz-title-4"))
                    choice(start == "internal", stringResource(R.string.wz_start_internal), "wz-start-internal") { start = "internal"; prefs.startFolder = "internal" }
                    choice(start == "downloads", stringResource(R.string.wz_start_downloads), "wz-start-downloads") { start = "downloads"; prefs.startFolder = "downloads" }
                    choice(start == "documents", stringResource(R.string.wz_start_documents), "wz-start-documents") { start = "documents"; prefs.startFolder = "documents" }
                    choice(start == "pictures", stringResource(R.string.wz_start_pictures), "wz-start-pictures") { start = "pictures"; prefs.startFolder = "pictures" }
                }
                else -> {
                    Text(stringResource(R.string.wz_tour_title), style = FluentTheme.typography.subtitle, color = c.textPrimary, modifier = Modifier.testTag("wz-title-5"))
                    listOf(R.string.wz_tour_1, R.string.wz_tour_2, R.string.wz_tour_3, R.string.wz_tour_4).forEach { Text("•  " + stringResource(it), color = c.textSecondary) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            if (step > 0) FluentButton(onClick = { step-- }, modifier = Modifier.testTag("wz-back")) { Text(stringResource(R.string.wz_back)) }
            if (step < last) FluentButton(onClick = { step++ }, style = ButtonStyle.Accent, modifier = Modifier.testTag("wz-next")) { Text(stringResource(if (step == 3 && !hasAccess) R.string.wz_later else R.string.wz_next)) }
            else FluentButton(onClick = onFinish, style = ButtonStyle.Accent, modifier = Modifier.testTag("wz-finish")) { Text(stringResource(R.string.wz_finish)) }
        }
    }
}
