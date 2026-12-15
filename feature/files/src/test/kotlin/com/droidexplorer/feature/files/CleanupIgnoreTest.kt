package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanupIgnoreTest {
    @Test fun ignoredMatchesPathAndChildrenOnly() {
        val ig = setOf("/a/keep")
        assertTrue(Cleanup.ignored("/a/keep", ig))
        assertTrue(Cleanup.ignored("/a/keep/x/y", ig))
        assertFalse(Cleanup.ignored("/a/keeper", ig))
        assertFalse(Cleanup.ignored("/a", ig))
    }

    @Test fun scanSkipsIgnoredItems() {
        val root = Files.createTempDirectory("clean").toFile()
        try {
            File(root, "empty1").mkdir()
            File(root, "empty2").mkdir()
            File(root, "a.tmp").writeText("x")
            val all = Cleanup.scan(root)!!.items.map { it.path }.toSet()
            assertEquals(3, all.size)
            val some = Cleanup.scan(root, setOf(File(root, "empty1").path, File(root, "a.tmp").path))!!.items.map { it.path }
            assertEquals(listOf(File(root, "empty2").path), some)
        } finally { root.deleteRecursively() }
    }
}
