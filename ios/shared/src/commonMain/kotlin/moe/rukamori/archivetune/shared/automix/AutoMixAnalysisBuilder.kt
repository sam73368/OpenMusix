/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.automix

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object AutoMixAnalysisBuilder {
    private const val FINAL_FADE_WINDOW_MS = 15_000L
    private const val FINAL_FADE_SMOOTHING_SPAN = 4
    private const val FINAL_FADE_QUIET_RATIO = 0.60f

    fun build(
        features: AutoMixFeatures,
        durationMs: Long,
    ): AutoMixAnalysis {
        if (features.flux.isEmpty() || features.energyCurve.isEmpty()) return AutoMixAnalysis.unusable(durationMs)
        val fluxRate = AUTO_MIX_SAMPLE_RATE.toDouble() / AUTO_MIX_FFT_HOP
        val fluxArray = features.flux.toFloatArray()
        val tempo = estimateTempo(fluxArray, fluxRate)
        val energy = features.energyCurve.toFloatArray()
        val vocal = normalizeVocalCurve(features.vocalCurve.toFloatArray())
        val level = robustMean(energy.toList()).coerceAtLeast(1e-6f)
        val floor = level * 0.10f
        val active = level * 0.35f
        val contentFloor = level * 0.15f

        var audibleStart = 0L
        var introEnd = 0L
        for (i in energy.indices) {
            if (energy[i] > floor) { audibleStart = i * AUTO_MIX_CURVE_STEP_MS; break }
        }
        for (i in energy.indices) {
            if (energy[i] > active) { introEnd = i * AUTO_MIX_CURVE_STEP_MS; break }
        }
        var contentEnd = durationMs
        for (i in energy.indices.reversed()) {
            if (energy[i] > contentFloor) { contentEnd = (i + 1) * AUTO_MIX_CURVE_STEP_MS; break }
        }
        var outroStart = introEnd
        for (i in energy.indices.reversed()) {
            if (energy[i] > active) { outroStart = i * AUTO_MIX_CURVE_STEP_MS; break }
        }
        if (outroStart < introEnd) outroStart = introEnd

        val mixOut = ArrayList<Long>(6)
        val tailFrom = max(introEnd, contentEnd - 30_000L)
        var i = (tailFrom / AUTO_MIX_CURVE_STEP_MS).toInt()
        while (i < energy.size - 2 && mixOut.size < 5) {
            val drop = energy[i] - energy[i + 1]
            if (drop > active * 0.8f && energy[i + 1] < active) {
                mixOut.add((i + 1) * AUTO_MIX_CURVE_STEP_MS)
                i += 8
            } else {
                i += 1
            }
        }
        mixOut.add((contentEnd - 12_000L).coerceAtLeast(introEnd))
        mixOut.add(outroStart)

        val finalFadeOnset = detectFinalFadeOnset(energy, introEnd, contentEnd)

        val mixIn = ArrayList<Long>(6)
        var j = (audibleStart / AUTO_MIX_CURVE_STEP_MS).toInt()
        val headTo = min(introEnd + 24_000L, contentEnd)
        while (j < energy.size - 1 && j * AUTO_MIX_CURVE_STEP_MS < headTo && mixIn.size < 4) {
            val rise = energy[j + 1] - energy[j]
            if (rise > active * 0.6f && energy[j] < active) {
                mixIn.add((j + 1) * AUTO_MIX_CURVE_STEP_MS)
                j += 8
            } else {
                j += 1
            }
        }
        mixIn.add(introEnd)

        return AutoMixAnalysis(
            durationMs = durationMs,
            bpm = tempo?.bpm ?: 0.0,
            beatIntervalMs = tempo?.intervalMs ?: 0.0,
            beatConfidence = tempo?.confidence ?: 0.0,
            downbeatPhaseMs = tempo?.phaseMs ?: 0.0,
            audibleStartMs = audibleStart,
            introEndMs = introEnd,
            outroStartMs = outroStart,
            contentEndMs = contentEnd,
            finalFadeOnsetMs = finalFadeOnset,
            mixInCandidatesMs = mixIn.distinct().sorted(),
            mixOutCandidatesMs = mixOut.distinct().sorted(),
            energyCurve = energy.toList(),
            vocalActivity = vocal.toList(),
        )
    }

    private fun detectFinalFadeOnset(
        energy: FloatArray,
        introEndMs: Long,
        contentEndMs: Long,
    ): Long {
        if (energy.isEmpty() || contentEndMs <= introEndMs) return contentEndMs
        val endIdx = (contentEndMs / AUTO_MIX_CURVE_STEP_MS).toInt().coerceAtMost(energy.size - 1)
        val startIdx =
            (maxOf(introEndMs, contentEndMs - FINAL_FADE_WINDOW_MS) / AUTO_MIX_CURVE_STEP_MS)
                .toInt().coerceIn(0, endIdx)
        if (endIdx <= startIdx) return contentEndMs
        val window = energy.sliceArray(startIdx..endIdx)
        if (window.size < 4) return contentEndMs

        val smooth = smoothCurve(window, FINAL_FADE_SMOOTHING_SPAN)
        val sorted = smooth.sorted()
        val loud = sorted[sorted.size * 9 / 10].coerceAtLeast(1e-6f)
        val quiet = loud * FINAL_FADE_QUIET_RATIO

        var lastLoudIdx = -1
        for (idx in smooth.indices) {
            if (smooth[idx] >= quiet) lastLoudIdx = idx
        }
        if (lastLoudIdx < 0 || lastLoudIdx >= smooth.size - 1) return contentEndMs
        return ((startIdx + lastLoudIdx + 1) * AUTO_MIX_CURVE_STEP_MS).coerceAtMost(contentEndMs)
    }

    private fun smoothCurve(
        curve: FloatArray,
        span: Int,
    ): FloatArray {
        if (curve.isEmpty() || span <= 0) return curve.copyOf()
        val out = FloatArray(curve.size)
        var acc = 0f
        var count = 0
        for (j in 0..span.coerceAtMost(curve.size - 1)) {
            acc += curve[j]
            count++
        }
        for (idx in curve.indices) {
            out[idx] = acc / count
            val add = idx + span + 1
            val remove = idx - span
            if (add < curve.size) {
                acc += curve[add]
                count++
            }
            if (remove >= 0) {
                acc -= curve[remove]
                count--
            }
        }
        return out
    }

    private fun normalizeVocalCurve(raw: FloatArray): FloatArray {
        if (raw.isEmpty()) return raw
        val sorted = raw.sorted()
        val median = sorted[sorted.size / 2]
        val spread = sorted[sorted.size * 19 / 20] - median
        if (spread <= 1e-6f) return FloatArray(raw.size) { 0.5f }
        return FloatArray(raw.size) { ((it - median) / spread).coerceIn(0f, 1f) }
    }

    private class TempoEstimate(
        val bpm: Double,
        val intervalMs: Double,
        val confidence: Double,
        val phaseMs: Double,
    )

    private fun estimateTempo(
        flux: FloatArray,
        fluxRate: Double,
    ): TempoEstimate? {
        if (flux.size < 64) return null
        val factor = max(1, (fluxRate / 187.0).toInt())
        val compactSize = flux.size / factor
        if (compactSize < 32) return null
        val compact = FloatArray(compactSize) { i ->
            var m = 0f
            for (k in 0 until factor) m = max(m, flux[i * factor + k])
            m
        }
        val compactRate = fluxRate / factor

        val mean = compact.average().toFloat()
        val centered = FloatArray(compact.size) { compact[it] - mean }
        var power = 0.0
        for (v in centered) power += v.toDouble() * v
        if (power <= 1e-9) return null

        val minLag = (compactRate * 60.0 / 180.0).toInt().coerceAtLeast(2)
        val maxLag = (compactRate * 60.0 / 60.0).toInt().coerceAtMost(centered.size / 2)
        if (maxLag <= minLag) return null

        var bestLag = -1
        var bestScore = 0.0
        var scoreSum = 0.0
        val scores = DoubleArray(maxLag - minLag + 1)
        for (lag in minLag..maxLag) {
            var dot = 0.0
            for (t in 0 until centered.size - lag) {
                dot += centered[t].toDouble() * centered[t + lag]
            }
            val score = dot / power
            scores[lag - minLag] = score
            scoreSum += score
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }
        if (bestLag <= 0) return null

        val avg = scoreSum / (maxLag - minLag + 1)
        val prominence = (bestScore - avg) / (abs(bestScore) + abs(avg) + 1e-9)
        val confidence = (prominence * 2.0).coerceIn(0.0, 1.0)

        var refinedLag = bestLag.toDouble()
        if (bestLag > minLag && bestLag < maxLag) {
            val before = scores[bestLag - minLag - 1]
            val peak = scores[bestLag - minLag]
            val after = scores[bestLag - minLag + 1]
            val curvature = before - 2.0 * peak + after
            if (curvature < -1e-12) {
                refinedLag += (0.5 * (before - after) / curvature).coerceIn(-0.5, 0.5)
            }
        }
        val rawIntervalMs = 1000.0 * refinedLag / compactRate
        var bpm = 60_000.0 / rawIntervalMs
        while (bpm < 70.0) bpm *= 2.0
        while (bpm > 180.0) bpm /= 2.0

        val barExact = refinedLag * 4.0
        val bar = barExact.roundToInt().coerceAtLeast(1)
        var bestPhase = 0
        var bestComb = -1.0
        for (phase in 0 until bar) {
            var comb = 0.0
            var step = 0
            var t = phase
            while (t < centered.size) {
                comb += centered[t].toDouble()
                step++
                t = (phase + step * barExact).roundToInt()
            }
            if (comb > bestComb) {
                bestComb = comb
                bestPhase = phase
            }
        }
        val phaseMs = 1000.0 * bestPhase / compactRate
        return TempoEstimate(
            bpm = bpm,
            intervalMs = 60_000.0 / bpm,
            confidence = confidence,
            phaseMs = phaseMs,
        )
    }
}
