package com.vessam.music.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class CrossfadeTest {
    @Test fun overlapFitsBothTracksAndOffUsesZero() {
        assertEquals(0L, overlapMillis(0, 60000, 64000))
        assertEquals(12000L, overlapMillis(12000, 60000, 64000))
        assertEquals(2250L, overlapMillis(12000, 60000, 4500))
        assertEquals(1750L, overlapMillis(12000, 3500, 4500))
    }

    @Test fun gainProgressIsClamped() {
        assertEquals(0f, fadeProgress(-20, 2000), 0f)
        assertEquals(.5f, fadeProgress(1000, 2000), 0f)
        assertEquals(1f, fadeProgress(2100, 2000), 0f)
    }
}
