package com.vessam.music.library

data class Track(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val folder: String,
    val artwork: String?,
    val durationMs: Long
)

enum class LibraryOrder { TITLE, ARTIST, ALBUM, FOLDER }

fun visibleTracks(
    tracks: List<Track>, query: String, order: LibraryOrder,
    favorites: Set<String>, favoritesOnly: Boolean
): List<Track> {
    val needle = query.trim()
    return tracks.filter { track ->
        (!favoritesOnly || track.uri in favorites) &&
            listOf(track.title, track.artist, track.album, track.folder).any { it.contains(needle, ignoreCase = true) }
    }.sortedWith(compareBy<Track> {
        when (order) {
            LibraryOrder.TITLE -> it.title
            LibraryOrder.ARTIST -> it.artist
            LibraryOrder.ALBUM -> it.album
            LibraryOrder.FOLDER -> it.folder
        }.lowercase()
    }.thenBy { it.title.lowercase() }.thenBy { it.uri })
}
