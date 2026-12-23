/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.rukamori.archivetune.playback.karaoke

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import tf.monochrome.android.audio.stretch.PitchEngine
import tf.monochrome.android.audio.stretch.PitchQuality
import tf.monochrome.android.audio.stretch.StretchAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque
import kotlin.math.abs

/**
 * Removes the voice in front of the real sink.
 *
 * It sits here and not in the audio processor chain because the network needs to hear the song about
 * ten seconds before the listener does: the sink takes decoded audio ahead of time, keeps it in
 * [Stretch]es, and hands it on at the speed the output asks for. Positions stay exact, since the inner
 * sink only ever sees audio with its own timestamps.
 *
 * With karaoke off (or for a podcast, where the voice is the content) every call goes straight through, untouched.
 */
class KaraokeAudioSink(
    private val inner: AudioSink,
    private val isLive: () -> Boolean,
    private val isSpeech: () -> Boolean,
) : ForwardingAudioSink(inner) {
    private class Configuration(
        val format: Format,
        val bufferSize: Int,
        val outputChannels: IntArray?,
    )

    /** Audio of one song in one format, waiting to be heard. */
    private class Stretch(
        val session: KaraokeSession,
        val startUs: Long,
        val channels: Int,
        val pcmKind: Int,
        val configuration: Configuration?,
        val discontinuity: Boolean,
        val afterFlush: Boolean,
    ) {
        var opened = false
        var ended = false
        var framesIn = 0L
        var framesOut = 0L
        val createdMs = SystemClock.elapsedRealtime()
    }

    private val stretches = ArrayDeque<Stretch>()
    private var format: Format? = null
    private var pendingConfiguration: Configuration? = null
    private var pendingDiscontinuity = false
    private var freshAfterFlush = true

    /** Input the inner sink has only taken part of; it must be offered again before anything else. */
    private var directBuffer: ByteBuffer? = null

    private var failure: Exception? = null

    private val stereo = floatBuffer()
    private val encoded = ByteBuffer.allocateDirect(BLOCK_FRAMES * 2 * 4).order(ByteOrder.LITTLE_ENDIAN)

    /** Output not yet fully taken by the inner sink. */
    private var outgoing: ByteBuffer? = null
    private var outgoingUs = 0L

    private var transposer: StretchAudioProcessor? = null
    private var transposerRate = 0

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        format = inputFormat
        if (stretches.isEmpty()) {
            pendingConfiguration = null
            inner.configure(inputFormat, specifiedBufferSize, outputChannels)
        } else {
            endLastStretch()
            pendingConfiguration = Configuration(inputFormat, specifiedBufferSize, outputChannels)
        }
    }

    override fun handleDiscontinuity() {
        if (stretches.isEmpty()) {
            inner.handleDiscontinuity()
        } else {
            endLastStretch()
            pendingDiscontinuity = true
        }
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        throwFailure()
        if (directBuffer != null) return direct(buffer, presentationTimeUs, encodedAccessUnitCount)
        pump()
        throwFailure()

        if (!shouldProcess()) {
            // Switched off: what was taken ahead plays first, and is not topped up.
            if (stretches.isNotEmpty()) {
                endLastStretch()
                pump()
                throwFailure()
                if (stretches.isNotEmpty()) return false
            }
            return direct(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        if (!buffer.hasRemaining()) return true

        val stretch = stretchFor(presentationTimeUs)
        if (stretch == null) {
            // No memory for the engine: play the song as it is rather than not at all.
            return if (stretches.isEmpty()) direct(buffer, presentationTimeUs, encodedAccessUnitCount) else false
        }
        if (bufferedSeconds() >= lookaheadSeconds()) return false

        val frameBytes = stretch.channels * bytesPerSample(stretch.pcmKind)
        val frames = buffer.remaining() / frameBytes
        val taken =
            if (buffer.isDirect) {
                KaraokeNative.nativeWrite(
                    stretch.session.handle,
                    buffer,
                    buffer.position(),
                    frames,
                    stretch.channels,
                    stretch.pcmKind,
                )
            } else {
                val copy = ByteBuffer.allocateDirect(buffer.remaining()).put(buffer.duplicate())
                KaraokeNative.nativeWrite(stretch.session.handle, copy, 0, frames, stretch.channels, stretch.pcmKind)
            }
        if (!taken) return false
        stretch.framesIn += frames
        buffer.position(buffer.limit())
        KaraokeBrain.wake()
        pump()
        return true
    }

    override fun playToEndOfStream() {
        throwFailure()
        endLastStretch()
        pump()
        throwFailure()
        if (stretches.isEmpty()) inner.playToEndOfStream()
    }

    override fun isEnded(): Boolean = stretches.isEmpty() && inner.isEnded()

    override fun hasPendingData(): Boolean = outgoing != null || headAvailable() > 0 || inner.hasPendingData()

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        // Called on every pass of the player, even when the decoder has nothing new to give: the audio
        // taken ahead must keep flowing then (next song still loading, slow network).
        pump()
        return inner.getCurrentPositionUs(sourceEnded && stretches.isEmpty())
    }

    override fun flush() {
        dropStretches()
        inner.flush()
        applyPendingConfiguration()
        freshAfterFlush = true
    }

    override fun reset() {
        dropStretches()
        pendingConfiguration = null
        transposer?.reset()
        transposer = null
        inner.reset()
        freshAfterFlush = true
    }

    override fun release() {
        dropStretches()
        inner.release()
    }

    private fun shouldProcess(): Boolean =
        KaraokeMode.enabled && KaraokeNative.available && !isSpeech() && pcmKind(format) != null

    private fun direct(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (directBuffer == null) {
            applyPendingConfiguration()
            applyPendingDiscontinuity()
        }
        KaraokeMode.publish(KaraokeEngineState.OFF)
        val done = inner.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        directBuffer = if (done) null else buffer
        if (done) freshAfterFlush = false
        return done
    }

    private fun stretchFor(presentationTimeUs: Long): Stretch? {
        val last = stretches.peekLast()
        if (last != null && !last.ended) {
            val expectedUs = last.startUs + last.framesIn * C.MICROS_PER_SECOND / last.session.sampleRate
            if (abs(expectedUs - presentationTimeUs) <= MAX_DRIFT_US) return last
            endLastStretch()
        }
        if (stretches.size >= MAX_STRETCHES) return null
        val format = checkNotNull(format)
        val handle = KaraokeNative.nativeCreate(format.sampleRate, lookaheadSeconds() + STORE_MARGIN_SECONDS)
        if (handle == 0L) return null
        val session = KaraokeSession(handle, format.sampleRate)
        val stretch =
            Stretch(
                session = session,
                startUs = presentationTimeUs,
                channels = format.channelCount,
                pcmKind = checkNotNull(pcmKind(format)),
                configuration = pendingConfiguration,
                discontinuity = pendingDiscontinuity,
                afterFlush = freshAfterFlush,
            )
        pendingConfiguration = null
        pendingDiscontinuity = false
        freshAfterFlush = false
        stretches.addLast(stretch)
        if (!isLive()) KaraokeBrain.open(session)
        return stretch
    }

    private fun endLastStretch() {
        val last = stretches.peekLast() ?: return
        if (last.ended) return
        last.ended = true
        KaraokeNative.nativeEnd(last.session.handle)
        KaraokeBrain.wake()
    }

    private fun bufferedSeconds(): Double =
        stretches.sumOf { (it.framesIn - it.framesOut).toDouble() / it.session.sampleRate }

    /**
     * A job of the small network hears 10.5 s of audio, and may take up to 7 s on a weak TV before it
     * is judged too slow: with less than this ahead, such a TV never gets its next answer in time.
     * A live stream has nothing ahead to listen to, so it only gets the filter.
     */
    private fun lookaheadSeconds(): Double = if (isLive()) 0.3 else KaraokeBrain.LOOKAHEAD_SECONDS

    private fun headAvailable(): Int =
        stretches.peekFirst()?.let { KaraokeNative.nativeAvailable(it.session.handle) } ?: 0

    /** Moves processed audio to the inner sink until it is full or nothing is ready. */
    private fun pump() {
        if (failure != null) return
        try {
            while (true) {
                val waiting = outgoing
                if (waiting != null) {
                    if (!inner.handleBuffer(waiting, outgoingUs, 1)) return
                    outgoing = null
                }
                val head = stretches.peekFirst() ?: return
                if (head.ended && head.framesOut >= head.framesIn) {
                    stretches.removeFirst()
                    closeSession(head)
                    continue
                }
                if (KaraokeNative.nativeAvailable(head.session.handle) <= 0) return
                if (shouldHold(head)) return
                if (!head.opened) {
                    head.opened = true
                    head.configuration?.let { inner.configure(it.format, it.bufferSize, it.outputChannels) }
                    if (head.discontinuity) inner.handleDiscontinuity()
                }
                render(head)
            }
        } catch (e: AudioSink.ConfigurationException) {
            failure = e
        } catch (e: AudioSink.InitializationException) {
            failure = e
        } catch (e: AudioSink.WriteException) {
            failure = e
        }
    }

    /**
     * Right after a seek or at the start of playback, the first answer of the network is a fraction of
     * a second away: waiting for it avoids a burst of voice.
     */
    private fun shouldHold(head: Stretch): Boolean {
        if (head.framesOut > 0 || !head.afterFlush || !KaraokeMode.enabled || isLive()) return false
        if (SystemClock.elapsedRealtime() - head.createdMs > MAX_HOLD_MS || !KaraokeBrain.canAnswer()) return false
        return KaraokeNative.nativeCoveredUntil(head.session.handle, 0.0) <= 0.0
    }

    private fun render(head: Stretch) {
        val session = head.session
        val on = KaraokeMode.enabled
        KaraokeNative.nativeSetVocalLevel(session.handle, if (on) KaraokeMode.vocalLevel else 1f)
        val frames = KaraokeNative.nativeRead(session.handle, stereo, BLOCK_FRAMES)
        if (frames <= 0) return
        val seconds = head.framesOut.toDouble() / session.sampleRate
        publishState(session, seconds, on)

        val pitched = transpose(frames, session.sampleRate, if (on) KaraokeMode.semitones.value else 0)
        encoded.clear()
        KaraokeNative.nativeEncode(pitched, encoded, frames, head.channels, head.pcmKind)
        encoded.limit(frames * head.channels * bytesPerSample(head.pcmKind))
        outgoing = encoded
        outgoingUs = head.startUs + head.framesOut * C.MICROS_PER_SECOND / session.sampleRate
        head.framesOut += frames
        session.playhead = head.framesOut.toDouble() / session.sampleRate
    }

    private fun publishState(
        session: KaraokeSession,
        seconds: Double,
        on: Boolean,
    ) {
        KaraokeMode.publish(
            when {
                !on -> KaraokeEngineState.OFF
                KaraokeNative.nativeCoveredUntil(session.handle, seconds) <= seconds -> KaraokeEngineState.FILTER
                KaraokeModels.wanted(KaraokeMode.quality).first() == KaraokeModel.HIGH &&
                    KaraokeModels.isReady(KaraokeModel.HIGH) -> KaraokeEngineState.HIGH
                else -> KaraokeEngineState.FAST
            },
        )
    }

    /** Key change on [stereo]. Returns the buffer that holds the result. */
    private fun transpose(
        frames: Int,
        sampleRate: Int,
        semitones: Int,
    ): ByteBuffer {
        if (semitones == 0 && transposer == null) return stereo
        val processor =
            transposer?.takeIf { transposerRate == sampleRate } ?: StretchAudioProcessor().also {
                transposer?.reset()
                it.setEngine(PitchEngine.VOCODER, PitchQuality.FAST)
                it.configure(AudioProcessor.AudioFormat(sampleRate, 2, C.ENCODING_PCM_FLOAT))
                it.flush()
                transposer = it
                transposerRate = sampleRate
            }
        processor.setSemitones(semitones.toFloat())
        stereo.position(0)
        stereo.limit(frames * 2 * 4)
        processor.queueInput(stereo)
        stereo.clear()
        val output = processor.getOutput()
        return if (output.remaining() == frames * 2 * 4 && output.isDirect) output else stereo
    }

    private fun applyPendingConfiguration() {
        val configuration = pendingConfiguration ?: return
        pendingConfiguration = null
        inner.configure(configuration.format, configuration.bufferSize, configuration.outputChannels)
    }

    private fun applyPendingDiscontinuity() {
        if (!pendingDiscontinuity) return
        pendingDiscontinuity = false
        inner.handleDiscontinuity()
    }

    private fun dropStretches() {
        // A configuration that never reached the inner sink still describes the audio that follows.
        if (pendingConfiguration == null) {
            stretches.lastOrNull { !it.opened && it.configuration != null }?.let { pendingConfiguration = it.configuration }
        }
        stretches.forEach(::closeSession)
        stretches.clear()
        outgoing = null
        directBuffer = null
        pendingDiscontinuity = false
        failure = null
        transposer?.flush()
    }

    private fun closeSession(stretch: Stretch) {
        KaraokeBrain.close(stretch.session)
    }

    private fun throwFailure() {
        val error = failure ?: return
        failure = null
        if (error is AudioSink.ConfigurationException) {
            throw AudioSink.WriteException(-1, error.format, true).apply { initCause(error) }
        }
        throw error
    }

    private fun pcmKind(format: Format?): Int? {
        if (format == null || format.sampleMimeType != MimeTypes.AUDIO_RAW) return null
        if (format.channelCount !in 1..2 || format.sampleRate < 8_000) return null
        return when (format.pcmEncoding) {
            C.ENCODING_PCM_16BIT -> KaraokeNative.PCM_16
            C.ENCODING_PCM_24BIT -> KaraokeNative.PCM_24
            C.ENCODING_PCM_32BIT -> KaraokeNative.PCM_32
            C.ENCODING_PCM_FLOAT -> KaraokeNative.PCM_FLOAT
            else -> null
        }
    }

    private fun bytesPerSample(kind: Int): Int =
        when (kind) {
            KaraokeNative.PCM_16 -> 2
            KaraokeNative.PCM_24 -> 3
            else -> 4
        }

    private fun floatBuffer(): ByteBuffer = ByteBuffer.allocateDirect(BLOCK_FRAMES * 2 * 4).order(ByteOrder.nativeOrder())

    private companion object {
        const val BLOCK_FRAMES = 2_048
        const val MAX_STRETCHES = 3
        const val STORE_MARGIN_SECONDS = 12.0
        const val MAX_DRIFT_US = 100_000L
        const val MAX_HOLD_MS = 700L
    }
}
