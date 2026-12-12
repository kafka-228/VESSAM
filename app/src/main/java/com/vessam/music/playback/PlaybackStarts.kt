package com.vessam.music.playback

/** Count a playback occurrence only once, even when it buffers or resumes from pause. */
internal class PlaybackStarts {
    private var counted = false

    fun update(uri: String?, playing: Boolean, transitioned: Boolean): String? {
        if (transitioned || uri == null) counted = false
        if (!playing || uri == null || counted) return null
        counted = true
        return uri
    }
}
