package com.vessam.music.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackTimeTest {
    @Test fun formatsElapsedAndRemainingAcrossHourBoundary() {
        assertEquals("0:00", playbackTime(-1000))
        assertEquals("3:05", playbackTime(185_990))
        assertEquals("59:59", playbackTime(3_599_999))
        assertEquals("1:00:00", playbackTime(3_600_000))
        assertEquals("1:01:07", playbackTime(3_667_000))
    }
}
