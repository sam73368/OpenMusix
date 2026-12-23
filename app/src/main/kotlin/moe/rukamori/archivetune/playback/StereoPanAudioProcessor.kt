@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package moe.rukamori.archivetune.playback

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.C
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tanh

internal class BassEnhancerFilter {
    private var low = 0f
    private var harmonics = 0f

    fun reset() {
        low = 0f
        harmonics = 0f
    }

    fun contribution(
        mid: Float,
        lowAlpha: Float,
        harmonicsAlpha: Float,
        amount: Float,
    ): Float {
        low += lowAlpha * (mid - low)
        val shaped = tanh(DRIVE * low / FULL_SCALE) * FULL_SCALE / DRIVE
        harmonics += harmonicsAlpha * ((shaped - low) - harmonics)
        return amount * (LOW_GAIN * low + HARMONICS_GAIN * harmonics)
    }

    companion object {
        const val MIN_FREQUENCY_HZ = 40
        const val MAX_FREQUENCY_HZ = 120
        const val DEFAULT_FREQUENCY_HZ = 80
        const val DEFAULT_AMOUNT_PERCENT = 50

        private const val FULL_SCALE = 32767f
        private const val DRIVE = 4f
        private const val LOW_GAIN = 1.2f
        private const val HARMONICS_GAIN = 1.5f
        private const val HARMONICS_CUTOFF_RATIO = 4.0

        fun lowAlphaFor(
            sampleRate: Int,
            frequencyHz: Float,
        ): Float = 1f - exp(-2.0 * PI * frequencyHz / sampleRate).toFloat()

        fun harmonicsAlphaFor(
            sampleRate: Int,
            frequencyHz: Float,
        ): Float = 1f - exp(-2.0 * PI * frequencyHz * HARMONICS_CUTOFF_RATIO / sampleRate).toFloat()
    }
}

class StereoPanAudioProcessor : BaseAudioProcessor() {
    @Volatile
    private var balance: Float = 0f

    @Volatile
    private var rotationEnabled: Boolean = false

    @Volatile
    private var rotationSpeedHz: Float = DEFAULT_SPEED_HZ

    @Volatile
    private var bassAmount: Float = 0f

    @Volatile
    private var bassFrequencyHz: Float = BassEnhancerFilter.DEFAULT_FREQUENCY_HZ.toFloat()

    private var phase: Double = 0.0

    private val bassFilter = BassEnhancerFilter()

    private var echoHistory: ShortArray? = null
    private var echoWriteIndex: Int = 0
    private var echoDelay1Samples: Int = 0
    private var echoDelay2Samples: Int = 0

    fun setBalance(value: Float) {
        balance = value.coerceIn(-1f, 1f)
    }

    fun setRotation(enabled: Boolean, speedHz: Float) {
        rotationEnabled = enabled
        rotationSpeedHz = speedHz.coerceIn(MIN_SPEED_HZ, MAX_SPEED_HZ)
    }

