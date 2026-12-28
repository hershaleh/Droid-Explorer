package com.droidexplorer.app

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w400dp-h800dp-xhdpi")
class FirstRunTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before fun clean() { context.getSharedPreferences("droid_app", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun prefsHaveSafeDefaultsAndRejectUnknownValues() {
        val p = AppPrefs(context)
        assertFalse(p.onboardingDone); assertEquals("system", p.language); assertEquals("system", p.theme); assertEquals("internal", p.startFolder)
        context.getSharedPreferences("droid_app", Context.MODE_PRIVATE).edit().putString("language", "xx").putString("theme", "pink").commit()
        assertEquals("system", p.language); assertEquals("system", p.theme)
        p.language = "he"; p.theme = "dark"; p.startFolder = "downloads"; p.onboardingDone = true
        val again = AppPrefs(context)
        assertEquals("he", again.language); assertEquals("dark", again.theme); assertEquals("downloads", again.startFolder); assertTrue(again.onboardingDone)
    }

    @Test fun chosenLanguageIsAppliedToTheContext() {
        val p = AppPrefs(context)
        p.language = "he"
        val he = AppPrefs.wrap(context)
        assertEquals("he", he.resources.configuration.locales[0].language)
        assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, he.resources.configuration.layoutDirection)
        p.language = "en"
        assertEquals("en", AppPrefs.wrap(context).resources.configuration.locales[0].language)
        p.language = "system"
        assertEquals(context.resources.configuration.locales[0], AppPrefs.wrap(context).resources.configuration.locales[0])
        Locale.setDefault(Locale.US)
    }

    @Test fun startPathFallsBackToTheRootWhenTheFolderIsMissing() {
        val p = AppPrefs(context)
        assertEquals("/storage/emulated/0", p.startPath("/storage/emulated/0"))
        p.startFolder = "documents"
        assertEquals("/storage/emulated/0", p.startPath("/storage/emulated/0")) // no such folder in the test device
    }

    @Test fun theGuideWalksThroughAllStepsAndFinishes() {
        var finished = false; var theme = ""; var lang = ""
        val prefs = AppPrefs(context)
        rule.setContent {
            DroidExplorerTheme { FirstRunWizard(prefs, hasAccess = false, onRequestAccess = {}, onLanguage = { lang = it }, onTheme = { theme = it }, onFinish = { finished = true }) }
        }
        rule.onNodeWithTag("wz-title-0").assertExists()
        rule.onNodeWithTag("wz-next").performClick()
        rule.onNodeWithTag("wz-title-1").assertExists()
        rule.onNodeWithTag("wz-lang-he").performClick()
        assertEquals("he", lang); assertEquals("he", prefs.language)
        rule.onNodeWithTag("wz-next").performClick()
        rule.onNodeWithTag("wz-theme-dark").performClick()
        assertEquals("dark", theme); assertEquals("dark", prefs.theme)
        rule.onNodeWithTag("wz-next").performClick()
        rule.onNodeWithTag("wz-access").assertExists() // not granted: the button is offered
        rule.onNodeWithTag("wz-next").performClick()   // "Later" is allowed
        rule.onNodeWithTag("wz-start-downloads").performClick()
        assertEquals("downloads", prefs.startFolder)
        rule.onNodeWithTag("wz-next").performClick()
        rule.onNodeWithTag("wz-title-5").assertExists()
        rule.onNodeWithTag("wz-back").performClick()
        rule.onNodeWithTag("wz-start-downloads").assertExists()
        rule.onNodeWithTag("wz-next").performClick()
        rule.onNodeWithTag("wz-finish").performClick()
        assertTrue(finished)
    }

    @Test fun whenAccessIsAlreadyGrantedTheStepSaysSo() {
        rule.setContent {
            DroidExplorerTheme { FirstRunWizard(AppPrefs(context), hasAccess = true, onRequestAccess = {}, onLanguage = {}, onTheme = {}, onFinish = {}) }
        }
        repeat(3) { rule.onNodeWithTag("wz-next").performClick() }
        rule.onNodeWithTag("wz-access-ok").assertExists()
    }

    @Test fun theGuideOffersToRestoreAFoundBackup() {
        var restored = 0
        rule.setContent { DroidExplorerTheme { FirstRunWizard(AppPrefs(context), hasAccess = true, onRequestAccess = {}, onLanguage = {}, onTheme = {}, onFinish = {}, backups = 2, onRestore = { restored++; true }) } }
        rule.onNodeWithTag("wz-restore").performClick()
        rule.onNodeWithTag("wz-restored").assertExists()
        assertEquals(1, restored)
    }

    @Test fun noRestoreButtonWithoutABackup() {
        rule.setContent { DroidExplorerTheme { FirstRunWizard(AppPrefs(context), hasAccess = true, onRequestAccess = {}, onLanguage = {}, onTheme = {}, onFinish = {}) } }
        rule.onNodeWithTag("wz-restore").assertDoesNotExist()
    }
}
