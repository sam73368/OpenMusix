/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.settings

import moe.rukamori.archivetune.shared.lyrics.LyricsScript
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.sponsorblock.SponsorBlock
import moe.rukamori.archivetune.shared.sponsorblock.SponsorBlockCategory

private const val LOOK_VERSION = 1
private const val ANDROID_LOOK_THEME = "ocean_blue"

@Serializable
data class AppSettings(
    val radioWhenQueueEnds: Boolean = true,
    val recordHistory: Boolean = true,
    val historySeconds: Int = 0,
    val lyricsPreload: Int = 3,
    val showLyricsButton: Boolean = true,
    val queueLocked: Boolean = true,
    val playlistLocked: Boolean = true,
    val showViewCounts: Boolean = true,
    val minimalHome: Boolean = false,
    val imageCacheMb: Int = 512,
    val karaoke: Boolean = false,
    val immersivePlayer: Boolean = true,
    val playerDesign: String = "",
    val playerBackdrop: String = "THEME",
    val sliderLook: String = "STANDARD",
    val showVideosInSearch: Boolean = false,
    val themeId: String = ANDROID_LOOK_THEME,
    val darkMode: String = "ON",
    val pureBlack: Boolean = true,
    val randomThemeOnStartup: Boolean = false,
    val lyricsRomanize: Boolean = false,
    val lyricsNotRomanized: Set<LyricsScript> = emptySet(),
    val lyricsTranslate: Boolean = false,
    val lyricsWordByWord: Boolean = true,
    val lyricsTextScale: Float = 1f,
    val lyricsCentered: Boolean = false,
    val aiProvider: String = "NONE",
    val aiModel: String = "",
    val aiEndpoint: String = "",
    val translationLanguage: String = "French",
    val canvas: Boolean = false,
    val crossfadeSeconds: Int = 0,
    val preloadNext: Boolean = true,
    val skipOnError: Boolean = true,
    val permanentShuffle: Boolean = false,
    val autoMix: Boolean = false,
    val skipSilence: Boolean = false,
    val smartShuffle: Boolean = false,
    val smartShuffleEvery: Int = 3,
    val keepQueue: Boolean = true,
    val playSongKeepsQueue: Boolean = true,
    val lowDataMode: Boolean = true,
    val plexReportPlays: Boolean = true,
    val swipeToQueue: Boolean = true,
    val swipePlayer: Boolean = true,
    val startTab: String = "HOME",
    val uiScale: Float = 1f,
    val sponsorBlock: Boolean = true,
    val sponsorCategories: List<String> = SponsorBlockCategory.entries.map { it.apiValue },
    val sponsorApiUrl: String = SponsorBlock.DEFAULT_API_URL,
    val lookVersion: Int = 0,
    val librarySorts: Map<String, String> = emptyMap(),
    val libraryLists: Set<String> = emptySet(),
    val hideExplicit: Boolean = false,
    val contentLanguage: String = "fr",
    val contentCountry: String = "CA",
    val recordSearches: Boolean = true,
    val topLength: Int = 50,
    val downloadLiked: Boolean = false,
    val downloadOnWifiOnly: Boolean = false,
    val noFadeInAlbums: Boolean = true,
    val lyricsTapToSeek: Boolean = true,
    val lyricsAutoScroll: Boolean = true,
    val lyricsSpacing: Float = 1f,
    val lyricsFirstSource: String = "",
    val lyricsOffSources: Set<String> = emptySet(),
    val recommendations: Boolean = true,
    val recommendationRecency: Float = 0.5f,
    val appLock: Boolean = false,
    val appLockDelaySeconds: Int = 0,
    val canvasOffSongs: Set<String> = emptySet(),
    val hideAiContent: Boolean = false,
    val hideAiModerate: Boolean = false,
    val hiddenLibraryCards: Set<String> = emptySet(),
    val hideNavLabels: Boolean = false,
    val lyricsBlur: Boolean = false,
    val scrobbleNowPlaying: Boolean = true,
)

internal fun AppSettings.withAndroidLook(): AppSettings =
    when {
        lookVersion >= LOOK_VERSION -> this
        themeId == "openmusix" -> copy(themeId = ANDROID_LOOK_THEME, pureBlack = true, lookVersion = LOOK_VERSION)
        else -> copy(lookVersion = LOOK_VERSION)
    }

class SettingsStore(
    private val storage: KeyValueStorage,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private val _settings =
        MutableStateFlow(
            storage.get(KEY)?.let { runCatching { json.decodeFromString(AppSettings.serializer(), it) }.getOrNull() }
                ?.withAndroidLook()
                ?: AppSettings(lookVersion = LOOK_VERSION),
        )
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    init {
        ContentPreferences.apply(_settings.value)
    }

    val current: AppSettings
        get() = _settings.value

    fun update(change: (AppSettings) -> AppSettings) {
        val updated = change(_settings.value)
        if (updated == _settings.value) return
        _settings.value = updated
        ContentPreferences.apply(updated)
        storage.set(KEY, json.encodeToString(AppSettings.serializer(), updated))
    }

    companion object {
        const val KEY = "openmusix.settings.v1"
    }
}

val LocalSettings = staticCompositionLocalOf { SettingsStore(InMemoryStorage()) }
