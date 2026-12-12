package com.vessam.music.library

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeLibraryTest {
    @Test fun homeRanksAvailableMusicAndKeepsSameNamedAlbumsSeparate() {
        val a = Track("a", "One", "Artist", "Hits", "", "art-1", 10)
        val b = a.copy(uri = "b", title = "Two", artist = "Guest")
        val c = a.copy(uri = "c", title = "Three", artwork = "art-2")
        val home = homeLibrary(listOf(a, b, c), setOf("b", "gone"), listOf(
            ListeningHistory("a", 10, 4), ListeningHistory("b", 20, 1), ListeningHistory("gone", 30, 8)
        ))
        assertEquals(listOf(b, a), home.recent)
        assertEquals(listOf(a, b), home.popular)
        assertEquals(listOf(b), home.favorites)
        assertEquals(listOf(listOf(a, b), listOf(c)), home.albums.map { it.tracks })
    }
}
