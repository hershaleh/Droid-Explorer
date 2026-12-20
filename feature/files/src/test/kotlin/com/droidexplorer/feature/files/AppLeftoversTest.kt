package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class AppLeftoversTest {
    private lateinit var root: File
    @Before fun setUp() { root = Files.createTempDirectory("de-left").toFile() }
    @After fun tearDown() { root.deleteRecursively() }

    @Test fun findsOnlyUninstalledPackageFolders() {
        File(root, "Android/data/com.gone.app/files").mkdirs()
        File(root, "Android/data/com.gone.app/files/a.bin").writeBytes(ByteArray(100))
        File(root, "Android/data/com.kept.app").mkdirs()
        File(root, "Android/data/NotAPackage").mkdirs()
        File(root, "Android/obb/org.old.game").mkdirs()
        File(root, "Android/obb/org.old.game/main.obb").writeBytes(ByteArray(500))
        val r = AppInventory.leftovers(root, setOf("com.kept.app"))
        assertEquals(listOf("org.old.game", "com.gone.app"), r.map { it.packageName })
        assertEquals(500L, r[0].bytes)
    }

    @Test fun noAndroidFolderGivesEmpty() {
        assertEquals(emptyList<AppInventory.Leftover>(), AppInventory.leftovers(root, emptySet()))
    }
}
