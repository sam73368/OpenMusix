/*
 * OpenMusix (2026)
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.playback.karaoke

import java.nio.ByteBuffer

/** Bindings of native/karaoke (see karaoke_engine.h for what each call does). */
internal object KaraokeNative {
    const val MODEL_FAST = 1
    const val MODEL_HIGH = 2

    const val PCM_16 = 0
    const val PCM_24 = 1
    const val PCM_32 = 2
    const val PCM_FLOAT = 3

    val available: Boolean = runCatching { System.loadLibrary("openmusix_karaoke") }.isSuccess

    @JvmStatic external fun nativeCreate(sampleRate: Int, storeSeconds: Double): Long

    @JvmStatic external fun nativeDestroy(handle: Long)

    @JvmStatic external fun nativeWrite(
        handle: Long,
        buffer: ByteBuffer,
        offset: Int,
        frames: Int,
        channels: Int,
        kind: Int,
    ): Boolean

    @JvmStatic external fun nativeEnd(handle: Long)

    @JvmStatic external fun nativeAvailable(handle: Long): Int

    @JvmStatic external fun nativeBuffered(handle: Long): Int

    /** Fills [out] with stereo floats and returns the number of frames. */
    @JvmStatic external fun nativeRead(handle: Long, out: ByteBuffer, maxFrames: Int): Int

    @JvmStatic external fun nativeEncode(stereo: ByteBuffer, out: ByteBuffer, frames: Int, channels: Int, kind: Int)

    @JvmStatic external fun nativeSetVocalLevel(handle: Long, level: Float)

    @JvmStatic external fun nativeCoveredUntil(handle: Long, from: Double): Double

    @JvmStatic external fun nativeModelFloats(model: Int): Int

    @JvmStatic external fun nativeStepSeconds(model: Int): Double

    @JvmStatic external fun nativeNext(
        handle: Long,
        model: Int,
        from: Double,
        keepFrom: Double,
        input: ByteBuffer,
    ): Boolean

    @JvmStatic external fun nativeFinish(handle: Long, first: ByteBuffer, second: ByteBuffer?)
}
