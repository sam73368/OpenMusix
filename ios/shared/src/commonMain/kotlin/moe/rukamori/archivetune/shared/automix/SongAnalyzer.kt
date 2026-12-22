/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.automix

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.player.AudioEngine
import moe.rukamori.archivetune.shared.player.AudioSampleSink
import moe.rukamori.archivetune.shared.player.PlayerTrack
import kotlin.math.roundToInt
import kotlin.time.Clock

class SongAnalyzer(
    private val engine: AudioEngine,
    private val scope: CoroutineScope,
    private val storage: KeyValueStorage,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val analyses = LinkedHashMap<String, AutoMixAnalysis>()
    private val failedAt = mutableMapOf<String, Long>()
    private val checked = mutableSetOf<String>()
    private var running: String? = null

    fun analysisFor(songId: String): AutoMixAnalysis? {
        analyses[songId]?.let { return it }
        if (!checked.add(songId)) return null
        val saved = storage.get(key(songId))?.let { runCatching { json.decodeFromString(AutoMixAnalysis.serializer(), it) }.getOrNull() }
        if (saved != null) remember(songId, saved)
        return saved
    }

    fun request(track: PlayerTrack) {
        if (running != null || analysisFor(track.id) != null) return
        failedAt[track.id]?.let { if (now() - it < RETRY_MS) return }
        running = track.id
        val features = AutoMixFeatures()
        engine.analyze(
            track,
            object : AudioSampleSink {
                override fun onSamples(samples: FloatArray) = features.push(samples)

                override fun onFinished(error: String?) {
                    val analysis = if (error == null) runCatching { AutoMixAnalysisBuilder.build(features, features.durationMs) }.getOrNull() else null
                    val text = analysis?.takeIf { it.isUsable }?.let { json.encodeToString(AutoMixAnalysis.serializer(), it.rounded()) }
                    scope.launch {
                        running = null
                        if (analysis == null || text == null) {
                            failedAt[track.id] = now()
                        } else {
                            failedAt.remove(track.id)
                            remember(track.id, analysis)
                            storage.set(key(track.id), text)
                        }
                    }
                }
            },
        )
    }

    private fun remember(
        songId: String,
        analysis: AutoMixAnalysis,
    ) {
        analyses[songId] = analysis
        if (analyses.size > MAX_IN_MEMORY) {
            val oldest = analyses.keys.first()
            analyses.remove(oldest)
            checked.remove(oldest)
        }
    }

    private fun AutoMixAnalysis.rounded() =
        copy(
            energyCurve = energyCurve.map { (it * 10_000).roundToInt() / 10_000f },
            vocalActivity = vocalActivity.map { (it * 100).roundToInt() / 100f },
        )

    private fun key(songId: String) = "openmusix.automix.v1." + songId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    private companion object {
        const val RETRY_MS = 5 * 60_000L
        const val MAX_IN_MEMORY = 40
    }
}
