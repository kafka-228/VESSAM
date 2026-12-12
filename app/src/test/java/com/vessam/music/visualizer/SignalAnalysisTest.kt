package com.vessam.music.visualizer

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
}
