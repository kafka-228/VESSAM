package com.vessam.music.library

data class HomeAlbum(val tracks: List<Track>) {
    val cover = tracks.firstOrNull { it.artwork != null } ?: tracks.first()
    val title = tracks.first().album
}

data class HomeLibrary(
    val tracks: List<Track> = emptyList(),
    val recent: List<Track> = emptyList(),
    val favorites: List<Track> = emptyList(),
    val popular: List<Track> = emptyList(),
    val albums: List<HomeAlbum> = emptyList()
)

fun homeLibrary(tracks: List<Track>, favorites: Set<String>, history: List<ListeningHistory>): HomeLibrary {
    val available = tracks.associateBy(Track::uri)
    val played = history.filter { it.uri in available }
    val recentOrder = compareByDescending<ListeningHistory> { it.lastPlayedAt }.thenBy { it.uri }
    val sorted = tracks.sortedBy { it.title.lowercase() }
    val albums = sorted.filter { it.album.isNotBlank() }
        .groupBy { it.album to (it.artwork ?: it.artist) }
        .values.map(::HomeAlbum).sortedBy { it.title.lowercase() }
    return HomeLibrary(sorted,
        played.sortedWith(recentOrder).take(16).mapNotNull { available[it.uri] },
        sorted.filter { it.uri in favorites },
        played.sortedWith(compareByDescending<ListeningHistory> { it.plays }.then(recentOrder))
            .take(16).mapNotNull { available[it.uri] },
        albums)
}
