package com.vessam.music.library

data class Track(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val folder: String,
    val artwork: String?,
    val durationMs: Long,
    val genres: List<String> = emptyList()
)

enum class LibraryOrder { TITLE, ARTIST, ALBUM, FOLDER, GENRE }

fun visibleTracks(
    tracks: List<Track>, query: String, order: LibraryOrder,
    favorites: Set<String>, favoritesOnly: Boolean
): List<Track> {
    val needle = query.trim()
    return tracks.filter { track ->
        (!favoritesOnly || track.uri in favorites) &&
            (listOf(track.title, track.artist, track.album, track.folder).any { it.contains(needle, ignoreCase = true) } ||
                track.genres.any { it.contains(needle, ignoreCase = true) })
    }.sortedWith(compareBy<Track> {
        when (order) {
            LibraryOrder.TITLE, LibraryOrder.GENRE -> it.title
            LibraryOrder.ARTIST -> it.artist
            LibraryOrder.ALBUM -> it.album
            LibraryOrder.FOLDER -> it.folder
        }.lowercase()
    }.thenBy { it.title.lowercase() }.thenBy { it.uri })
}

/** Input is already filtered and sorted by title. The empty key represents untagged audio. */
fun groupByGenre(tracks: List<Track>): Map<String, List<Track>> {
    val groups = sortedMapOf<String, MutableList<Track>>(String.CASE_INSENSITIVE_ORDER)
    val untagged = mutableListOf<Track>()
    for (track in tracks) {
        val tags = track.genres.map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() }
        if (tags.isEmpty()) untagged.add(track)
        for (tag in tags) groups.getOrPut(tag) { mutableListOf() }.add(track)
    }
    return groups.toMutableMap().apply { if (untagged.isNotEmpty()) put("", untagged) }
}

fun libraryGroups(tracks: List<Track>, category: LibraryOrder): Map<String, List<Track>> = when (category) {
    LibraryOrder.TITLE -> emptyMap()
    LibraryOrder.GENRE -> groupByGenre(tracks)
    LibraryOrder.ARTIST -> tracks.groupBy { it.artist }
    LibraryOrder.ALBUM -> tracks.groupBy { it.album }
    LibraryOrder.FOLDER -> tracks.groupBy { it.folder }
}
