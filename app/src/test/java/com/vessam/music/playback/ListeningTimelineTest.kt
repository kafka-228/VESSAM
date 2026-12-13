package com.vessam.music.playback

import com.vessam.music.library.ListeningPlay
import com.vessam.music.library.ListeningSegment
import org.junit.Assert.*
import org.junit.Test

class ListeningTimelineTest {
    private val plays = mutableListOf<ListeningPlay>()
    private val segments = mutableMapOf<String, ListeningSegment>()
    private var nextId = 0
    private val track = PlayedTrack("content://track/1", "Song", "Artist", "Album")
    private val timeline = ListeningTimeline({ (++nextId).toString() }) { play, segment ->
        if (plays.none { it.id == play.id }) plays.add(play)
        if (segment != null) segments[segment.startId] = segment
    }

    @Test fun resumesAndCheckpointsDoNotDuplicatePlaysOrAddPausedTime() {
        timeline.update(track, false, true, 1000, 100)
        assertTrue(plays.isEmpty())
        timeline.update(track, true, false, 2000, 200)
        timeline.checkpoint(450)
        timeline.checkpoint(450)
        timeline.update(track, false, false, 5000, 700)
        timeline.update(track, true, false, 10000, 5700)
        timeline.update(null, false, false, 10200, 5900)
        assertEquals(1, plays.size)
        assertEquals(listOf(2000L to 2500L, 10000L to 10200L), segments.values.map { it.startMs to it.endMs })
    }

    @Test fun repeatingTheSameItemStartsANewPlayAndClosesThePreviousSegment() {
        timeline.update(track, true, true, 1000, 100)
        timeline.update(track, true, true, 1500, 600)
        timeline.checkpoint(850)
        assertEquals(2, plays.size)
        assertEquals(listOf(500L, 250L), segments.values.map { it.endMs - it.startMs })
        assertEquals(plays.map { it.id }, segments.values.map { it.playId })
    }

    @Test fun resetStartsMeasuringAnActiveTrackAtTheResetTimestamp() {
        timeline.update(track, true, true, 1000, 100)
        timeline.checkpoint(350)
        timeline.reset(1500, 600)
        plays.clear()
        segments.clear()
        timeline.checkpoint(600)
        assertTrue(plays.isEmpty())
        timeline.checkpoint(700)
        assertEquals(1500L, plays.single().startedAt)
        assertEquals(100L, segments.values.single().let { it.endMs - it.startMs })
    }
}
