/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.automix

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

const val AUTO_MIX_SAMPLE_RATE = 22_050
const val AUTO_MIX_FFT_SIZE = 1024
const val AUTO_MIX_FFT_HOP = AUTO_MIX_FFT_SIZE / 2

class AutoMixFeatures {
    val flux = ArrayList<Float>(8192)
    val energyCurve = ArrayList<Float>(2048)
    val vocalCurve = ArrayList<Float>(2048)

    private val fft = Fft(AUTO_MIX_FFT_SIZE)
    private val window = hannWindow(AUTO_MIX_FFT_SIZE)
    private val raw = FloatArray(AUTO_MIX_FFT_SIZE)
    private val real = FloatArray(AUTO_MIX_FFT_SIZE)
    private val imag = FloatArray(AUTO_MIX_FFT_SIZE)
    private val mag = FloatArray(AUTO_MIX_FFT_HOP)
    private val previous = FloatArray(AUTO_MIX_FFT_HOP)
    private var filled = 0
    private var total = 0L

    private val curveSamples = (AUTO_MIX_SAMPLE_RATE * AUTO_MIX_CURVE_STEP_MS / 1000L).toInt()
    private var curveFill = 0
    private var squareSum = 0.0
    private var bandSum = 0.0
    private var totalSum = 0.0
    private val vocalLowBin = max(1, (300.0 * AUTO_MIX_FFT_SIZE / AUTO_MIX_SAMPLE_RATE).toInt())
    private val vocalHighBin = min(AUTO_MIX_FFT_HOP - 1, (3400.0 * AUTO_MIX_FFT_SIZE / AUTO_MIX_SAMPLE_RATE).toInt())

    val durationMs: Long
        get() = total * 1000L / AUTO_MIX_SAMPLE_RATE

    fun push(samples: FloatArray) {
        for (sample in samples) push(sample)
    }

    private fun push(sample: Float) {
        total++
        raw[filled++] = sample
        if (filled == AUTO_MIX_FFT_SIZE) {
            transform()
            raw.copyInto(raw, 0, AUTO_MIX_FFT_HOP, AUTO_MIX_FFT_SIZE)
            filled = AUTO_MIX_FFT_HOP
        }
        squareSum += sample.toDouble() * sample
        curveFill++
        if (curveFill == curveSamples) {
            energyCurve.add(sqrt(squareSum / curveFill).toFloat())
            vocalCurve.add(if (totalSum > 1e-6) (bandSum / totalSum).toFloat() else 0f)
            squareSum = 0.0
            bandSum = 0.0
            totalSum = 0.0
            curveFill = 0
        }
    }

    private fun transform() {
        for (index in 0 until AUTO_MIX_FFT_SIZE) {
            real[index] = raw[index] * window[index]
            imag[index] = 0f
        }
        fft.magnitudeSpectrum(real, imag, mag)
        var rise = 0f
        for (bin in 0 until AUTO_MIX_FFT_HOP) {
            val value = mag[bin]
            val change = value - previous[bin]
            if (change > 0f) rise += change
            totalSum += value
            if (bin in vocalLowBin..vocalHighBin) bandSum += value
        }
        mag.copyInto(previous)
        flux.add(rise)
    }
}
