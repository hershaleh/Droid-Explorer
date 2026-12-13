package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    @Test fun blocks() {
        val md = "# Title\n\nSome **bold** text\nsecond line\n\n- one\n- two\n  - deep\n1. first\n\n> quote\n\n```\ncode here\n```\n\n---\n\n| a | b |\n|---|---|\n| 1 | 2 |\n"
        val b = Markdown.parse(md)
        assertEquals(MdBlock.Heading(1, "Title"), b[0])
        assertEquals(MdBlock.Paragraph("Some **bold** text second line"), b[1])
        assertEquals(MdBlock.Item("•", "one", 0), b[2]); assertEquals(MdBlock.Item("•", "deep", 1), b[4]); assertEquals(MdBlock.Item("1.", "first", 0), b[5])
        assertEquals(MdBlock.Quote("quote"), b[6]); assertEquals(MdBlock.Code(listOf("code here")), b[7]); assertEquals(MdBlock.Rule, b[8])
        assertEquals(MdBlock.Table(listOf(listOf("a", "b"), listOf("1", "2"))), b[9])
    }

    @Test fun inlineStylesAndLinks() {
        val a = Markdown.inline("a **b** *c* `d` [e](http://x) f")
        assertEquals("a b c d e f", a.text)
        assertEquals(3, a.spanStyles.size)
    }

    @Test fun unmatchedMarksStayAsText() {
        assertEquals("2 * 3 and **open", Markdown.inline("2 * 3 and **open").text)
        assertTrue(Markdown.parse("").isEmpty())
    }
}
