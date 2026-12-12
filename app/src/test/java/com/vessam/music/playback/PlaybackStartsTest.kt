package com.vessam.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackStartsTest {
    @Test fun countOnlyActualPlaybackAndAllowNewOccurrences() {
        val starts = PlaybackStarts()
        assertNull(starts.update("a", playing = false, transitioned = true))
        assertEquals("a", starts.update("a", playing = true, transitioned = false))
        assertNull(starts.update("a", playing = false, transitioned = false))
        assertNull(starts.update("a", playing = true, transitioned = false))
        assertEquals("a", starts.update("a", playing = true, transitioned = true))
        assertEquals("b", starts.update("b", playing = true, transitioned = true))
    }
}
