package com.vessam.music.visualizer

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

internal data class VisualSignal(val wave: FloatArray, val spectrum: FloatArray, val rms: Float)
internal const val SPECTRUM_BANDS = 24

internal class SignalAnalysis {
    private val real = DoubleArray(FRAME_SIZE)
    private val imaginary = DoubleArray(FRAME_SIZE)
    private val envelope = DoubleArray(FRAME_SIZE) { .5 * (1 - cos(2 * PI * it / (FRAME_SIZE - 1))) }

    fun apply(frame: AudioFrame): VisualSignal {
        val input = frame.samples
        var energy = 0.0
        var reversed = 0
        for (index in input.indices) {
            val value = input[index].toDouble()
            energy += value * value
            real[reversed] = value * envelope[index]
            imaginary[reversed] = 0.0
            var bit = FRAME_SIZE shr 1
            while (bit != 0 && reversed and bit != 0) {
                reversed = reversed xor bit
                bit = bit shr 1
            }
            reversed = reversed xor bit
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

        val maxHz = minOf(16000.0, frame.sampleRate / 2.0)
        val minHz = minOf(45.0, maxHz / 2)
        val spectrum = FloatArray(SPECTRUM_BANDS) { band ->
            val start = ceil(FRAME_SIZE * minHz * (maxHz / minHz).pow(band.toDouble() / SPECTRUM_BANDS) / frame.sampleRate)
                .toInt().coerceIn(1, FRAME_SIZE / 2 - 1)
            val end = ceil(FRAME_SIZE * minHz * (maxHz / minHz).pow((band + 1.0) / SPECTRUM_BANDS) / frame.sampleRate)
                .toInt().coerceIn(start + 1, FRAME_SIZE / 2)
            var peak = 0.0
            for (bin in start until end) peak = maxOf(peak, real[bin] * real[bin] + imaginary[bin] * imaginary[bin])
            (sqrt(peak) * 4 / FRAME_SIZE).toFloat().coerceIn(0f, 1f)
        }
        val wave = FloatArray(256) { input[it * FRAME_SIZE / 256] }
        return VisualSignal(wave, spectrum, sqrt(energy / FRAME_SIZE).toFloat())
    }
}
