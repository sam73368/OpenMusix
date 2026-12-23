@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.rukamori.archivetune.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VocalReductionProcessorTest {
    /** Holds back [DELAY] frames and leaves the sound alone, like the real one at amount 0. */
    private class DelayFilter : VocalFilter {
        private val held = ArrayDeque<Float>()
        private var ended = false
        var released = false

        override fun setAmount(amount: Float) = Unit

        override fun write(
            samples: ByteBuffer,
            frames: Int,
        ) {
            val floats = samples.asFloatBuffer()
            repeat(frames * 2) { held.addLast(floats.get()) }
        }

        override fun end() {
            ended = true
        }

        override fun available(): Int = (held.size / 2 - if (ended) 0 else DELAY).coerceAtLeast(0)

        override fun read(
            samples: ByteBuffer,
            maxFrames: Int,
        ): Int {
            val frames = minOf(maxFrames, available())
            val floats = samples.asFloatBuffer()
            repeat(frames * 2) { floats.put(held.removeFirst()) }
            return frames
        }

        override fun release() {
            released = true
        }
    }

    private val filters = mutableListOf<DelayFilter>()
    private val processor = VocalReductionProcessor(createFilter = { DelayFilter().also(filters::add) }, bypassed = { false })
    private val output = mutableListOf<Int>()
    private var next = 0

    @After
    fun switchOff() {
        KaraokeMode.enabled = false
    }

    private fun start(encoding: Int = C.ENCODING_PCM_16BIT) {
        processor.configure(AudioProcessor.AudioFormat(1_000, 2, encoding))
        processor.flush()
    }

    private fun drain() {
        val buffer = processor.output
        while (buffer.hasRemaining()) output += buffer.short.toInt()
    }

    /** Plays numbered samples, so that a lost, repeated or moved one shows. */
    private fun play(chunks: Int) {
        repeat(chunks) {
            val buffer = ByteBuffer.allocateDirect(CHUNK * 4).order(ByteOrder.nativeOrder())
            repeat(CHUNK * 2) { buffer.putShort((next++ % 30_000).toShort()) }
            buffer.flip()
            processor.queueInput(buffer)
            assertEquals(0, buffer.remaining())
            drain()
        }
    }

    private fun finish() {
        processor.queueEndOfStream()
        repeat(3) { drain() }
        assertTrue(processor.isEnded)
    }

    private fun assertEverySampleOnceInOrder() = assertEquals(List(next) { it % 30_000 }, output)

    @Test
    fun `switched off the song passes straight through`() {
        start()
        play(5)
        assertEverySampleOnceInOrder()
        assertTrue(filters.isEmpty())
    }

    @Test
    fun `moving the switch in the middle of a song keeps every sample in order`() {
        start()
        play(5)
        KaraokeMode.enabled = true
        play(20)
        assertEquals((next / 2 - DELAY) * 2, output.size)
        KaraokeMode.enabled = false
        play(20)
        assertTrue("the filter steps aside", filters.single().released)
        assertEverySampleOnceInOrder()
        KaraokeMode.enabled = true
        play(10)
        assertEquals(2, filters.size)
        finish()
        assertEverySampleOnceInOrder()
    }

    @Test
    fun `the end of the song is not cut`() {
        KaraokeMode.enabled = true
        start()
        play(10)
        processor.queueEndOfStream()
        assertTrue(!processor.isEnded)
        repeat(2) { drain() }
        assertTrue(processor.isEnded)
        assertEverySampleOnceInOrder()
    }

    @Test
    fun `a seek forgets what was held`() {
        KaraokeMode.enabled = true
        start()
        play(10)
        processor.flush()
        assertTrue(filters.single().released)
        output.clear()
        next = 0
        play(10)
        finish()
        assertEverySampleOnceInOrder()
    }

    @Test
    fun `float audio keeps its values`() {
        KaraokeMode.enabled = true
        start(C.ENCODING_PCM_FLOAT)
        val sent = List(400) { it / 400f }
        val buffer = ByteBuffer.allocateDirect(1_600).order(ByteOrder.nativeOrder())
        sent.forEach(buffer::putFloat)
        buffer.flip()
        val received = mutableListOf<Float>()

        fun read() {
            val out = processor.output
            while (out.hasRemaining()) received += out.float
        }
        processor.queueInput(buffer)
        read()
        processor.queueEndOfStream()
        read()
        assertEquals(sent, received)
    }

    private companion object {
        const val DELAY = 70
        const val CHUNK = 30
    }
}
