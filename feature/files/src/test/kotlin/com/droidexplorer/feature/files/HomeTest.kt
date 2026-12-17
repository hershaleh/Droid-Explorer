package com.droidexplorer.feature.files

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.local.LocalStorageProvider
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w400dp-h800dp-xhdpi")
class HomeTest {
    @get:Rule val rule = createComposeRule()

    @Test fun controllerRemembersRecentsNewestFirstWithoutDuplicates() {
        val root = Files.createTempDirectory("de-home").toFile()
        try {
            val settings = InMemorySettings()
            val c = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
            c.noteOpened("/a"); c.noteOpened("/b"); c.noteOpened("/a")
            assertEquals(listOf("/a", "/b"), c.recents)
            assertEquals(listOf("/a", "/b"), ExplorerController(LocalStorageProvider(), root.path, settings = settings).recents)
            (1..40).forEach { c.noteOpened("/f$it") }
            assertEquals(30, c.recents.size)
            c.clearRecents(); assertTrue(c.recents.isEmpty())
            c.setHomeHidden("recent", true); assertTrue("recent" in c.homeHidden)
            c.setHomeHidden("recent", false); assertFalse("recent" in c.homeHidden)
            c.navigate(HOME)
            assertFalse(c.canUp); assertTrue(c.readOnlyHere)
            c.load(); assertTrue(c.items.isEmpty()); assertTrue(c.crumbPaths().isEmpty())
        } finally { root.deleteRecursively() }
    }

    @Test fun recentsSkipMissingFilesAndRespectTheLimit() {
        val real = Files.createTempFile("de-r", ".txt").toFile()
        try {
            assertEquals(listOf(real.path), HomeSections.existingRecents(listOf("/nope/x", real.path)))
            assertEquals(2, HomeSections.existingRecents(listOf("a", "b", "c"), limit = 2, exists = { true }).size)
        } finally { real.delete() }
    }

    @Test fun homeScreenShowsSectionsAndActs() {
        val hidden = mutableStateOf(setOf<String>())
        var folder = ""; var file = ""; var tool = false; var cleared = false
        rule.setContent {
            DroidExplorerTheme {
                HomeScreen(
                    HomeModel(
                        favorites = listOf("/s/Work"), recents = listOf("/s/Work/a.txt"),
                        volumes = listOf(VolumeInfo("Internal", "/s")), tools = listOf(HomeTool("Apps") { tool = true }),
                        hidden = hidden.value, onOpenFolder = { folder = it }, onOpenFile = { file = it },
                        onSetHidden = { id, h -> hidden.value = if (h) hidden.value + id else hidden.value - id },
                        onClearRecents = { cleared = true }, exists = { true },
                    ),
                )
            }
        }
        rule.onNodeWithTag("home-fav-/s/Work").performClick(); assertEquals("/s/Work", folder)
        rule.onNodeWithTag("home-recent-/s/Work/a.txt").performClick(); assertEquals("/s/Work/a.txt", file)
        rule.onNodeWithTag("home-vol-/s").performClick(); assertEquals("/s", folder)
        rule.onNodeWithTag("home-tool-Apps").performClick(); assertTrue(tool)
        rule.onNodeWithTag("home-clear-recent").performClick(); assertTrue(cleared)
        rule.onNodeWithTag("home-hide-recent").performClick()
        rule.onNodeWithTag("home-title-recent").assertDoesNotExist()
        rule.onNodeWithTag("home-show-hidden").performClick()
        rule.onNodeWithTag("home-title-recent").assertExists()
    }

    @Test fun sectionsCanBeMovedAndTheOrderIsRemembered() {
        assertEquals(listOf("storage", "tools", "favorites", "recent", "recentFolders"), HomeSections.normalize(listOf("storage", "bogus", "tools", "storage")))
        assertEquals(HomeSections.all, HomeSections.normalize(emptyList()))
        assertEquals(listOf("recent", "favorites", "recentFolders", "storage", "tools"), HomeSections.moved(HomeSections.all, "recent", -1))
        assertEquals(HomeSections.all, HomeSections.moved(HomeSections.all, "favorites", -1))
        val root = Files.createTempDirectory("de-home2").toFile()
        try {
            val settings = InMemorySettings()
            val c = ExplorerController(LocalStorageProvider(), root.path, settings = settings)
            c.moveHomeSection("tools", -1)
            assertEquals(listOf("favorites", "recent", "recentFolders", "tools", "storage"), c.homeOrder)
            c.setHomeHidden("tools", true)
            c.moveHomeSection("storage", -1) // moves past the hidden section, so what the person sees changes
            assertEquals(listOf("favorites", "recent", "storage", "recentFolders", "tools"), c.homeOrder)
            assertEquals(listOf("favorites", "recent", "storage", "recentFolders", "tools"), ExplorerController(LocalStorageProvider(), root.path, settings = settings).homeOrder)
        } finally { root.deleteRecursively() }
    }

