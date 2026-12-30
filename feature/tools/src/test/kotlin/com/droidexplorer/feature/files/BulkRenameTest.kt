package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BulkRenameTest {
    private fun file(name: String, dir: String = "/d", modified: Long = 0L) = StorageItem("$dir/$name", name, false, 1, modified, false)
    private fun folder(name: String) = StorageItem("/d/$name", name, true, 0, 0, false)
    private fun names(items: List<StorageItem>, r: BulkRenameRules) = items.mapIndexed { i, it -> BulkRename.newName(it, i, r) }

    @Test fun replaceKeepsTheExtensionAndIgnoresCaseUnlessAsked() {
        val items = listOf(file("IMG_001.JPG"), file("img_002.jpg"))
        assertEquals(listOf("Photo_001.JPG", "Photo_002.jpg"), names(items, BulkRenameRules(find = "img", replace = "Photo")))
        assertEquals(listOf("IMG_001.JPG", "Photo_002.jpg"), names(items, BulkRenameRules(find = "img", replace = "Photo", matchCase = true)))
        // the extension is not searched
        assertEquals(listOf("a.jpg"), names(listOf(file("a.jpg")), BulkRenameRules(find = "jpg", replace = "x")))
    }

    @Test fun regexReplaceUsesGroupsAndAnInvalidPatternChangesNothing() {
        val items = listOf(file("IMG_2026-11-29_a.jpg"), file("notes.txt"))
        assertEquals(listOf("29.11.2026_a.jpg", "notes.txt"), names(items, BulkRenameRules(find = "IMG_(\\d{4})-(\\d{2})-(\\d{2})", replace = "$3.$2.$1", regex = true)))
        assertEquals(listOf("IMG_2026-11-29_a.jpg", "notes.txt"), names(items, BulkRenameRules(find = "([", replace = "x", regex = true)))
        assertEquals(listOf("X_2026-11-29_a.jpg", "notes.txt"), names(items, BulkRenameRules(find = "^img", replace = "X", regex = true)))
        assertEquals(listOf("IMG_2026-11-29_a.jpg", "notes.txt"), names(items, BulkRenameRules(find = "^img", replace = "X", regex = true, matchCase = true)))
    }

    @Test fun removeCharactersFromTheStartAndEnd() {
        assertEquals(listOf("report.pdf"), names(listOf(file("copy of report-final.pdf")), BulkRenameRules(removeFirst = 8, removeLast = 6)))
    }

    @Test fun lettersAreChangedInEnglishAndHebrewStaysAsIs() {
        val r = { c: LetterCase -> names(listOf(file("my holiday photo דוח.TXT")), BulkRenameRules(letterCase = c)).single() }
        assertEquals("my holiday photo דוח.TXT", r(LetterCase.KEEP))
        assertEquals("my holiday photo דוח.TXT", r(LetterCase.LOWER))
        assertEquals("MY HOLIDAY PHOTO דוח.TXT", r(LetterCase.UPPER))
        assertEquals("My Holiday Photo דוח.TXT", r(LetterCase.WORDS))
    }

    @Test fun prefixSuffixAndNumbering() {
        val items = listOf(file("a.txt"), file("b.txt"), file("c.txt"))
        assertEquals(listOf("new-a-old.txt", "new-b-old.txt", "new-c-old.txt"), names(items, BulkRenameRules(prefix = "new-", suffix = "-old")))
        assertEquals(listOf("a 007.txt", "b 008.txt", "c 009.txt"), names(items, BulkRenameRules(number = Spot.END, numberStart = 7, numberDigits = 3)))
        assertEquals(listOf("1 a.txt", "2 b.txt", "3 c.txt"), names(items, BulkRenameRules(number = Spot.START)))
    }

    @Test fun dateComesFromTheModifiedTime() {
        val item = file("a.txt", modified = 1_700_000_000_000L) // 2023-11-14 (UTC)
        val n = names(listOf(item), BulkRenameRules(date = Spot.START, datePattern = "yyyy")).single()
        assertEquals("2023 a.txt", n)
    }

    @Test fun foldersAndDotFilesHaveNoExtension() {
        assertEquals("v1.2 x", BulkRename.newName(folder("v1.2"), 0, BulkRenameRules(suffix = " x")))
        assertEquals(".bashrc2", BulkRename.newName(file(".bashrc"), 0, BulkRenameRules(suffix = "2")))
    }

    @Test fun unchangedAndInvalidNames() {
        val plans = BulkRename.plan(listOf(file("a.txt"), file("b.txt")), BulkRenameRules(find = "b", replace = "/"), emptyMap())
        assertEquals(PlanStatus.UNCHANGED, plans[0].status)
        assertEquals(PlanStatus.INVALID, plans[1].status)
        assertFalse(BulkRename.canApply(plans))
        assertEquals(PlanStatus.INVALID, BulkRename.plan(listOf(file("a.txt")), BulkRenameRules(find = "a", replace = ""), emptyMap()).single().status)
    }

    @Test fun twoItemsWithTheSameNewNameAreFlagged() {
        val clash = BulkRename.plan(listOf(file("x1.txt"), file("X1.TXT")), BulkRenameRules(find = "X", replace = "y"), emptyMap())
        assertTrue(clash.all { it.status == PlanStatus.DUPLICATE })
        assertFalse(BulkRename.canApply(clash))
    }

    @Test fun anExistingOtherItemBlocksButARenamedOneDoesNot() {
        val siblings = mapOf("/d" to setOf("a.txt", "b.txt", "keep.txt"))
        // a -> keep clashes with the item that stays
        val blocked = BulkRename.plan(listOf(file("a.txt")), BulkRenameRules(find = "a", replace = "keep"), siblings)
        assertEquals(PlanStatus.EXISTS, blocked.single().status)
        // a -> b while b keeps its name
        val chain = BulkRename.plan(listOf(file("a.txt"), file("b.txt")), BulkRenameRules(find = "a", replace = "b"), siblings)
        assertEquals(PlanStatus.UNCHANGED, chain[1].status)
        assertEquals(PlanStatus.DUPLICATE, chain[0].status) // b.txt stays, so a -> b would give two items one name
        val moving = BulkRename.plan(listOf(file("a.txt"), file("b.txt")), BulkRenameRules(suffix = "1"), siblings)
        assertTrue(BulkRename.canApply(moving))
    }

    @Test fun sameNamesInDifferentFoldersAreNotAClash() {
        val plans = BulkRename.plan(listOf(file("a.txt", "/d"), file("a.txt", "/e")), BulkRenameRules(prefix = "x"), emptyMap())
        assertTrue(BulkRename.canApply(plans))
    }
}
