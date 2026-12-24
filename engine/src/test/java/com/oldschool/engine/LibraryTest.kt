package com.oldschool.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryTest {

    private fun track(id: Long, path: String, title: String, artist: String, album: String, dur: Long) =
        AudioFile(id, path, title, artist, album, 1L, dur)

    @Test
    fun parseFolderArtistYearAlbum() {
        val (artist, year, title) = Library.parseFolder("Artist [2020] - Album Name")
        assertEquals("Artist", artist)
        assertEquals("2020", year)
        assertEquals("Album Name", title)
    }

    @Test
    fun parseFolderKeepsCommasAndParens() {
        val (artist, year, title) = Library.parseFolder("Tyler, The Creator [2021] - CALL ME IF YOU GET LOST (The Estate Sale)")
        assertEquals("Tyler, The Creator", artist)
        assertEquals("2021", year)
        assertEquals("CALL ME IF YOU GET LOST (The Estate Sale)", title)
    }

    @Test
    fun parseFolderPlainName() {
        val (artist, year, title) = Library.parseFolder("OLD_STAFTAT")
        assertEquals("", artist)
        assertEquals("", year)
        assertEquals("OLD_STAFTAT", title)
    }

    @Test
    fun parseFolderBadYearStaysPlain() {
        val (_, year, title) = Library.parseFolder("Band [20] - Album")
        assertEquals("", year)
        assertEquals("Band [20] - Album", title)
    }

    @Test
    fun sortByTitleIsCaseInsensitiveAndStable() {
        val list = listOf(
            track(1, "/a", "beta", "x", "alb", 10),
            track(2, "/b", "Alpha", "x", "alb", 10),
            track(3, "/c", "gamma", "x", "alb", 10)
        )
        val sorted = Library.sortedBy(list, Library.SORT_TITLE)
        assertEquals(listOf("Alpha", "beta", "gamma"), sorted.map { it.title })
        assertEquals(listOf("beta", "Alpha", "gamma"), list.map { it.title })
    }

    @Test
    fun sortByArtistBreaksTiesByTitle() {
        val list = listOf(
            track(1, "/a", "z", "Bob", "alb", 10),
            track(2, "/b", "a", "alice", "alb", 10),
            track(3, "/c", "m", "Bob", "alb", 10)
        )
        val sorted = Library.sortedBy(list, Library.SORT_ARTIST)
        assertEquals(listOf("a", "m", "z"), sorted.map { it.title })
    }

    @Test
    fun sortByLengthAscending() {
        val list = listOf(
            track(1, "/a", "a", "x", "alb", 300),
            track(2, "/b", "b", "x", "alb", 100),
            track(3, "/c", "c", "x", "alb", 200)
        )
        assertEquals(listOf(100L, 200L, 300L), Library.sortedBy(list, Library.SORT_LENGTH).map { it.duration })
    }

    @Test
    fun sortByAlbumThenTitle() {
        val list = listOf(
            track(1, "/a", "two", "x", "B", 10),
            track(2, "/b", "one", "x", "A", 10),
            track(3, "/c", "one", "x", "B", 10)
        )
        assertEquals(listOf("one", "one", "two"), Library.sortedBy(list, Library.SORT_ALBUM).map { it.title })
    }

    @Test
    fun searchMatchesTitleArtistAlbum() {
        val list = listOf(
            track(1, "/a", "Honey", "Frank", "Endless", 10),
            track(2, "/b", "Other", "Tyler", "Flower Boy", 10),
            track(3, "/c", "Honey Baby", "Frank", "Endless", 10)
        )
        assertEquals(listOf("Honey", "Honey Baby"), Library.search(list, "honey").map { it.title })
    }

    @Test
    fun searchEmptyReturnsNothing() {
        val list = listOf(track(1, "/a", "x", "y", "z", 1))
        assertTrue(Library.search(list, "  ").isEmpty())
        assertTrue(Library.search(list, "").isEmpty())
    }

    @Test
    fun searchNoMatchReturnsEmpty() {
        val list = listOf(track(1, "/a", "x", "y", "z", 1))
        assertTrue(Library.search(list, "qqq").isEmpty())
    }
}