    @Test fun homeScreenFollowsTheOrderAndOffersMoves() {
        var moved = ""
        rule.setContent {
            DroidExplorerTheme {
                HomeScreen(HomeModel(
                    favorites = emptyList(), recents = emptyList(), volumes = emptyList(), tools = emptyList(), hidden = emptySet(),
                    onOpenFolder = {}, onOpenFile = {}, onSetHidden = { _, _ -> }, onClearRecents = {},
                    order = listOf("tools", "storage", "recent", "favorites"), onMove = { id, d -> moved = "$id$d" },
                ))
            }
        }
        rule.onNodeWithTag("home-down-tools").performClick(); assertEquals("tools1", moved)
        rule.onNodeWithTag("home-up-storage").performClick(); assertEquals("storage-1", moved)
        assertEquals(0, rule.onAllNodesWithTag("home-up-tools").fetchSemanticsNodes().size)
        assertEquals(0, rule.onAllNodesWithTag("home-down-favorites").fetchSemanticsNodes().size)
    }

    @Test fun missingFavoriteIsMarkedAndRemovedOnTap() {
        var removed = ""; var opened = ""
        rule.setContent {
            DroidExplorerTheme {
                HomeScreen(
                    HomeModel(
                        favorites = listOf("/s/Gone", "/s/Here"), recents = emptyList(), volumes = emptyList(), tools = emptyList(),
                        hidden = emptySet(), onOpenFolder = { opened = it }, onOpenFile = {}, onSetHidden = { _, _ -> }, onClearRecents = {},
                        onRemoveFavorite = { removed = it }, exists = { it == "/s/Here" },
                    ),
                )
            }
        }
        rule.onNodeWithTag("home-fav-/s/Here").performClick(); assertEquals("/s/Here", opened)
        rule.onNodeWithTag("home-fav-missing-/s/Gone").performClick(); assertEquals("/s/Gone", removed)
        assertEquals(0, rule.onAllNodesWithTag("home-fav-/s/Gone").fetchSemanticsNodes().size)
    }

    @Test fun oneRecentCanBeRemovedWithoutClearingTheRest() {
        val root = Files.createTempDirectory("de-rm").toFile()
        try {
            val c = ExplorerController(LocalStorageProvider(), root.path, settings = InMemorySettings())
            c.noteOpened("/a"); c.noteOpened("/b"); c.noteOpened("/c")
            c.removeRecent("/b")
            assertEquals(listOf("/c", "/a"), c.recents)
        } finally { root.deleteRecursively() }
        var removed = ""
        rule.setContent {
            DroidExplorerTheme {
                HomeScreen(
                    HomeModel(
                        favorites = emptyList(), recents = listOf("/s/x.txt"), volumes = emptyList(), tools = emptyList(),
                        hidden = emptySet(), onOpenFolder = {}, onOpenFile = {}, onSetHidden = { _, _ -> }, onClearRecents = {},
                        onRemoveRecent = { removed = it },
                    ),
                )
            }
        }
        rule.onNodeWithTag("home-recent-remove-/s/x.txt").performClick(); assertEquals("/s/x.txt", removed)
    }

    @Test fun openedFoldersAreRememberedNewestFirstAndShownOnHome() {
        val root = Files.createTempDirectory("de-rf").toFile()
        try {
            File(root, "a").mkdirs(); File(root, "b").mkdirs(); File(root, "f.txt").writeText("x")
            val c = ExplorerController(LocalStorageProvider(), root.path, settings = InMemorySettings())
            c.navigate(File(root, "a").path); c.navigate(File(root, "b").path); c.navigate(File(root, "a").path)
            c.noteFolder(File(root, "f.txt").path)   // a file is not a folder
            c.noteFolder("/")
            assertEquals(listOf(File(root, "a").path, File(root, "b").path), c.recentFolders)
        } finally { root.deleteRecursively() }
        var opened = ""
        rule.setContent {
            DroidExplorerTheme {
                HomeScreen(HomeModel(
                    favorites = emptyList(), recents = emptyList(), volumes = emptyList(), tools = emptyList(), hidden = emptySet(),
                    onOpenFolder = { opened = it }, onOpenFile = {}, onSetHidden = { _, _ -> }, onClearRecents = {},
                    recentFolders = listOf("/s/Here", "/s/Gone"), exists = { it == "/s/Here" },
                ))
            }
        }
        rule.onNodeWithTag("home-folder-/s/Here").performClick(); assertEquals("/s/Here", opened)
        assertEquals(0, rule.onAllNodesWithTag("home-folder-/s/Gone").fetchSemanticsNodes().size)
    }
}
