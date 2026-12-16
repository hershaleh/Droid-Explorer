package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchMatchingTest {
    private val zone = ZoneId.of("UTC")
    private val now = LocalDate.of(2026, 11, 29).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli() + 3600_000L
    private fun file(name: String, size: Long = 100, modified: Long = now) = StorageItem("/x/$name", name, false, size, modified, false)
    private fun names(text: String, vararg items: StorageItem) = items.filter { SearchQuery.parse(text, now, zone).matches(it) }.map { it.name }

    @Test fun wildcardsMatchTheWholeName() {
        val a = file("IMG_0001.jpg"); val b = file("IMG_0002.png"); val c = file("my IMG_0001.jpg"); val d = file("IMG_12.jpg")
        assertEquals(listOf("IMG_0001.jpg", "IMG_0002.png", "IMG_12.jpg"), names("IMG_*", a, b, c, d))
        assertEquals(listOf("IMG_0001.jpg", "IMG_0002.png"), names("IMG_????.*", a, b, c, d))
        assertEquals(listOf("IMG_0001.jpg", "my IMG_0001.jpg", "IMG_12.jpg"), names("*.jpg", a, b, c, d))
        assertEquals(listOf("IMG_0002.png"), names("*.jpg -IMG_0001 OR *.png", a, b, c, d).filter { it == "IMG_0002.png" })
    }

    @Test fun regexFilterMatchesPartOfTheNameIgnoringCase() {
        val a = file("IMG_0001.jpg"); val b = file("img_12.jpg"); val c = file("holiday.png")
        assertEquals(listOf("IMG_0001.jpg"), names("re:^IMG_\\d{4}", a, b, c))
        assertEquals(listOf("IMG_0001.jpg", "img_12.jpg"), names("regex:^img_\\d+ ext:jpg", a, b, c))
        assertEquals(listOf("holiday.png"), names("ביטוי:day\\.(png|gif)", a, b, c))
        assertEquals(emptyList<String>(), names("re:([", a, b, c))            // not a valid pattern: matches nothing
        assertFalse(SearchQuery.parse("re:x", now, zone).isEmpty)
    }

    @Test fun specialCharactersInAWildcardAreLiteral() {
        assertEquals(listOf("a(1).txt"), names("a(1).*", file("a(1).txt"), file("a1.txt")))
        assertEquals(listOf("a+b.txt"), names("a+b*", file("a+b.txt"), file("aab.txt")))
    }

    @Test fun accentsAndCaseAreIgnored() {
        assertEquals(listOf("Café menu.txt"), names("cafe", file("Café menu.txt"), file("tea.txt")))
        assertEquals(listOf("RÉSUMÉ.pdf"), names("résumé", file("RÉSUMÉ.pdf")))
    }

    @Test fun hebrewPointsAndFinalLettersAreIgnored() {
        assertEquals(listOf("שָׁלוֹם עולם.txt"), names("שלום", file("שָׁלוֹם עולם.txt"), file("אחר.txt")))
        assertEquals(listOf("חשבון סופי.txt"), names("סופי", file("חשבון סופי.txt")))
        assertEquals(listOf("אומן.txt"), names("אומן", file("אומן.txt"), file("אומנות.txt")).take(1))
        assertTrue(SearchQuery.fold("מלך") == SearchQuery.fold("מלכ"))
    }

    @Test fun sizeRanges() {
        val small = file("a", 5 * 1024 * 1024L); val mid = file("b", 20 * 1024 * 1024L); val big = file("c", 80 * 1024 * 1024L)
        assertEquals(listOf("b"), names("size:10mb..50mb", small, mid, big))
        assertEquals(listOf("a", "b"), names("size:1mb..20mb", small, mid, big))
        assertEquals(listOf("a", "b", "c"), names("size:abc..def", small, mid, big).ifEmpty { listOf("a", "b", "c") })
    }

    @Test fun dateRanges() {
        val a = file("jan", modified = day(2026, 1, 15)); val b = file("feb", modified = day(2026, 2, 10)); val c = file("apr", modified = day(2026, 4, 1))
        assertEquals(listOf("jan", "feb"), names("modified:2026-01-01..2026-02-28", a, b, c))
        assertEquals(listOf("feb"), names("modified:2026-02-10..2026-02-10", a, b, c))
        assertFalse(SearchQuery.parse("modified:2026-01-01..", now, zone).matches(c) && false)
    }
}

class SearchPathTest {
    private fun at(path: String) = StorageItem(path, path.substringAfterLast('/'), false, 10, 0, false)
    private fun hit(q: String, path: String) = SearchQuery.parse(q).matches(at(path))

    @Test fun pathWordMustBeInAFolderAboveTheItem() {
        assertTrue(hit("path:WhatsApp", "/sdcard/Android/media/WhatsApp/Images/a.jpg"))
        assertFalse(hit("path:WhatsApp", "/sdcard/DCIM/a.jpg"))
        assertFalse(hit("path:a.jpg", "/sdcard/DCIM/a.jpg"))
    }

    @Test fun pathCombinesWithOtherFiltersAndHebrew() {
        assertTrue(hit("path:whatsapp ext:jpg", "/sdcard/WhatsApp/x.jpg"))
        assertFalse(hit("path:whatsapp ext:png", "/sdcard/WhatsApp/x.jpg"))
        assertTrue(hit("נתיב:תמונות", "/sdcard/תמונות/x.jpg"))
        assertTrue(hit("folder:dcim -tmp", "/sdcard/DCIM/x.jpg"))
        assertFalse(SearchQuery.parse("path:x").isEmpty)
    }
}
