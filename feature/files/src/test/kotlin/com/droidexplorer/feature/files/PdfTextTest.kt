package com.droidexplorer.feature.files

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.ui.design.DroidExplorerTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class PdfTextTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File

    @Before fun setUp() {
        dir = Files.createTempDirectory("de-pdf").toFile()
        PdfText.init(ApplicationProvider.getApplicationContext())
    }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun pdf(name: String, vararg pageTexts: String): File {
        val f = File(dir, name)
        PDDocument().use { doc ->
            for (t in pageTexts) {
                val page = PDPage()
                doc.addPage(page)
                PDPageContentStream(doc, page).use { c ->
                    c.beginText(); c.setFont(PDType1Font.HELVETICA, 14f); c.newLineAtOffset(50f, 700f); c.showText(t); c.endText()
                }
            }
            doc.save(f)
        }
        return f
    }

    @Test fun textOfEachPageIsRead() {
        val pages = PdfText.pages(pdf("a.pdf", "alpha page", "beta gamma page"))!!
        assertEquals(2, pages.size)
        assertTrue(pages[0].contains("alpha"))
        assertEquals(listOf(2), PdfText.matchingPages(pages, listOf("GAMMA", "beta")))
        assertEquals(listOf(1, 2), PdfText.matchingPages(pages, listOf("page")))
        assertTrue(PdfText.matchingPages(pages, emptyList()).isEmpty())
    }

    @Test fun brokenOrMissingFilesGiveNull() {
        assertNull(PdfText.pages(File(dir, "missing.pdf")))
        assertNull(PdfText.pages(File(dir, "broken.pdf").apply { writeText("not a pdf") }))
    }

    @Test fun contentSearchFindsWordsInsideAPdf() {
        val f = pdf("doc.pdf", "invoice number 42", "total due")
        val item = StorageItem(f.path, f.name, false, f.length(), f.lastModified(), false)
        assertTrue(ContentSearch.canRead(item))
        assertTrue(ContentSearch.containsAll(item, listOf("invoice", "TOTAL")))
        assertFalse(ContentSearch.containsAll(item, listOf("receipt")))
    }

    @Test fun theViewerFindsThePageWithTheWords() {
        val f = pdf("v.pdf", "first page", "needle on second")
        rule.setContent { DroidExplorerTheme { PdfViewer(f.path) { } } }
        rule.onNodeWithTag("pdf-Find in PDF").performClick()
        rule.onNodeWithTag("pdf-find").performTextInput("needle")
        rule.waitUntil(8000) { rule.onAllNodes(hasText("Page 2 (1 of 1)")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("pdf-find").performTextInput(" nothing")
        rule.waitUntil(8000) { rule.onAllNodes(hasText("Not found")).fetchSemanticsNodes().isNotEmpty() }
    }
}