    fun setBassEnhancer(
        amount: Float,
        frequencyHz: Float,
    ) {
        bassAmount = amount.coerceIn(0f, 1f)
        bassFrequencyHz =
            frequencyHz.coerceIn(
                BassEnhancerFilter.MIN_FREQUENCY_HZ.toFloat(),
                BassEnhancerFilter.MAX_FREQUENCY_HZ.toFloat(),
            )
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (moe.rukamori.archivetune.playback.dsp.BitPerfectRuntime.chainBypassActive) {
            AudioProcessor.AudioFormat.NOT_SET
        } else if ((inputAudioFormat.encoding == C.ENCODING_PCM_16BIT ||
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) &&
            inputAudioFormat.channelCount == STEREO_CHANNEL_COUNT
        ) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return

        val format = inputAudioFormat
        val floatIn = format.encoding == C.ENCODING_PCM_FLOAT
        val balanceNow = balance
        val rotationOn = rotationEnabled
        val balanceOn = abs(balanceNow) > BALANCE_EPSILON
        val bassNow = bassAmount
        val bassOn = bassNow > BASS_EPSILON
        if (
            (!floatIn && format.encoding != C.ENCODING_PCM_16BIT) ||
            format.channelCount != STEREO_CHANNEL_COUNT ||
            format.sampleRate <= 0 ||
            (!rotationOn && !balanceOn && !bassOn)
        ) {
            replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
            return
        }

        val sampleRate = format.sampleRate
        val bassLowAlpha = BassEnhancerFilter.lowAlphaFor(sampleRate, bassFrequencyHz)
        val bassHarmonicsAlpha = BassEnhancerFilter.harmonicsAlphaFor(sampleRate, bassFrequencyHz)

        val history = ensureEchoHistory(sampleRate)
        val bytesPerSample = if (floatIn) 4 else 2
        val frameCount = inputBuffer.remaining() / (bytesPerSample * STEREO_CHANNEL_COUNT)
        val output = replaceOutputBuffer(frameCount * bytesPerSample * STEREO_CHANNEL_COUNT)

        val speedHz = rotationSpeedHz
        val phaseStep = 2.0 * PI * speedHz / sampleRate
        val swingHalfWidth = PULSATOR_WIDTH / 2f

        val dryGain = if (rotationOn) ECHO_OUT_GAIN else 1f
        val echoGain = if (rotationOn) ECHO_OUT_GAIN * ECHO_IN_GAIN else 0f
        val tap1Gain = echoGain * ECHO_TAP1_DECAY
        val tap2Gain = echoGain * ECHO_TAP2_DECAY

        val balanceLeft = if (balanceOn) 1f - max(0f, balanceNow) else 1f
        val balanceRight = if (balanceOn) 1f - max(0f, -balanceNow) else 1f

        var localPhase = phase
        val delay1 = echoDelay1Samples
        val delay2 = echoDelay2Samples
        val historySize = history.size
        val framesCount = historySize / STEREO_CHANNEL_COUNT
        var writeIndex = echoWriteIndex

        repeat(frameCount) {
            val rawLeft: Float
            val rawRight: Float
            if (floatIn) {
                rawLeft = inputBuffer.float * 32767f
                rawRight = inputBuffer.float * 32767f
            } else {
                rawLeft = inputBuffer.short.toFloat()
                rawRight = inputBuffer.short.toFloat()
            }
            var inLeft = rawLeft
            var inRight = rawRight
            if (bassOn) {
                val boost = bassFilter.contribution((rawLeft + rawRight) * 0.5f, bassLowAlpha, bassHarmonicsAlpha, bassNow)
                inLeft += boost
                inRight += boost
            }

            val left: Float
            val right: Float
            if (rotationOn) {
                val swing = sin(localPhase).toFloat()
                val modLeft = 0.5f + swingHalfWidth * swing
                val modRight = 0.5f - swingHalfWidth * swing
                left = inLeft * modLeft
                right = inRight * modRight
                localPhase += phaseStep
            } else {
                left = inLeft
                right = inRight
            }

            var outLeft = left * balanceLeft * dryGain
            var outRight = right * balanceRight * dryGain
            if (rotationOn) {
                val frame1 = (writeIndex - delay1 + framesCount) % framesCount
                val frame2 = (writeIndex - delay2 + framesCount) % framesCount
                outLeft += tap1Gain * history[frame1 * STEREO_CHANNEL_COUNT] +
                    tap2Gain * history[frame2 * STEREO_CHANNEL_COUNT]
                outRight += tap1Gain * history[frame1 * STEREO_CHANNEL_COUNT + 1] +
                    tap2Gain * history[frame2 * STEREO_CHANNEL_COUNT + 1]
            }

            if (rotationOn || bassOn) {
                outLeft = softLimit(outLeft)
                outRight = softLimit(outRight)
            }

            if (rotationOn) {
                history[writeIndex * STEREO_CHANNEL_COUNT] = clampToPcm16(inLeft)
                history[writeIndex * STEREO_CHANNEL_COUNT + 1] = clampToPcm16(inRight)
                writeIndex = (writeIndex + 1) % framesCount
            }

            if (floatIn) {
                output.putFloat(outLeft / 32767f)
                output.putFloat(outRight / 32767f)
            } else {
                output.putShort(clampToPcm16(outLeft))
                output.putShort(clampToPcm16(outRight))
            }
        }

        phase = localPhase % (2.0 * PI)
        echoWriteIndex = writeIndex

        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    override fun onFlush() {
        echoHistory?.fill(0)
        echoWriteIndex = 0
        bassFilter.reset()
    }

    override fun onReset() {
        phase = 0.0
        echoHistory = null
        echoWriteIndex = 0
        bassFilter.reset()
    }

    private fun ensureEchoHistory(sampleRate: Int): ShortArray {
        val delay1 = max(1, sampleRate * ECHO_TAP1_DELAY_MS / 1000)
        val delay2 = max(delay1 + 1, sampleRate * ECHO_TAP2_DELAY_MS / 1000)
        val frames = delay2 + 1
        val existing = echoHistory
        if (existing != null && echoDelay1Samples == delay1 && echoDelay2Samples == delay2 && existing.size == frames * STEREO_CHANNEL_COUNT) {
            return existing
        }
        echoDelay1Samples = delay1
        echoDelay2Samples = delay2
        val fresh = ShortArray(frames * STEREO_CHANNEL_COUNT)
        echoHistory = fresh
        echoWriteIndex = 0
        return fresh
    }

    private fun softLimit(value: Float): Float {
        if (abs(value) <= LIMITER_CEILING) return value
        val sign = if (value >= 0) 1 else -1

        val overshoot = abs(value) - LIMITER_CEILING
        return sign * (LIMITER_CEILING + overshoot / (1f + overshoot * KNEE_SHARPNESS))
    }

    private fun clampToPcm16(value: Float): Short = value.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    private companion object {
        const val STEREO_CHANNEL_COUNT = 2
        const val BYTES_PER_SAMPLE = 2

        const val PULSATOR_WIDTH = 0.75f

        const val ECHO_IN_GAIN = 0.6f
        const val ECHO_OUT_GAIN = 0.4f
        const val ECHO_TAP1_DELAY_MS = 30
        const val ECHO_TAP2_DELAY_MS = 60
        const val ECHO_TAP1_DECAY = 0.2f
        const val ECHO_TAP2_DECAY = 0.15f

        const val LIMITER_CEILING = 0.97f * Short.MAX_VALUE
        const val KNEE_SHARPNESS = 0.02f

        const val BALANCE_EPSILON = 0.005f
        const val BASS_EPSILON = 0.005f

        const val MIN_SPEED_HZ = 0.03f
        const val MAX_SPEED_HZ = 0.25f
        const val DEFAULT_SPEED_HZ = 0.2f
    }
}
