package com.vessam.music.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryTest {
    private val first = Track("vol1/27", "Night", "Маяк", "North", "Music/Live/", null, 10000)
    private val second = Track("vol2/27", "Air", "Заря", "South", "Music/Studio/", null, 12000)
    private val tracks = listOf(first, second)

    @Test fun searchMatchesMetadataAndFolderIgnoringCase() {
        for (query in listOf("  маяК ", "night", "NORTH", "live")) {
            assertEquals(listOf(first), visibleTracks(tracks, query, LibraryOrder.TITLE, emptySet(), false))
        }
    }

    @Test fun favoritesUseTheFullVolumeUriAndRespectSearch() {
        val liked = setOf(second.uri)
        assertEquals(listOf(second), visibleTracks(tracks, "", LibraryOrder.ARTIST, liked, true))
        assertEquals(emptyList<Track>(), visibleTracks(tracks, "Night", LibraryOrder.TITLE, liked, true))
    }

    @Test fun changingSortChangesQueueOrder() {
        assertEquals(listOf(second, first), visibleTracks(tracks, "", LibraryOrder.TITLE, emptySet(), false))
        assertEquals(listOf(first, second), visibleTracks(tracks, "", LibraryOrder.ALBUM, emptySet(), false))
        assertEquals(listOf(first, second), visibleTracks(tracks, "", LibraryOrder.FOLDER, emptySet(), false))
    }
}
