package com.vessam.music.appearance

import org.junit.Assert.*
import org.junit.Test

class AppearanceTest {
    @Test fun recognizesOpaqueHexColorsAndKeepsContrast() {
        assertEquals(0x0080C0, parseHexColor(" #0080c0 "))
        assertNull(parseHexColor("#80ffffff"))
        assertNull(parseHexColor("#080ZZ0"))
        for (base in listOf(0x000000, 0x757575, 0xB0B0B0, 0xFFFFFF)) {
            val readable = readableAccent(base, base, base)
            assertTrue(contrast(readable, base) >= 4.5)
            assertEquals(0x80FFE1, readableAccent(0x80FFE1, 0x08090C, 0x12151B))
        }
    }

    @Test fun motionCanStopOrScaleTransitions() {
        assertEquals(0, motionDuration(330, 0f))
        assertEquals(165, motionDuration(330, .5f))
        assertEquals(330, motionDuration(330, 1f))
    }
}
