package com.vessam.music.effects

import com.vessam.music.visualizer.VisualizerFrameRate
import org.junit.Assert.*
import org.junit.Test

class FxQualityTest {
    @Test fun modeCapsHonorFramePreferenceAndPowerSaver() {
        assertEquals(VisualizerFrameRate.FPS_30, FxQuality.ECONOMY.cap(VisualizerFrameRate.FPS_60))
        assertEquals(VisualizerFrameRate.FPS_30, FxQuality.MAXIMUM.cap(VisualizerFrameRate.FPS_30))
        assertEquals(VisualizerFrameRate.FPS_60, FxQuality.BALANCED.cap(VisualizerFrameRate.FPS_60))
        assertEquals(FxQuality.ECONOMY, FxQuality.MAXIMUM.effective(powerSaving = true))
        assertEquals(FxQuality.MAXIMUM, FxQuality.MAXIMUM.effective(powerSaving = false))
        assertTrue(FxQuality.ECONOMY.particles < FxQuality.BALANCED.particles)
        assertTrue(FxQuality.BALANCED.backgroundParticles < FxQuality.MAXIMUM.backgroundParticles)
        assertEquals(128, FxQuality.MAXIMUM.spectrumBands)
    }

    @Test fun fastDisplaysKeepTheRequestedCadenceAndSkipCatchUpFrames() {
        for (profile in FxQuality.entries) {
            val pacer = FxFramePacer(profile.frameRate)
            val drawn = (0 until 240).count { frame -> pacer.step(frame * 1_000_000_000L / 120) != null }
            assertEquals(profile.frameRate.fps * 2, drawn)
            assertEquals(.08f, pacer.step(5_000_000_000L)!!, 0f)
            assertNull(pacer.step(5_001_000_000L))
        }
    }
}
