/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.automix

import kotlin.math.max
import kotlin.math.min

data class SilentPart(
    val startMs: Long,
    val endMs: Long,
)

object SilenceSkipper {
    private const val MIN_SILENCE_MS = 1_000L
    private const val MARGIN_MS = 250L
    private const val MIN_JUMP_MS = 400L
    private const val RELATIVE_FLOOR = 0.02f
    private const val ABSOLUTE_FLOOR = 0.0005f

    fun silentParts(analysis: AutoMixAnalysis): List<SilentPart> {
        val energy = analysis.energyCurve
        if (energy.isEmpty()) return emptyList()
        val floor = max(ABSOLUTE_FLOOR, robustMean(energy) * RELATIVE_FLOOR)
        val parts = mutableListOf<SilentPart>()
        var from = -1
        for (index in 0..energy.size) {
            val silent = index < energy.size && energy[index] <= floor
            if (silent && from < 0) from = index
            if (!silent && from >= 0) {
                val start = from * AUTO_MIX_CURVE_STEP_MS
                val end = index * AUTO_MIX_CURVE_STEP_MS
                if (end - start >= MIN_SILENCE_MS) parts += SilentPart(if (from == 0) 0L else start + MARGIN_MS, end - MARGIN_MS)
                from = -1
            }
        }
        return parts
    }

    fun target(
        positionMs: Long,
        durationMs: Long,
        parts: List<SilentPart>,
    ): Long? {
        val part = parts.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs } ?: return null
        val end = if (durationMs > 0) min(part.endMs, durationMs - MARGIN_MS) else part.endMs
        return end.takeIf { it - positionMs >= MIN_JUMP_MS }
    }
}
