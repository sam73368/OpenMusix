@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.rukamori.archivetune.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import moe.rukamori.archivetune.playback.dsp.BitPerfectRuntime
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * Karaoke mode: lowers what both channels share (usually the lead vocal) while keeping the sides and
 * the bass. Process-wide so every player instance (including the crossfade one) follows the same switch.
 */
object KaraokeMode {
    @Volatile
    var enabled: Boolean = false
}

/** Every written frame comes out exactly once, in order, after a short delay. Buffers are direct stereo floats. */
internal interface VocalFilter {
    fun setAmount(amount: Float)

    fun write(
        samples: ByteBuffer,
        frames: Int,
    )

    /** After this the last frames come out without waiting for more input. */
    fun end()

    fun available(): Int

    fun read(
        samples: ByteBuffer,
        maxFrames: Int,
    ): Int

    fun release()
}

/** native/vocal/vocal_filter.h through app/src/main/cpp/jni/vocal_filter_jni.cpp. */
private object VocalFilterNative {
    val available = runCatching { System.loadLibrary("openmusix_vocal") }.isSuccess

    external fun create(sampleRate: Int): Long

    external fun destroy(handle: Long)

    external fun setAmount(
        handle: Long,
        amount: Float,
    )

    external fun write(
        handle: Long,
        samples: ByteBuffer,
        frames: Int,
    )

    external fun end(handle: Long)

    external fun available(handle: Long): Int

    external fun read(
        handle: Long,
        samples: ByteBuffer,
        maxFrames: Int,
    ): Int
}

private class NativeVocalFilter(
    private var handle: Long,
) : VocalFilter {
    override fun setAmount(amount: Float) = VocalFilterNative.setAmount(handle, amount)

    override fun write(
        samples: ByteBuffer,
        frames: Int,
    ) = VocalFilterNative.write(handle, samples, frames)

    override fun end() = VocalFilterNative.end(handle)

    override fun available(): Int = VocalFilterNative.available(handle)

    override fun read(
        samples: ByteBuffer,
        maxFrames: Int,
    ): Int = VocalFilterNative.read(handle, samples, maxFrames)

    override fun release() {
        if (handle != 0L) VocalFilterNative.destroy(handle)
        handle = 0L
    }
}

private fun createNativeFilter(sampleRate: Int): VocalFilter? =
    if (VocalFilterNative.available) VocalFilterNative.create(sampleRate).takeIf { it != 0L }?.let(::NativeVocalFilter) else null

/**
 * Applies [KaraokeMode]. The filter holds back a few hundredths of a second of audio but never adds or
 * drops a frame, so the playback position stays exact when the switch moves in the middle of a song.
 */
internal class VocalReductionProcessor(
    private val createFilter: (Int) -> VocalFilter? = ::createNativeFilter,
    private val bypassed: () -> Boolean = { BitPerfectRuntime.chainBypassActive },
) : BaseAudioProcessor() {
    private var filter: VocalFilter? = null

    /** The filter could not start for this format: the song plays untouched. */
    private var unavailable = false
    private var fadeOutFramesLeft = 0
    private var samples: ByteBuffer = EMPTY_SAMPLES

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (bypassed()) {
            AudioProcessor.AudioFormat.NOT_SET
        } else if ((inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.channelCount == 2 && inputAudioFormat.sampleRate > 0
        ) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val current = filter ?: startFilter()
        if (current == null) {
            replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
            return
        }
        val frames = inputBuffer.remaining() / inputAudioFormat.bytesPerFrame
        write(current, inputBuffer, frames)
        if (KaraokeMode.enabled) {
            if (fadeOutFramesLeft > 0) current.setAmount(1f)
            fadeOutFramesLeft = 0
        } else if (fadeOutFramesLeft == 0) {
            current.setAmount(0f)
            fadeOutFramesLeft = inputAudioFormat.sampleRate * FADE_OUT_MS / 1000
        } else {
            fadeOutFramesLeft -= frames
            if (fadeOutFramesLeft <= 0) {
                // The voice is back at full level: give back what is held and step aside.
                current.end()
                emit(current)
                releaseFilter()
                return
            }
        }
        emit(current)
    }

    // The tail waits until the previous output was read, because both share one buffer.
    override fun getOutput(): ByteBuffer {
        val current = filter
        if (current != null && super.isEnded()) {
            current.end()
            emit(current)
            releaseFilter()
        }
        return super.getOutput()
    }

    override fun isEnded(): Boolean = super.isEnded() && filter == null

    override fun onFlush() {
        releaseFilter()
        unavailable = false
    }

    override fun onReset() {
        releaseFilter()
        unavailable = false
        samples = EMPTY_SAMPLES
    }

    private fun startFilter(): VocalFilter? {
        if (!KaraokeMode.enabled || unavailable) return null
        val created = createFilter(inputAudioFormat.sampleRate)
        unavailable = created == null
        created?.setAmount(1f)
        filter = created
        return created
    }

    private fun releaseFilter() {
        filter?.release()
        filter = null
        fadeOutFramesLeft = 0
    }

    private fun write(
        target: VocalFilter,
        input: ByteBuffer,
        frames: Int,
    ) {
        val floats = floatsFor(frames)
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            floats.put(input.asFloatBuffer().apply { limit(frames * 2) })
        } else {
            val shorts = input.asShortBuffer()
            repeat(frames * 2) { floats.put(shorts.get() / PCM16_SCALE) }
        }
        input.position(input.limit())
        target.write(samples, frames)
    }

    private fun emit(source: VocalFilter) {
        val ready = source.available()
        if (ready <= 0) return
        val floats = floatsFor(ready)
        val frames = source.read(samples, ready)
        floats.limit(frames * 2)
        val output = replaceOutputBuffer(frames * inputAudioFormat.bytesPerFrame)
        if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            repeat(frames * 2) { output.putFloat(floats.get()) }
        } else {
            repeat(frames * 2) {
                output.putShort(Math.round(floats.get() * PCM16_SCALE).coerceIn(-32768, 32767).toShort())
            }
        }
        output.flip()
    }

    /** Makes room for [frames] in [samples] and returns a view of it. */
    private fun floatsFor(frames: Int): FloatBuffer {
        val bytes = frames * 2 * Float.SIZE_BYTES
        if (samples.capacity() < bytes) samples = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        return samples.asFloatBuffer()
    }

    private companion object {
        const val PCM16_SCALE = 32768f

        /** Longer than the delay and the fade of the filter together. */
        const val FADE_OUT_MS = 250
        val EMPTY_SAMPLES: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    }
}
