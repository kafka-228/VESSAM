package com.vessam.music.visualizer

import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

internal const val FRAME_SIZE = 1024

internal data class AudioFrame(val samples: FloatArray, val sampleRate: Int)

internal class PcmCapture {
    private val active = AtomicReference<Subscription?>()

    fun open(rate: VisualizerFrameRate = VisualizerFrameRate.FPS_30): Subscription = Subscription(rate.periodNanos).also { subscription ->
        active.getAndSet(subscription)?.close()
    }

    fun close(subscription: Subscription) {
        active.compareAndSet(subscription, null)
        subscription.close()
    }

    val isActive: Boolean get() = active.get() != null

    /** Called on Media3's audio thread. Inactive capture leaves the PCM buffer alone. */
    fun accept(buffer: ByteBuffer, channels: Int, sampleRate: Int, now: Long = System.nanoTime()) {
        val subscription = active.get() ?: return
        subscription.accept(buffer, channels, sampleRate, now)
    }

    fun reset() { active.get()?.reset() }

    internal class Subscription(private val framePeriod: Long) {
        private val mailbox = Channel<AudioFrame>(Channel.CONFLATED)
        val frames: ReceiveChannel<AudioFrame> = mailbox
        private val samples = FloatArray(FRAME_SIZE)
        private var size = 0
        private var nextFrame = Long.MIN_VALUE
        private var rate = 0

        fun accept(buffer: ByteBuffer, channels: Int, sampleRate: Int, now: Long) {
            if (channels <= 0 || sampleRate <= 0 || now < nextFrame) return
            if (rate != sampleRate) {
                size = 0
                rate = sampleRate
            }
            val stride = channels * Short.SIZE_BYTES
            var position = buffer.position()
            while (size < FRAME_SIZE && position <= buffer.limit() - stride) {
                var sample = 0
                for (channel in 0 until channels) sample += buffer.getShort(position + channel * Short.SIZE_BYTES)
                samples[size++] = sample / (channels * 32768f)
                position += stride
            }
            if (size == FRAME_SIZE) {
                mailbox.trySend(AudioFrame(samples.copyOf(), sampleRate))
                nextFrame = now + framePeriod
                size = 0
            }
        }

        fun reset() {
            size = 0
            nextFrame = Long.MIN_VALUE
            mailbox.tryReceive()
        }

        fun close() { mailbox.cancel() }
    }
}

internal val playbackCapture = PcmCapture()
