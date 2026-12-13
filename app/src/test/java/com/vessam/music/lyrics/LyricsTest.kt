package com.vessam.music.lyrics

import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    @Test fun sortsRepeatedTimeTagsAndRetainsSilentIntervals() {
        val lyrics = requireNotNull(parseLyrics(
            "\uFEFF[ar:Artist]\r\n[00:04.25][00:01.2] First\r\n" +
                "[00:03]\r\n[00:08.001]<00:08.100> Last"
        ))
        assertTrue(lyrics.synchronized)
        assertEquals(listOf(1200L, 3000L, 4250L, 8001L), lyrics.lines.map { it.timeMs })
        assertEquals(listOf("First", "", "First", "Last"), lyrics.lines.map { it.text })
        assertEquals(1, lyrics.activeLine(3000, 0))
    }

    @Test fun fileOffsetAndUserDelayAgreeForHighlightAndSeek() {
        val lyrics = requireNotNull(parseLyrics("[offset:+500]\n[00:01] First\n[00:02] Second"))
        assertEquals(750L, lyrics.seekPosition(0, 250))
        assertEquals(-1, lyrics.activeLine(749, 250))
        assertEquals(0, lyrics.activeLine(750, 250))
        assertEquals(1, lyrics.activeLine(1750, 250))
        assertEquals(0L, lyrics.seekPosition(0, -1000))
    }

    @Test fun plainTextKeepsUnicodeAndBinaryContentIsRejected() {
        val bytes = "Первая строка\r\nSecond line".toByteArray(Charsets.UTF_16)
        val lyrics = requireNotNull(decodeLyricText(bytes)?.let(::parseLyrics))
        assertFalse(lyrics.synchronized)
        assertEquals(listOf("Первая строка", "Second line"), lyrics.lines.map { it.text })
        assertEquals(-1, lyrics.activeLine(2000, 0))
        assertNull(parseLyrics("[ar:Artist]\n[00:00]"))
        assertNull(decodeLyricText(byteArrayOf(70, 0, 69)))
        assertNull(byteArrayOf(1, 2, 3).inputStream().readBounded(2))
    }

    @Test fun extractsLyricsFromSupportedId3Frames() {
        fun id3(version: Int, uslt: ByteArray, frameFormatFlags: Int = 0): ByteArray {
            val frame = "USLT".toByteArray() + byteArrayOf(0, 0, 0, uslt.size.toByte(), 0, frameFormatFlags.toByte()) + uslt
            return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0, 0, 0, 0, frame.size.toByte()) + frame
        }
        val utf8 = byteArrayOf(3) + "eng\u0000Слово".toByteArray()
        val latin = byteArrayOf(0) + "engComments\u0000Café".toByteArray(Charsets.ISO_8859_1)
        val version4 = requireNotNull(readEmbeddedLyrics(id3(4, utf8).inputStream()))
        val version3 = requireNotNull(readEmbeddedLyrics(id3(3, latin).inputStream()))
        assertEquals("Слово", version4.lines.single().text)
        assertEquals("Café", version3.lines.single().text)
        assertNull(readEmbeddedLyrics(id3(4, utf8, frameFormatFlags = 4).inputStream()))
        assertNull(readEmbeddedLyrics(id3(4, utf8).dropLast(2).toByteArray().inputStream()))
    }
}
