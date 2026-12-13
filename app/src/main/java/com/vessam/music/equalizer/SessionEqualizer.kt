package com.vessam.music.equalizer

import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.vessam.music.visualizer.PcmCapture
import java.nio.ByteBuffer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

sealed interface EqualizerState {
    data object Waiting : EqualizerState
    data object Unavailable : EqualizerState
    data class Ready(val frequencies: List<Int>, val range: IntRange, val active: Boolean) : EqualizerState
}

internal object EqualizerStatus {
    private val status = MutableStateFlow<EqualizerState>(EqualizerState.Waiting)
    val state = status.asStateFlow()
    fun update(value: EqualizerState) { status.value = value }
}

@OptIn(UnstableApi::class)
internal class PcmHeadroom(
    private val capture: PcmCapture? = null,
    private val sharedGain: (() -> Float)? = null
) : BaseAudioProcessor() {
    @Volatile var gain = 1f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        // Media3 can pass its shared empty buffer while draining the processing pipeline.
        if (!inputBuffer.hasRemaining()) return
        capture?.let { tap ->
            if (tap.isActive) tap.accept(inputBuffer, inputAudioFormat.channelCount, inputAudioFormat.sampleRate)
        }
        val scale = sharedGain?.invoke() ?: gain
        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (scale == 1f) output.put(inputBuffer)
        else while (inputBuffer.remaining() >= 2) {
            output.putShort((inputBuffer.getShort() * scale).roundToInt().toShort())
        }
        output.flip()
    }

    override fun onFlush() { capture?.reset() }
}

/** Owned by the playback service and called on its player thread. */
internal class SessionEqualizer(
    private val headroom: PcmHeadroom,
    private val onState: (EqualizerState) -> Unit = EqualizerStatus::update
) {
    private var effect: Equalizer? = null
    private var bands: List<Int> = emptyList()
    private var range: IntRange = 0..0
    private var settings = EqualizerSettings()

    fun attach(sessionId: Int) {
        close()
        if (sessionId <= 0) return
        try {
            val current = Equalizer(0, sessionId)
            effect = current
            bands = List(current.numberOfBands.toInt()) { current.getCenterFreq(it.toShort()) / 1000 }
            val limits = current.bandLevelRange
            range = limits[0].toInt()..limits[1].toInt()
            check(bands.isNotEmpty() && bands.all { it > 0 } && range.first < range.last)
            current.setControlStatusListener { source, hasControl ->
                if (source === effect) {
                    if (hasControl) update(settings)
                    else {
                        headroom.gain = 1f
                        onState(EqualizerState.Unavailable)
                    }
                }
            }
            update(settings)
        } catch (error: RuntimeException) {
            unavailable(error)
        }
    }

    fun update(value: EqualizerSettings) {
        settings = value
        val current = effect ?: return
        try {
            if (!current.hasControl()) {
                onState(EqualizerState.Unavailable)
                return
            }
            if (value.enabled) {
                val levels = bandLevels(value.curve, bands, range)
                val target = preampGain(levels)
                headroom.gain = minOf(headroom.gain, target)
                levels.forEachIndexed { index, gain -> current.setBandLevel(index.toShort(), gain.toShort()) }
                if (!current.enabled) check(current.setEnabled(true) == AudioEffect.SUCCESS)
                headroom.gain = target
            } else {
                if (current.enabled) check(current.setEnabled(false) == AudioEffect.SUCCESS)
                headroom.gain = 1f
            }
            onState(EqualizerState.Ready(bands, range, current.enabled))
        } catch (error: RuntimeException) {
            unavailable(error)
        }
    }

    private fun unavailable(error: RuntimeException) {
        Log.w("VessamEqualizer", "Effect unavailable for this audio session", error)
        close()
        onState(EqualizerState.Unavailable)
    }

    fun close() {
        val previous = effect
        effect = null
        previous?.release()
        headroom.gain = 1f
        onState(EqualizerState.Waiting)
    }
}
