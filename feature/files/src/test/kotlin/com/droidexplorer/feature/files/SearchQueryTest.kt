package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.StorageItem
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchQueryTest {
    private val zone = ZoneId.of("UTC")
    private val now = LocalDate.of(2026, 11, 29).atStartOfDay(zone).toInstant().toEpochMilli() + 10 * 3600_000L
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(zone).toInstant().toEpochMilli() + 3600_000L

    private fun file(name: String, size: Long = 100, modified: Long = now, dir: Boolean = false) =
        StorageItem("/x/$name", name, dir, size, modified, name.startsWith("."))

    private fun q(text: String) = SearchQuery.parse(text, now, zone)
    private fun names(text: String, vararg items: StorageItem) = items.filter { q(text).matches(it) }.map { it.name }

    @Test fun wordsAreAndedAndCaseInsensitive() {
        val a = file("Holiday Photo.jpg"); val b = file("photo.png"); val c = file("holiday.txt")
        assertEquals(listOf("Holiday Photo.jpg"), names("photo holiday", a, b, c))
        assertEquals(listOf("Holiday Photo.jpg", "photo.png"), names("PHOTO", a, b, c))
    }

    @Test fun orExclusionAndQuotedPhrases() {
        val a = file("cat.jpg"); val b = file("dog.jpg"); val c = file("bird.jpg"); val d = file("my file.txt")
        assertEquals(listOf("cat.jpg", "dog.jpg"), names("cat OR dog", a, b, c))
        assertEquals(listOf("cat.jpg", "bird.jpg"), names("jpg -dog", a, b, c))
        assertEquals(listOf("my file.txt"), names("\"my file\"", a, d))
    }

    @Test fun kindFilters() {
        val pic = file("a.jpg"); val vid = file("b.mp4"); val folder = file("pics", dir = true); val doc = file("c.pdf"); val txt = file("n.md"); val unknown = file("x.bin")
        assertEquals(listOf("a.jpg"), names("kind:image", pic, vid, folder, doc, txt, unknown))
        assertEquals(listOf("pics"), names("kind:folder", pic, folder))
        assertEquals(listOf("c.pdf"), names("kind:document", pic, doc, txt))
        assertEquals(listOf("n.md"), names("kind:text", pic, txt, unknown))
        assertEquals(listOf("a.jpg", "b.mp4"), names("kind:image kind:video", pic, vid, doc))
        assertEquals(listOf("a.jpg"), names("סוג:תמונה", pic, vid))
        assertEquals(emptyList<String>(), names("kind:nonsense", pic))
    }

    @Test fun extensionFilter() {
        assertEquals(listOf("a.txt"), names("ext:txt", file("a.txt"), file("b.md"), file("txt", dir = true)))
        assertEquals(listOf("a.txt"), names("ext:.TXT", file("a.txt"), file("b.md")))
    }

    @Test fun sizeFilters() {
        val small = file("s", size = 500 * 1024); val big = file("b", size = 20L * 1024 * 1024); val folder = file("d", dir = true)
        assertEquals(listOf("b"), names("size:>10mb", small, big, folder))
        assertEquals(listOf("s"), names("size:<1MB", small, big, folder))
        assertEquals(listOf("s"), names("size:medium", small, big))
        assertEquals(listOf("b"), names("size:huge", small, big))
        assertEquals(listOf("b"), names("גודל:>10mb", small, big))
    }

    @Test fun dateFilters() {
        val today = file("t", modified = now - 3600_000L)
        val yesterday = file("y", modified = day(2026, 11, 28))
        val lastMonth = file("m", modified = day(2026, 10, 15))
        val lastYear = file("l", modified = day(2025, 6, 1))
        val all = arrayOf(today, yesterday, lastMonth, lastYear)
        assertEquals(listOf("t"), names("modified:today", *all))
        assertEquals(listOf("y"), names("date:yesterday", *all))
        assertEquals(listOf("t", "y"), names("modified:thismonth", *all))
        assertEquals(listOf("t", "y", "m"), names("modified:thisyear", *all))
        assertEquals(listOf("l"), names("modified:<2026-01-01", *all))
        assertEquals(listOf("m"), names("modified:2026-10-15", *all))
        assertEquals(listOf("t"), names("שונה:היום", *all))
    }

    @Test fun filtersAndWordsCombine() {
        val a = file("report.pdf", size = 5L * 1024 * 1024); val b = file("report.txt", size = 10); val c = file("other.pdf", size = 5L * 1024 * 1024)
        assertEquals(listOf("report.pdf"), names("report kind:pdf size:>1mb", a, b, c))
    }

    @Test fun emptyAndUnknownKeysBehave() {
        assertTrue(q("").isEmpty)
        assertTrue(q("   ").isEmpty)
        assertFalse(q("kind:image").isEmpty)
        // "http:" is not a filter, so it is an ordinary word.
        assertEquals(listOf("http:x"), names("http:x", file("http:x"), file("other")))
    }

    @Test fun filterEditingForTheOptionsMenu() {
        assertEquals("cat kind:image", SearchQuery.withFilter("cat", "kind", "image"))
        assertEquals("cat kind:video", SearchQuery.withFilter("cat kind:image", "kind", "video"))
        assertEquals("cat", SearchQuery.withFilter("cat kind:image", "kind", null))
        assertEquals("cat", SearchQuery.withFilter("cat type:image", "kind", null))
        assertTrue(SearchQuery.hasFilter("a size:>10mb", "size", ">10mb"))
        assertFalse(SearchQuery.hasFilter("a size:>10mb", "size", ">100mb"))
    }

    @Test fun contentFilterIsParsedAndNeverMatchesFolders() {
        val query = q("content:budget תוכן:\"two words\" ext:txt")
        assertEquals(listOf("budget", "two words"), query.contentTerms)
        assertTrue(query.needsContent)
        assertFalse(q("content:x").matches(file("d", dir = true)))
        assertTrue(q("content:x").matches(file("a.txt")))
        assertFalse(q("content:x").isEmpty)
    }

    @Test fun plainWordsBecomeContentSearch() {
        assertEquals("content:\"hello\" content:\"big cat\" -no kind:text", SearchQuery.asContentSearch("hello \"big cat\" -no kind:text"))
        assertEquals(listOf("hello"), q(SearchQuery.asContentSearch("hello")).contentTerms)
    }

    @Test fun suggestionsOfferEarlierSearchesContainingTheTypedText() {
        val entries = listOf("/a\tholiday photos", "/b\tHoliday photos", "/a\tmy holiday", "/a\tbudget", "/a\tholiday")
        assertEquals(listOf("/a\tholiday photos", "/a\tmy holiday"), SearchQuery.suggestions("holiday", entries))
        assertEquals(emptyList<String>(), SearchQuery.suggestions("  ", entries))
        assertEquals(1, SearchQuery.suggestions("holiday", entries, limit = 1).size)
    }
}
