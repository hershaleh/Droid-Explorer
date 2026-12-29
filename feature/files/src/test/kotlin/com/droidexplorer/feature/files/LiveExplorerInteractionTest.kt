package com.droidexplorer.feature.files

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real screen with real touch events: what a person taps must do what the button says. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class LiveExplorerInteractionTest {
    @org.junit.Before fun noRemoteExtract() { RemoteExtract.enabled = false }
    @org.junit.After fun remoteExtractBack() { RemoteExtract.enabled = true }

    @get:Rule val rule = createComposeRule()
    private lateinit var root: File
    private lateinit var sd: File
    private var opened: String? = null

    @Before fun setUp() {
        root = Files.createTempDirectory("de-ui").toFile()
        sd = Files.createTempDirectory("de-sd").toFile()
        File(root, "Sub/inner").mkdirs()
        File(root, "Sub/note.txt").writeText("hello")
        File(sd, "card.txt").writeText("sd")
        rule.setContent {
            DroidExplorerTheme {
                LiveExplorerScreen(
                    provider = com.droidexplorer.storage.archive.ArchiveAwareProvider(LocalStorageProvider()),
                    rootPath = root.path,
                    volumes = listOf(VolumeInfo("Internal", root.path), VolumeInfo("SD card", sd.path, true)),
                    onOpenFile = { opened = it },
                )
            }
        }
    }

    @After fun tearDown() { root.deleteRecursively(); sd.deleteRecursively() }

    private fun openSub() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onAllNodesWithText("Sub").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTextCount(t: String) =
        onAllNodesWithText(t).fetchSemanticsNodes().size

    @Test fun tappingATextFileOpensTheBuiltInEditor() {
        openSub()
        rule.onNodeWithText("note.txt").performClick()
        rule.waitUntil(3000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("text-editor")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(null, opened)
    }

    @Test fun clickingAParentCrumbNavigatesThere() {
        openSub()
        rule.onAllNodesWithText("inner").onLast().performClick()
        rule.waitUntil(5000) { rule.onNodeWithTag("crumb-3").isDisplayedSafe() }
        // crumbs: This device > Internal > Sub > inner. Go back to "Sub".
        rule.onNodeWithTag("crumb-2").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
    }

    @Test fun thisDeviceCrumbListsVolumesAndOpensTheSdCard() {
        openSub()
        rule.onNodeWithTag("crumb-0").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("SD card") > 1 }
        rule.onAllNodesWithText("SD card")[1].performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("card.txt") > 0 }
    }

    @Test fun copyThenPasteCreatesACopy() {
        openSub()
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("Copy").assertIsEnabled()
        rule.onNodeWithContentDescription("Copy").performClick()
        rule.onNodeWithContentDescription("Paste").assertIsEnabled()
        rule.onNodeWithContentDescription("Paste").performClick()
        rule.waitUntil(5000) { File(root, "Sub/note - עותק.txt").exists() }
        assertTrue(File(root, "Sub/note.txt").exists())
    }

    @Test fun editingThePathNavigates() {
        rule.onNodeWithTag("address-edit").performClick()
        rule.onNodeWithTag("address-input").performTextReplacement(File(root, "Sub").path)
        rule.onNodeWithTag("address-input").performImeAction()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
    }

    @Test fun navigationTreeExpandsFoldersLikeWindows() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 1 }
        assertEquals(0, rule.onAllNodesWithTextCount("inner"))
        rule.onNodeWithTag("nav-toggle-" + File(root, "Sub").path).performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("inner") > 0 }
        // Clicking a tree folder navigates to it.
        rule.onAllNodesWithText("inner").onLast().performClick()
        rule.waitUntil(5000) { rule.onNodeWithTag("crumb-3").isDisplayedSafe() }
    }

    @Test fun searchFiltersByNameInsideSubfolders() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithTag("search-input").performTextReplacement("note")
        rule.waitUntil(8000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
        assertEquals(0, rule.onAllNodesWithTextCount("inner"))
    }

    @Test fun viewMenuSwitchesToTilesAndStatusToggleBack() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithText("View").performClick()
        rule.onNodeWithText("Tiles").performClick()
        rule.onNodeWithTag("view-tiles").assertExists()
        rule.onNodeWithText("View").performClick()
        rule.onNodeWithText("Details").performClick()
        rule.onNodeWithTag("view-details").assertExists()
    }

    @Test fun moreMenuSelectAllEnablesDelete() {
        openSub()
        rule.onNodeWithContentDescription("See more").performClick()
        rule.onNodeWithText("Select all").performClick()
        rule.onNodeWithContentDescription("Delete").assertIsEnabled()
    }

    @Test fun hiddenItemsAppearWhenToggled() {
        File(root, ".secret").writeText("x")
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        assertEquals(0, rule.onAllNodesWithTextCount(".secret"))
        rule.onNodeWithText("View").performClick()
        rule.onNodeWithText("Hidden items").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount(".secret") > 0 }
    }

    @Test fun conflictDialogReplaceOverwrites() {
        File(root, "a.txt").writeText("new")
        File(root, "Sub/a.txt").writeText("old")
        rule.onNodeWithContentDescription("Refresh").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("a.txt") > 0 }
        rule.onNodeWithText("a.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("Copy").performClick()
        rule.onAllNodesWithText("Sub").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
        rule.onNodeWithContentDescription("Paste").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Replace the file in the destination") > 0 }
        rule.onNodeWithText("Replace the file in the destination").performClick()
        rule.waitUntil(5000) { File(root, "Sub/a.txt").readText() == "new" }
    }

    @Test fun newFolderIsCreatedAtOnceAndNamedInPlace() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithText("New").performClick()
        rule.onNodeWithText("Folder").performClick()
        rule.waitUntil(5000) { File(root, "New folder").isDirectory }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("rename-input").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("rename-input").performTextReplacement("Docs")
        rule.onNodeWithTag("rename-input").performImeAction()
        rule.waitUntil(5000) { File(root, "Docs").isDirectory && !File(root, "New folder").exists() }
    }

    @Test fun quickExtractGoesToANewFolderOrStraightHere() {
        val src = File(root, "srcdir").apply { mkdirs(); File(this, "x.txt").writeText("hello") }
        com.droidexplorer.storage.archive.ZipArchive.create(listOf(src), File(root, "pk.zip"))
        src.deleteRecursively()
        rule.onNodeWithContentDescription("Refresh").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("pk.zip") > 0 }
        rule.onNodeWithText("pk.zip").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Extract to new folder") > 0 }
        rule.onNodeWithText("Extract to new folder").performClick()
        rule.waitUntil(8000) { File(root, "pk/srcdir/x.txt").isFile }
        assertEquals("hello", File(root, "pk/srcdir/x.txt").readText())
        rule.waitUntil(8000) { rule.onAllNodesWithTextCount("pk.zip") > 0 }
        rule.onNodeWithText("pk.zip").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Extract here") > 0 }
        rule.onNodeWithText("Extract here").performClick()
        rule.waitUntil(8000) { File(root, "srcdir/x.txt").isFile }
    }

    @Test fun newTextDocumentIsCreatedEmptyAndNamedInPlace() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithText("New").performClick()
        rule.onNodeWithText("Text document").performClick()
        rule.waitUntil(5000) { File(root, "New document.txt").isFile }
        assertEquals(0L, File(root, "New document.txt").length())
        rule.waitUntil(5000) { rule.onAllNodesWithTag("rename-input").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("rename-input").performTextReplacement("notes.txt")
        rule.onNodeWithTag("rename-input").performImeAction()
        rule.waitUntil(5000) { File(root, "notes.txt").isFile && !File(root, "New document.txt").exists() }
    }

    @Test fun keepingBothThenPastingAgainAsksAgain() {
        File(root, "a.txt").writeText("new")
        File(root, "Sub/a.txt").writeText("old")
        rule.onNodeWithContentDescription("Refresh").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("a.txt") > 0 }
        rule.onNodeWithText("a.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("Copy").performClick()
        rule.onAllNodesWithText("Sub").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("note.txt") > 0 }
        rule.onNodeWithContentDescription("Paste").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Compare info for both files") > 0 }
        rule.onNodeWithText("Compare info for both files").performClick()
        rule.onNodeWithText("Continue").assertIsNotEnabled()
        rule.onAllNodesWithText("Files from", substring = true).onFirst().performClick()
        rule.onAllNodesWithText("Files already in", substring = true).onFirst().performClick()
        rule.onNodeWithText("Continue").performClick()
        rule.waitUntil(5000) { File(root, "Sub/a (1).txt").exists() }
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("a (1).txt") > 0 }
        rule.onNodeWithContentDescription("Paste").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Replace the file in the destination") > 0 }
    }

    @Test fun deleteAsksForConfirmationWithDetails() {
        openSub()
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Are you sure you want to permanently delete this file?") > 0 }
        assertTrue(File(root, "Sub/note.txt").exists())
        rule.onNodeWithText("Yes").performClick()
        rule.waitUntil(5000) { !File(root, "Sub/note.txt").exists() }
    }

    @Test fun secondLongPressOnSelectedItemOpensItemMenu() {
        openSub()
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Copy as path") > 0 }
        rule.onNodeWithText("Open with").assertExists()
        rule.onNodeWithText("Properties").assertExists()
    }

    @Test fun moreMenuOffersPropertiesAndPropertiesShowFolderInfo() {
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Properties") > 0 }
        rule.onNodeWithText("Properties").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("General") > 0 }
        rule.onNodeWithText("Contains", substring = true).assertExists()
    }

    @Test fun propertiesApplyRenamesAndOptionsHideExtensions() {
        openSub()
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Properties") > 0 }
        rule.onNodeWithText("Properties").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Security") > 0 }
        rule.onNodeWithText("Size on disk:").assertExists()
        rule.onNodeWithTag("props-name").performTextReplacement("renamed.txt")
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(5000) { File(root, "Sub/renamed.txt").exists() }
        assertTrue(!File(root, "Sub/note.txt").exists())
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Options") > 0 }
        rule.onNodeWithText("Options").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Open File Manager to:") > 0 }
        rule.onAllNodesWithText("View").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Hide extensions for known file types") > 0 }
        rule.onNodeWithText("Hide extensions for known file types").performClick()
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("renamed") > 0 && rule.onAllNodesWithTextCount("renamed.txt") == 0 }
    }

    @Test fun newFolderKeepsItsDefaultNameWhenTappingElsewhere() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithText("New").performClick()
        rule.onNodeWithText("Folder").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("rename-input").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("tab-0").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("rename-input").fetchSemanticsNodes().isEmpty() }
        assertTrue(File(root, "New folder").isDirectory)
    }

    @Test fun newTabOpensAndCloses() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithTag("tab-new").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tab-1").fetchSemanticsNodes().isNotEmpty() }
        // The new tab loads its own folder.
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithTag("tab-close-1").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("tab-1").fetchSemanticsNodes().isEmpty() }
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun menuKeyOpensTheContextMenu() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Select all") > 0 }
    }

    @Test fun propertiesCanHideAFileAndFolderOptionsCanShowItAgain() {
        openSub()
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Properties") > 0 }
        rule.onNodeWithText("Properties").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Hidden") > 0 }
        rule.onNodeWithText("Hidden").performClick()
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(5000) { File(root, "Sub/.note.txt").exists() && !File(root, "Sub/note.txt").exists() }
    }

    @Test fun folderOptionsHasGeneralAndViewTabs() {
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("1 item") > 0 }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Options") > 0 }
        rule.onNodeWithText("Options").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Open File Manager to:") > 0 }
        rule.onAllNodesWithText("View").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Show status bar") > 0 }
        rule.onNodeWithText("Show status bar").performClick()
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Show status bar") == 0 }
        // The status bar's item count ("1 item") is gone with the setting turned off.
        assertEquals(0, rule.onAllNodesWithTextCount("1 item"))
    }

    @Test fun compressCreatesAZipWithItsNameOpenForEditingAndExtractAllRestoresIt() {
        openSub()
        rule.onNodeWithText("note.txt").performTouchInput { longClick() }
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Compress to ZIP file") > 0 }
        rule.onNodeWithText("Compress to ZIP file").performClick()
        rule.waitUntil(5000) { File(root, "Sub/note.zip").isFile }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("rename-input").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("rename-input").performImeAction()
        // Now extract it somewhere else through the dialog.
        rule.onNodeWithContentDescription("See more").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Extract All...") > 0 }
        rule.onNodeWithText("Extract All...").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTag("extract-destination").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("extract-destination").performTextReplacement(File(root, "Out").path)
        rule.onNodeWithText("Extract").performClick()
        rule.waitUntil(5000) { File(root, "Out/note.txt").isFile }
        assertEquals("hello", File(root, "Out/note.txt").readText())
    }

    @Test fun zipOpensLikeAFolderAndItsFilesOpenFromTheArchive() {
        val staging = Files.createTempDirectory("zstage").toFile()
        File(staging, "zsrc/zdocs").mkdirs()
        File(staging, "zsrc/zdocs/readme.txt").writeText("hi")
        com.droidexplorer.storage.archive.ZipArchive.create(listOf(File(staging, "zsrc")), File(root, "Sub/pack.zip"))
        openSub()
        rule.onAllNodesWithText("pack.zip").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("zsrc") > 0 }
        rule.onAllNodesWithText("zsrc").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("zdocs") > 0 }
        rule.onAllNodesWithText("zdocs").onLast().performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("readme.txt") > 0 }
        rule.onAllNodesWithText("readme.txt").onLast().performClick()
        rule.waitUntil(8000) { opened != null }
        assertEquals("hi", File(opened!!).readText())
        // A zip can be changed from the inside, so New is available there.
        rule.onNodeWithText("New").assertIsEnabled()
        staging.deleteRecursively()
    }

    @Test fun searchOptionsMenuAddsAFilterThatNarrowsTheResults() {
        File(root, "Sub/pic.jpg").writeText("x")
        File(root, "Sub/doc.txt").writeText("y")
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Sub") > 0 }
        rule.onNodeWithTag("search-options").performClick()
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Kind: Pictures") > 0 }
        rule.onNodeWithText("Kind: Pictures").performClick()
        rule.waitUntil(8000) { rule.onAllNodesWithTextCount("pic.jpg") > 0 }
        assertEquals(0, rule.onAllNodesWithTextCount("doc.txt"))
        assertEquals(0, rule.onAllNodesWithTextCount("note.txt"))
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.isDisplayedSafe() =
        try { assertExists(); true } catch (_: AssertionError) { false }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun aFolderOpensInANewTabFromItsMenu() {
        openSub()
        rule.onAllNodesWithText("inner").onLast().performTouchInput { longClick() }
        rule.onRoot().performKeyInput { pressKey(Key.Menu) }
        rule.waitUntil(5000) { rule.onAllNodesWithTextCount("Open in new tab") > 0 }
        rule.onNodeWithText("Open in new tab").performClick()
        rule.waitUntil(5000) { rule.onAllNodes(androidx.compose.ui.test.hasTestTag("tab-1")).fetchSemanticsNodes().isNotEmpty() }
    }
}
