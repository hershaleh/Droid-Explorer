package com.droidexplorer.app

import android.content.pm.ProviderInfo
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import java.io.FileInputStream
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExplorerDocumentsProviderTest {
    private lateinit var p: ExplorerDocumentsProvider

    @Before fun setUp() {
        // A documents provider must declare itself exported, granting URI permissions and protected by MANAGE_DOCUMENTS.
        val info = ProviderInfo().apply {
            authority = "com.droidexplorer.documents"
            exported = true
            grantUriPermissions = true
            readPermission = "android.permission.MANAGE_DOCUMENTS"
            writePermission = "android.permission.MANAGE_DOCUMENTS"
        }
        p = Robolectric.buildContentProvider(ExplorerDocumentsProvider::class.java).create(info).get()
        p.fileOf("").listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun names(parent: String): List<String> {
        val c = p.queryChildDocuments(parent, null, null as String?)
        val out = mutableListOf<String>()
        val i = c.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
        while (c.moveToNext()) out += c.getString(i)
        c.close()
        return out.sorted()
    }

    @Test fun rootIsAdvertisedWithCreateAndSearch() {
        val c = p.queryRoots(null)
        assertTrue(c.moveToFirst())
        val flags = c.getInt(c.getColumnIndex(Root.COLUMN_FLAGS))
        assertTrue(flags and Root.FLAG_SUPPORTS_CREATE != 0)
        assertTrue(flags and Root.FLAG_SUPPORTS_SEARCH != 0)
        assertEquals("Droid Explorer", c.getString(c.getColumnIndex(Root.COLUMN_TITLE)))
    }

    @Test fun createWriteReadBackAndList() {
        val id = p.createDocument("", "text/plain", "note.txt")
        p.openDocument(id, "w", null).use { pfd -> FileOutputStream(pfd.fileDescriptor).use { it.write("שלום".toByteArray()) } }
        p.openDocument(id, "r", null).use { pfd -> assertEquals("שלום", FileInputStream(pfd.fileDescriptor).readBytes().decodeToString()) }
        assertEquals(listOf("note.txt"), names(""))
    }

    @Test fun duplicateNameGetsNumberInsteadOfOverwriting() {
        p.createDocument("", "text/plain", "a.txt")
        val second = p.createDocument("", "text/plain", "a.txt")
        assertEquals("a (1).txt", second)
    }

    @Test fun renameDeleteAndSearch() {
        val dir = p.createDocument("", Document.MIME_TYPE_DIR, "docs")
        val f = p.createDocument(dir, "text/plain", "Report.txt")
        val renamed = p.renameDocument(f, "Summary.txt")
        assertEquals("docs/Summary.txt", renamed)
        val c = p.querySearchDocuments("box", "summ", null)
        assertEquals(1, c.count)
        p.deleteDocument(dir)
        assertEquals(emptyList<String>(), names(""))
    }

    @Test fun idsCannotEscapeTheBox() {
        try { p.queryDocument("../../etc", null); fail() } catch (_: SecurityException) {}
        val dir = p.createDocument("", Document.MIME_TYPE_DIR, "d")
        assertTrue(p.isChildDocument("", dir))
        assertFalse(p.isChildDocument(dir, ""))
        try { p.createDocument("", "text/plain", ".."); fail() } catch (_: java.io.FileNotFoundException) {}
    }

    @Test fun temporaryCopyFilesAreHidden() {
        p.createDocument("", "text/plain", "x.txt")
        p.fileOf("").resolve(".x.txt.part").writeText("t")
        assertEquals(listOf("x.txt"), names(""))
    }

    @Test fun rootCannotBeDeleted() {
        try { p.deleteDocument(""); fail() } catch (_: SecurityException) {}
    }
}
