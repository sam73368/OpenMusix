/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.automix

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.player.toPlayerTrack
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube

class AutoMix(
    private val analyzer: SongAnalyzer,
) {
    private var silentId: String? = null
    private var silentParts: List<SilentPart> = emptyList()

    fun plan(
        current: SongItem,
        upcoming: SongItem,
        durationMs: Long,
    ): AutoMixPlan {
        val next = analyzer.analysisFor(upcoming.id)
        return AutoMixPlanner.plan(
            current = analyzer.analysisFor(current.id),
            next = next,
            currentTrack = info(current, durationMs),
            nextTrack = info(upcoming, next?.durationMs ?: ((upcoming.duration ?: 0) * 1000L)),
            fallbackFadeMs = FALLBACK_FADE_MS,
            minFadeMs = MIN_FADE_MS,
            gaplessAlbum = current.album != null && current.album?.id == upcoming.album?.id,
        )
    }

    fun start(
        scope: CoroutineScope,
        player: PlayerController,
        mixing: () -> Boolean,
        skippingSilence: () -> Boolean,
    ) {
        scope.launch {
            while (isActive) {
                delay(TICK_MS)
                val mix = mixing()
                val skip = skippingSilence()
                if ((!mix && !skip) || !player.isPlaying.value) continue
                val index = player.currentIndex.value
                val current = player.currentSong?.takeIf(::canAnalyze) ?: continue
                analyzer.request(current.toPlayerTrack())
                if (analyzer.analysisFor(current.id) != null || player.positionMs.value > NEXT_AFTER_MS) {
                    player.queue.value.getOrNull(index + 1)?.takeIf(::canAnalyze)?.let { analyzer.request(it.toPlayerTrack()) }
                }
                if (skip) skipSilence(player, current.id)
            }
        }
    }

    private fun skipSilence(
        player: PlayerController,
        songId: String,
    ) {
        val analysis = analyzer.analysisFor(songId) ?: return
        if (silentId != songId) {
            silentId = songId
            silentParts = SilenceSkipper.silentParts(analysis)
        }
        SilenceSkipper.target(player.positionMs.value, player.durationMs.value, silentParts)?.let(player::seekTo)
    }

    private fun canAnalyze(song: SongItem): Boolean = !song.id.isRadioMediaId() && !song.id.isOutsideYouTube() && (song.duration ?: 0) <= MAX_SONG_SECONDS

    private fun info(
        song: SongItem,
        durationMs: Long,
    ) = AutoMixTrackInfo(song.id, durationMs, song.title, song.artists.joinToString { it.name }, song.album?.name.orEmpty())

    private companion object {
        const val TICK_MS = 250L
        const val NEXT_AFTER_MS = 30_000L
        const val FALLBACK_FADE_MS = 6_000L
        const val MIN_FADE_MS = 2_500L
        const val MAX_SONG_SECONDS = 900
    }
}
