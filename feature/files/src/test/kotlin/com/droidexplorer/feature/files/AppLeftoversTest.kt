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

class AppListTest {
    private fun a(label: String, bytes: Long, at: Long) = AppEntry(label, "pkg.$label", "1.0", "/x", emptyList(), bytes, false, at)
    private val apps = listOf(a("beta", 50, 3), a("Alpha", 10, 1), a("gamma", 90, 2))

    @org.junit.Test fun sortsByNameSizeAndNewest() {
        org.junit.Assert.assertEquals(listOf("Alpha", "beta", "gamma"), AppInventory.sorted(apps, AppInventory.Sort.NAME).map { it.label })
        org.junit.Assert.assertEquals(listOf("gamma", "beta", "Alpha"), AppInventory.sorted(apps, AppInventory.Sort.SIZE).map { it.label })
        org.junit.Assert.assertEquals(listOf("beta", "gamma", "Alpha"), AppInventory.sorted(apps, AppInventory.Sort.NEWEST).map { it.label })
        org.junit.Assert.assertEquals(AppInventory.Sort.NAME, AppInventory.Sort.NEWEST.next())
    }

    @org.junit.Test fun exportWritesOneLinePerAppAndNeverOverwrites() {
        val dir = java.nio.file.Files.createTempDirectory("de-applist").toFile()
        try {
            val f1 = AppInventory.exportTo(apps, dir)!!
            val f2 = AppInventory.exportTo(apps, dir)!!
            org.junit.Assert.assertEquals("apps-list.txt", f1.name); org.junit.Assert.assertEquals("apps-list (2).txt", f2.name)
            org.junit.Assert.assertEquals("beta\tpkg.beta\t1.0\t50", f1.readLines()[0])
            org.junit.Assert.assertEquals(3, f1.readLines().size)
        } finally { dir.deleteRecursively() }
    }
}
