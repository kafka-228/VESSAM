package com.vessam.music.effects

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveBackgroundTest {
    @Test fun onlyVisibleReactiveBackgroundsNeedAudio() {
        val defaults = LiveBackgroundSettings()
        val pulse = defaults.copy(mode = LiveBackgroundMode.PULSE)
        assertFalse(defaults.needsAudio)
        assertTrue(pulse.needsAudio)
        assertFalse(pulse.copy(reactive = false).needsAudio)
        assertFalse(pulse.copy(brightness = 0f).needsAudio)
        assertFalse(pulse.copy(intensity = 0f).needsAudio)
        assertFalse(pulse.copy(dim = 1f).needsAudio)
    }

    @Test fun soundRisesGraduallyAndSilenceReleasesMoreSlowly() {
        val step = .032f
        val first = backgroundEnergy(0f, 1f, 1f, step)
        assertTrue(first in .10f.. .18f)
        var energy = first
        repeat(30) { energy = backgroundEnergy(energy, 1f, 1f, step) }
        assertTrue(energy in .98f..1f)
        val released = backgroundEnergy(energy, 0f, 1f, step)
        assertTrue(released < energy && energy - released < first)
        energy = released
        repeat(100) { energy = backgroundEnergy(energy, 0f, 1f, step) }
        assertTrue(energy < .002f)
    }

    @Test fun sensitivityChangesResponseAndSignalIsBounded() {
        val low = backgroundEnergy(0f, .12f, .5f, .032f)
        val high = backgroundEnergy(0f, .12f, 3f, .032f)
        assertTrue(high > low)
        assertEquals(0f, backgroundEnergy(0f, -.3f, 3f, .032f), 0f)
        assertEquals(1f, backgroundEnergy(1f, 10f, 3f, 5f), 0f)
    }
}
