package com.vessam.music.equalizer

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

@OptIn(UnstableApi::class)
class EqualizerTest {
    @Test fun availableBandsInterpolateOnALogScaleAndClampDeviceLimits() {
        assertEquals(listOf(0, 0, 600, 800, 800),
            bandLevels(mapOf(100 to 0, 400 to 1200), listOf(50, 100, 200, 400, 800), -800..800))
        assertEquals(listOf(0, 0), bandLevels(FactoryPreset.FLAT.curve, listOf(60, 12000), -1500..1500))
    }

    @Test fun drainingDoesNotCopyTheSharedEmptyBufferOntoItself() {
        val processor = PcmHeadroom()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.queueInput(AudioProcessor.EMPTY_BUFFER)
        assertFalse(processor.output.hasRemaining())
    }

    @Test fun headroomAccountsForOverlappingBoostsAndAttenuatesPcmBeforeTheEffect() {
        val scale = preampGain(listOf(600, -400, 300))
        assertEquals(.3162f, scale, .0001f)
        assertEquals(1f, preampGain(listOf(-400, 0)), 0f)
        val processor = PcmHeadroom()
        processor.configure(AudioFormat(48000, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        processor.gain = scale
        val input = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        input.putShort(32767).putShort(-32768).flip()
        processor.queueInput(input)
        val out = processor.output
        assertEquals(10362.0, out.short.toDouble(), 1.0)
        assertEquals(-10362.0, out.short.toDouble(), 1.0)
        assertFalse(out.hasRemaining())
    }
}
