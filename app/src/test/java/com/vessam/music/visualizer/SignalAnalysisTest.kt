package com.vessam.music.visualizer

import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class SignalAnalysisTest {
    @Test fun fortyEightKilohertzTonesMoveTheSpectrumAndSilenceHasNoEnergy() {
        val analyzer = SignalAnalysis()
        fun tone(bin: Int) = AudioFrame(FloatArray(FRAME_SIZE) { index ->
            (.5 * sin(2 * PI * bin * index / FRAME_SIZE)).toFloat()
        }, 48000)

        val low = analyzer.apply(tone(5))
        val high = analyzer.apply(tone(150))
        val lowPeak = low.spectrum.indices.maxBy { low.spectrum[it] }
        val highPeak = high.spectrum.indices.maxBy { high.spectrum[it] }
        assertTrue(highPeak > lowPeak + 6)
        assertEquals(.5f, low.spectrum[lowPeak], .01f)
        assertEquals(.35355f, high.rms, .001f)

        val quiet = analyzer.apply(AudioFrame(FloatArray(FRAME_SIZE), 48000))
        assertEquals(0f, quiet.rms, 0f)
        assertTrue(quiet.spectrum.all { it == 0f })
    }

    @Test fun allBandCountsResolveLogarithmicTonesAtDifferentSampleRates() {
        val analyzer = SignalAnalysis()
        for (rate in listOf(16000, 44100, 48000, 96000)) {
            for (count in visualizerBandCounts) {
                val edges = logarithmicBandEdges(rate, count)
                assertEquals(edges[1] / edges[0], edges[count] / edges[count - 1], 1e-10)
                val bin = 70
                val samples = FloatArray(FRAME_SIZE) { index ->
                    (.25 + .4 * sin(2 * PI * bin * index / FRAME_SIZE)).toFloat()
                }
                val spectrum = analyzer.apply(AudioFrame(samples, rate), count).spectrum
                assertEquals(count, spectrum.size)
                val peak = spectrum.indices.maxBy { spectrum[it] }
                assertTrue(bin.toDouble() in edges[peak]..edges[peak + 1])
                assertEquals(.4f, spectrum[peak], .001f)
                assertTrue(spectrum.first() < .001f)
            }
        }
    }

    @Test fun attackReleaseAndSmoothingControlTheEnvelopeWithoutChangingBackgroundRms() {
        val impulse = VisualSignal(FloatArray(2), floatArrayOf(0f, .8f, 0f), .4f)
        val silence = VisualSignal(FloatArray(2), FloatArray(3), 0f)
        val quick = VisualizerSettings(attack = .02f, release = .08f, smoothing = 0f)
        val slow = quick.copy(attack = .15f, release = .60f)
        val fastEnvelope = VisualizerEnvelope()
        val slowEnvelope = VisualizerEnvelope()
        val fastFrame = fastEnvelope.apply(impulse, quick, .03f)
        val slowFrame = slowEnvelope.apply(impulse, slow, .03f)
        assertTrue(fastFrame.level > slowFrame.level)
        assertEquals(.4f, slowFrame.rms, 0f)
        assertEquals(0f, fastFrame.spectrum.first(), 0f)
        val smoothFrame = VisualizerEnvelope().apply(impulse, quick.copy(smoothing = 1f), .03f)
        assertTrue(smoothFrame.spectrum.first() > 0f)
        assertTrue(smoothFrame.spectrum[1] < fastFrame.spectrum[1])
        val released = fastEnvelope.apply(silence, quick, .1f)
        assertTrue(released.level / fastFrame.level < slowEnvelope.apply(silence, slow, .1f).level / slowFrame.level)
        assertEquals(0f, released.rms, 0f)
    }

    @Test fun previousPreferencesKeepTheirModeAndNewFieldsHaveSafeDefaults() {
        val restored = readVisualizerSettings(preferencesOf(
            stringPreferencesKey("visualizer_mode") to "WAVE",
            stringPreferencesKey("visualizer_color") to "GOLD",
            stringPreferencesKey("player_visualization") to "ORBIT",
            intPreferencesKey("visualizer_bands") to 24,
            floatPreferencesKey("visualizer_release") to Float.NaN
        ))
        assertEquals(VisualizerMode.WAVE, restored.mode)
        assertEquals(VisualizerColor.GOLD, restored.color)
        assertEquals(PlayerVisualization.ORBIT, restored.playerMode)
        assertEquals(32, restored.bands)
        assertEquals(.2f, restored.release, 0f)
        assertNull(restored.colorStyle)
    }

    @Test fun levelAndWaveOnlyPathsKeepRmsAndSkipUnusedSpectralWork() {
        val analyzer = SignalAnalysis()
        val input = AudioFrame(FloatArray(FRAME_SIZE) { .25f }, 48000)
        val level = analyzer.apply(input, bands = 0, wavePoints = 0)
        assertEquals(.25f, level.rms, 0f)
        assertTrue(level.spectrum.isEmpty())
        assertTrue(level.wave.isEmpty())
        val wave = analyzer.apply(input, bands = 0, wavePoints = 96)
        assertEquals(level.rms, wave.rms, 0f)
        assertEquals(96, wave.wave.size)
        assertTrue(wave.wave.all { it == .25f })
        assertTrue(wave.spectrum.isEmpty())
        assertEquals(32, analyzer.apply(input, bands = 32, wavePoints = 0).spectrum.size)
    }

    @Test fun capturePreservesBufferPositionAndDropsClosedSubscriptions() {
        val capture = PcmCapture()
        val buffer = ByteBuffer.allocate(FRAME_SIZE * 4).order(ByteOrder.nativeOrder()).apply {
            repeat(FRAME_SIZE) { putShort(8192); putShort(16384) }
            flip()
        }
        capture.accept(buffer, 2, 48000, 0)
        assertFalse(capture.isActive)

        val subscription = capture.open()
        capture.accept(buffer, 2, 48000, 1)
        val frame = subscription.frames.tryReceive().getOrThrow()
        assertEquals(0, buffer.position())
        assertEquals(.375f, frame.samples.first(), 0f)
        assertEquals(.375f, frame.samples.last(), 0f)
        capture.accept(buffer, 2, 48000, 2)
        assertTrue(subscription.frames.tryReceive().isFailure)
        capture.close(subscription)
        capture.accept(buffer, 2, 48000, 100000000)
        assertFalse(capture.isActive)
        assertTrue(subscription.frames.tryReceive().isClosed)
    }

    @Test fun captureHonorsEachFrameCapWithoutLeakingAnOldSubscription() {
        val capture = PcmCapture()
        val samples = ByteBuffer.allocate(FRAME_SIZE * 2)
        for (rate in VisualizerFrameRate.entries) {
            val old = capture.open()
            val current = capture.open(rate)
            capture.close(old)
            assertTrue(capture.isActive)

            val interval = (1_000_000_000L + rate.fps - 1) / rate.fps
            capture.accept(samples, 1, 48000, 0)
            assertTrue(current.frames.tryReceive().isSuccess)
            capture.accept(samples, 1, 48000, interval - 1)
            assertTrue(current.frames.tryReceive().isFailure)
            capture.accept(samples, 1, 48000, interval)
            assertTrue(current.frames.tryReceive().isSuccess)
            capture.close(current)
            assertFalse(capture.isActive)
        }
    }

}
