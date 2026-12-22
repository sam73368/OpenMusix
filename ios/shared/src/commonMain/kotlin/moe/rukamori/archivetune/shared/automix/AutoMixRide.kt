/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.automix

import kotlin.math.max
import kotlin.math.pow

data class AutoMixCutoffs(
    val outgoingLowPassHz: Double,
    val outgoingHighPassHz: Double,
    val incomingLowPassHz: Double,
    val incomingHighPassHz: Double,
)

object AutoMixRide {
    const val OPEN_HZ = 20_000.0
    const val OFF_HZ = 10.0
    private const val SWEEP_SHAPE = 0.75
    private const val SWEEP_ENTRY_HIGH_HZ = 7_000.0
    private const val SWEEP_FLOOR_HZ = 300.0
    private const val ENTRY_OPEN_BY = 0.6
    private const val HANDOVER_ENTRY_HZ = 520.0
    private const val HANDOVER_CLASH_HZ = 950.0
    private const val HANDOVER_OPEN_BY = 0.45
    private const val BASS_HANDOVER_HZ = 200.0
    private const val EXIT_FROM_LATE = 0.30
    private const val EXIT_FROM_EARLY = 0.12
    private const val EXIT_LOW_HZ = 2_200.0
    private const val EXIT_CLASH_LOW_HZ = 1_100.0

    private val open = AutoMixCutoffs(OPEN_HZ, OFF_HZ, OPEN_HZ, OFF_HZ)

    fun cutoffs(
        plan: AutoMixPlan,
        progress: Double,
    ): AutoMixCutoffs =
        when (plan.style) {
            AutoMixStyle.DJ_FILTER -> sweepOut(plan, progress)
            AutoMixStyle.DJ_BLEND -> bassHandover(plan, progress)
            else -> open
        }

    private fun sweepOut(
        plan: AutoMixPlan,
        progress: Double,
    ): AutoMixCutoffs {
        val sweep = plan.filterSweep.coerceIn(0.0, 1.0)
        if (sweep <= 0.0) return open
        val floor = glide(OPEN_HZ, SWEEP_FLOOR_HZ, sweep)
        val relax = (1.0 - progress / ENTRY_OPEN_BY).coerceIn(0.0, 1.0)
        val entryTop = glide(OPEN_HZ, SWEEP_ENTRY_HIGH_HZ, sweep)
        return AutoMixCutoffs(
            glide(OPEN_HZ, floor, progress.pow(SWEEP_SHAPE)),
            OFF_HZ,
            OPEN_HZ,
            glide(OFF_HZ, entryTop, sweep * relax),
        )
    }

    private fun bassHandover(
        plan: AutoMixPlan,
        progress: Double,
    ): AutoMixCutoffs {
        val swapAt = plan.bassSwapFraction.coerceIn(0.05, 0.95)
        val handover = ((progress - swapAt) / 0.10 * 0.5 + 0.5).coerceIn(0.0, 1.0)
        val clash = plan.vocalOverlap.coerceIn(0.0, 1.0)
        val clashTop = glide(HANDOVER_ENTRY_HZ, HANDOVER_CLASH_HZ, clash)
        val relax = (1.0 - progress / HANDOVER_OPEN_BY).coerceIn(0.0, 1.0)
        val highEntry = glide(OFF_HZ, clashTop, relax)
        val highFloor = glide(OFF_HZ, BASS_HANDOVER_HZ, 1.0 - handover)
        val exitFrom = glide(EXIT_FROM_LATE, EXIT_FROM_EARLY, clash)
        val exitAmount = ((progress - exitFrom) / (1.0 - exitFrom)).coerceIn(0.0, 1.0)
        val exitFloor = glide(EXIT_LOW_HZ, EXIT_CLASH_LOW_HZ, clash)
        return AutoMixCutoffs(
            glide(OPEN_HZ, exitFloor, exitAmount),
            glide(OFF_HZ, BASS_HANDOVER_HZ, handover),
            OPEN_HZ,
            max(highEntry, highFloor),
        )
    }

    private fun glide(
        from: Double,
        to: Double,
        amount: Double,
    ): Double = from * (to / from).pow(amount.coerceIn(0.0, 1.0))
}
