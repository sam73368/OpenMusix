/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.lyrics

import kotlinx.coroutines.CancellationException
import moe.rukamori.archivetune.shared.ai.AiConfig
import moe.rukamori.archivetune.shared.ai.AiException
import moe.rukamori.archivetune.shared.ai.AiLyricsService
import moe.rukamori.archivetune.shared.ai.AiProvider
import moe.rukamori.archivetune.shared.platform.NoPlatformServices
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.settings.AppSettings

class LyricsExtras(
    private val platform: PlatformServices = NoPlatformServices,
    private val ai: AiLyricsService = AiLyricsService(),
) {
    private val translations = mutableMapOf<String, List<String>>()
    private val aiRomanizations = mutableMapOf<String, List<String>>()

    fun config(settings: AppSettings): AiConfig =
        AiConfig(
            provider = AiProvider.from(settings.aiProvider),
            apiKey = platform.readSecret(AiLyricsService.KEY_SECRET).orEmpty(),
            model = settings.aiModel,
            endpoint = settings.aiEndpoint,
        )

    fun saveKey(key: String) = platform.writeSecret(AiLyricsService.KEY_SECRET, key.trim().ifBlank { null })

    fun hasKey(): Boolean = !platform.readSecret(AiLyricsService.KEY_SECRET).isNullOrBlank()

    suspend fun romanize(
        songId: String,
        lines: List<String>,
        settings: AppSettings,
    ): List<String?> {
        val japanese = LyricsScript.isJapanese(lines)

        fun wanted(line: String) = LyricsScript.of(line, japanese)?.let { it !in settings.lyricsNotRomanized } == true
        val local = lines.map { line -> if (wanted(line)) platform.romanize(line)?.trim()?.takeIf { it.isNotBlank() && it != line } else null }
        if (lines.indices.none { wanted(lines[it]) && local[it] == null }) return local
        val config = config(settings)
        if (!config.canRomanize) return local
        val cacheKey = "$songId|${lines.hashCode()}"
        val remote =
            aiRomanizations[cacheKey] ?: attempt { ai.romanize(config, lines) }.getOrNull()?.also { aiRomanizations[cacheKey] = it }
                ?: return local
        return lines.indices.map { index -> local[index] ?: remote[index].takeIf { wanted(lines[index]) && it.isNotBlank() && it != lines[index] } }
    }

    suspend fun translate(
        songId: String,
        lines: List<String>,
        settings: AppSettings,
    ): Result<List<String>> {
        val config = config(settings)
        if (!config.canCall) return Result.failure(AiException("Configure un service de traduction dans Réglages › Paroles."))
        val cacheKey = "$songId|${settings.translationLanguage}|${config.provider}|${lines.hashCode()}"
        translations[cacheKey]?.let { return Result.success(it) }
        val indexed = lines.withIndex().filter { it.value.isNotBlank() }
        return attempt {
            val translated = ai.translate(config, settings.translationLanguage, indexed.map { it.value })
            val full = MutableList(lines.size) { "" }
            indexed.forEachIndexed { position, entry -> full[entry.index] = translated[position] }
            full.toList().also { translations[cacheKey] = it }
        }
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Result.failure(error)
        }

    companion object {
        var shared: LyricsExtras = LyricsExtras()

        fun needsRomanization(text: String): Boolean = text.any { it.isLetter() && it.code > 0x024F && it.code !in 0x1E00..0x1EFF }
    }
}
