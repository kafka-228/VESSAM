package com.vessam.music.visualizer

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private val NO_SAMPLES = FloatArray(0)

internal data class VisualSignal(val wave: FloatArray, val spectrum: FloatArray, val rms: Float, val level: Float = rms)

internal class SignalAnalysis {
    private val real = DoubleArray(FRAME_SIZE)
    private val imaginary = DoubleArray(FRAME_SIZE)
    private val window = DoubleArray(FRAME_SIZE) { .5 * (1 - cos(2 * PI * it / (FRAME_SIZE - 1))) }
    private val coherentGain = window.sum()
    private val bins = FloatArray(FRAME_SIZE / 2 + 1)
    private var frameRate = 0
    private var edges = DoubleArray(0)

    private val bitOrder by lazy { IntArray(FRAME_SIZE) { Integer.reverse(it) ushr (32 - Integer.numberOfTrailingZeros(FRAME_SIZE)) } }

    fun apply(frame: AudioFrame, bands: Int = 32, wavePoints: Int = 256): VisualSignal {
        val input = frame.samples
        var energy = 0.0
        var sum = 0.0
        for (sample in input) {
            val value = sample.toDouble()
            energy += value * value
            sum += value
        }
        val spectrum = if (bands == 0) NO_SAMPLES else spectrum(frame, bands, sum / input.size)
        val wave = if (wavePoints == 0) NO_SAMPLES else FloatArray(wavePoints) { input[it * input.size / wavePoints] }
        return VisualSignal(wave, spectrum, sqrt(energy / input.size).toFloat())
    }

    private fun spectrum(frame: AudioFrame, bands: Int, mean: Double): FloatArray {
        val order = bitOrder
        for (index in frame.samples.indices) {
            val reversed = order[index]
            real[reversed] = (frame.samples[index] - mean) * window[index]
            imaginary[reversed] = 0.0
        }

        var width = 2
        while (width <= FRAME_SIZE) {
            val half = width / 2
            val angle = -2 * PI / width
            val stepReal = cos(angle)
            val stepImaginary = sin(angle)
            for (start in 0 until FRAME_SIZE step width) {
                var phaseReal = 1.0
                var phaseImaginary = 0.0
                for (offset in 0 until half) {
                    val left = start + offset
                    val right = left + half
                    val otherReal = real[right] * phaseReal - imaginary[right] * phaseImaginary
                    val otherImaginary = real[right] * phaseImaginary + imaginary[right] * phaseReal
                    real[right] = real[left] - otherReal
                    imaginary[right] = imaginary[left] - otherImaginary
                    real[left] += otherReal
                    imaginary[left] += otherImaginary
                    val nextReal = phaseReal * stepReal - phaseImaginary * stepImaginary
                    phaseImaginary = phaseReal * stepImaginary + phaseImaginary * stepReal
                    phaseReal = nextReal
                }
            }
            width *= 2
        }

        if (frame.sampleRate != frameRate || edges.size != bands + 1) {
            frameRate = frame.sampleRate
            edges = logarithmicBandEdges(frameRate, bands)
        }
        // Positive frequencies have a matching negative bin, except at DC and Nyquist.
        for (bin in 1..bins.lastIndex) {
            val scale = if (bin == bins.lastIndex) 1.0 else 2.0
            bins[bin] = (scale * sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin]) / coherentGain).toFloat()
        }
        return FloatArray(bands) { band ->
            val start = edges[band]
            val end = edges[band + 1]
            var peak = maxOf(magnitudeAt(start), magnitudeAt(end))
            for (bin in ceil(start).toInt()..floor(end).toInt()) peak = maxOf(peak, bins[bin])
            peak.coerceIn(0f, 1f)
        }
    }

    private fun magnitudeAt(bin: Double): Float {
        val lower = bin.toInt()
        val fraction = (bin - lower).toFloat()
        return bins[lower] + (bins[minOf(lower + 1, bins.lastIndex)] - bins[lower]) * fraction
    }
}

/** Fractional FFT bins preserve a logarithmic contour even where bars outnumber resolved frequencies. */
internal fun logarithmicBandEdges(sampleRate: Int, bands: Int): DoubleArray {
    val maxHz = minOf(16000.0, sampleRate / 2.0)
    val minHz = minOf(45.0, maxHz / 2.0)
    return DoubleArray(bands + 1) { index ->
        val hz = minHz * (maxHz / minHz).pow(index.toDouble() / bands)
        (hz * FRAME_SIZE / sampleRate).coerceIn(0.0, FRAME_SIZE / 2.0)
    }
}

internal class VisualizerEnvelope {
    private var previous = FloatArray(0)
    private var level = 0f

    fun apply(signal: VisualSignal, settings: VisualizerSettings, seconds: Float): VisualSignal {
        val spectrum = signal.spectrum
        if (previous.size != spectrum.size) previous = FloatArray(spectrum.size)
        val attack = weight(seconds, settings.attack)
        val release = weight(seconds, settings.release)
        for (index in spectrum.indices) {
            val adjacent = (spectrum[maxOf(index - 1, 0)] + spectrum[minOf(index + 1, spectrum.lastIndex)]) * .5f
            val target = spectrum[index] + (adjacent - spectrum[index]) * (settings.smoothing * .55f)
            previous[index] = follow(previous[index], target, attack, release)
        }
        level = follow(level, signal.rms, attack, release)
        return signal.copy(spectrum = if (previous.isEmpty()) NO_SAMPLES else previous.copyOf(), level = level)
    }

    private fun weight(seconds: Float, time: Float) = 1f - exp(-seconds.coerceIn(0f, .20f) / time)

    private fun follow(previous: Float, target: Float, attack: Float, release: Float): Float =
        previous + (target - previous) * if (target > previous) attack else release
}
