/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.automix.AUTO_MIX_SAMPLE_RATE
import moe.rukamori.archivetune.shared.automix.AutoMixAnalysis
import moe.rukamori.archivetune.shared.automix.AutoMixAnalysisBuilder
import moe.rukamori.archivetune.shared.automix.AutoMixFeatures
import moe.rukamori.archivetune.shared.automix.AutoMixPlanner
import moe.rukamori.archivetune.shared.automix.AutoMixRide
import moe.rukamori.archivetune.shared.automix.AutoMixStyle
import moe.rukamori.archivetune.shared.automix.AutoMixTrackInfo
import moe.rukamori.archivetune.shared.automix.SilenceSkipper
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AutoMixTest {
    private fun song(
        bpm: Double,
        seconds: Int,
        silentFrom: Int = -1,
        silentTo: Int = -1,
    ): AutoMixAnalysis {
        val random = Random(7)
        val beat = AUTO_MIX_SAMPLE_RATE * 60.0 / bpm
        val samples =
            FloatArray(seconds * AUTO_MIX_SAMPLE_RATE) { index ->
                val second = index / AUTO_MIX_SAMPLE_RATE
                if (second in silentFrom until silentTo) return@FloatArray 0f
                val sinceBeat = (index % beat) / AUTO_MIX_SAMPLE_RATE
                val hit = exp(-sinceBeat * 30) * (random.nextFloat() - 0.5f)
                (hit + 0.05 * sin(2 * PI * 220 * index / AUTO_MIX_SAMPLE_RATE)).toFloat()
            }
        val features = AutoMixFeatures()
        samples.toList().chunked(4096).forEach { features.push(it.toFloatArray()) }
        return AutoMixAnalysisBuilder.build(features, features.durationMs)
    }

    private fun info(analysis: AutoMixAnalysis) = AutoMixTrackInfo("x", analysis.durationMs, "", "", "")

    @Test
    fun tempoIsFound() {
        val analysis = song(120.0, 40)
        assertEquals(40_000L, analysis.durationMs)
        assertTrue(abs(analysis.bpm - 120.0) < 3.0, "bpm ${analysis.bpm}")
        assertTrue(analysis.isUsable)
    }

    @Test
    fun transitionStaysInsideTheSong() {
        val current = song(120.0, 60)
        val next = song(122.0, 60)
        val plan = AutoMixPlanner.plan(current, next, info(current), info(next), 6_000, 2_500, gaplessAlbum = false)
        assertTrue(plan.transitionStartMs in 40_000L..60_000L, "start ${plan.transitionStartMs}")
        assertTrue(plan.fadeMs in 2_500L..12_000L, "fade ${plan.fadeMs}")
        assertTrue(abs(plan.incomingPlaybackRate - 1.0) <= 0.04)
        val album = AutoMixPlanner.plan(current, next, info(current), info(next), 6_000, 2_500, gaplessAlbum = true)
        assertEquals(AutoMixStyle.GAPLESS, album.style)
    }

    @Test
    fun withoutAnalysisItFallsBackToAFade() {
        val info = AutoMixTrackInfo("x", 200_000, "", "", "")
        val plan = AutoMixPlanner.plan(null, null, info, info, 6_000, 2_500, gaplessAlbum = false)
        assertEquals(AutoMixStyle.EQUAL_POWER, plan.style)
        assertEquals(196_500L, plan.transitionStartMs)
        val open = AutoMixRide.cutoffs(plan, 0.5)
        assertEquals(AutoMixRide.OPEN_HZ, open.outgoingLowPassHz)
        assertEquals(AutoMixRide.OFF_HZ, open.incomingHighPassHz)
    }

    @Test
    fun longSilencesAreSkipped() {
        val analysis = song(120.0, 30, silentFrom = 10, silentTo = 15)
        val parts = SilenceSkipper.silentParts(analysis)
        val part = parts.single()
        assertTrue(part.startMs in 10_000L..10_800L, "start ${part.startMs}")
        assertTrue(part.endMs in 14_200L..15_000L, "end ${part.endMs}")
        assertNull(SilenceSkipper.target(9_000, 30_000, parts))
        assertEquals(part.endMs, assertNotNull(SilenceSkipper.target(11_000, 30_000, parts)))
        assertNull(SilenceSkipper.target(part.endMs - 100, 30_000, parts))
    }
}
