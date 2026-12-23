/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.screens.settings

import moe.rukamori.archivetune.constants.BitPerfectOutputKey
import moe.rukamori.archivetune.constants.BitPerfectNativeRateKey
import moe.rukamori.archivetune.ui.component.SpringySwitch
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import moe.rukamori.archivetune.BuildConfig
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.AlbumCanvasEnabledKey
import moe.rukamori.archivetune.constants.TikTokMainLyricsEnabledKey
import moe.rukamori.archivetune.constants.ArchiveTuneCanvasKey
import moe.rukamori.archivetune.constants.SpotifyCanvasKey
import moe.rukamori.archivetune.constants.ProceduralArtworkEnabledKey
import moe.rukamori.archivetune.constants.CanvasAudioReactiveKey
import moe.rukamori.archivetune.constants.DolbyFfmpegDecoderKey
import moe.rukamori.archivetune.constants.AudioNormalizationKey
import moe.rukamori.archivetune.constants.AudioOffload
import moe.rukamori.archivetune.constants.FloatDspEnabledKey
import moe.rukamori.archivetune.constants.LastwaveAudioProcessingKey
import moe.rukamori.archivetune.constants.TryptifyAudioProcessingKey
import moe.rukamori.archivetune.constants.UsbExclusiveAudioKey
import moe.rukamori.archivetune.constants.AutoDownloadOnLikeKey
import moe.rukamori.archivetune.constants.AutoSkipNextOnErrorKey
import moe.rukamori.archivetune.constants.AutoStartOnBluetoothKey
import moe.rukamori.archivetune.constants.BackdropEnabledKey
import moe.rukamori.archivetune.constants.CropThumbnailToSquareKey
import moe.rukamori.archivetune.constants.CrossfadeEnabledKey
import moe.rukamori.archivetune.constants.CrossfadeGaplessKey
import moe.rukamori.archivetune.constants.DisableAnimationsKey
import moe.rukamori.archivetune.constants.DisableBlurKey
import moe.rukamori.archivetune.constants.DisableScreenshotKey
import moe.rukamori.archivetune.constants.EnableVideoPlaybackKey
import moe.rukamori.archivetune.constants.EnablePipModeKey
import moe.rukamori.archivetune.constants.EnableDiscordRPCKey
import moe.rukamori.archivetune.constants.EnableLastFMScrobblingKey
import moe.rukamori.archivetune.constants.EnableTranslatorKey
import moe.rukamori.archivetune.constants.ExternalDownloaderEnabledKey
import moe.rukamori.archivetune.constants.ForceHighRefreshRateKey
import moe.rukamori.archivetune.constants.HideAiMixKey
import moe.rukamori.archivetune.constants.HideStatusBarKey
import moe.rukamori.archivetune.constants.HideExplicitKey
import moe.rukamori.archivetune.constants.HideNavigationBarLabelsKey
import moe.rukamori.archivetune.constants.HidePlayerThumbnailKey
import moe.rukamori.archivetune.constants.HideScrollbarKey
import moe.rukamori.archivetune.constants.ShowVideosInSearchKey
import moe.rukamori.archivetune.constants.EnableHapticFeedbackKey
import moe.rukamori.archivetune.constants.ListenBrainzEnabledKey
import moe.rukamori.archivetune.constants.LowDataModeKey
import moe.rukamori.archivetune.constants.LyricsClickKey
import moe.rukamori.archivetune.constants.LyricsScrollKey
import moe.rukamori.archivetune.constants.AutoHideLyricsPlayerControlsKey
import moe.rukamori.archivetune.constants.ShowLyricsPlayerControlsKey
import moe.rukamori.archivetune.constants.LiquidGlassEnabledKey
import moe.rukamori.archivetune.constants.LiquidGlassChromaticAberrationKey
import moe.rukamori.archivetune.constants.LiquidGlassDepth3DKey
import moe.rukamori.archivetune.constants.LiquidGlassBackdropVibrancyKey
import moe.rukamori.archivetune.constants.LiquidGlassAdaptiveLuminanceKey
import moe.rukamori.archivetune.constants.LiquidGlassNavBarEnabledKey
import moe.rukamori.archivetune.constants.SukisuLiquidGlassNavBarKey
import moe.rukamori.archivetune.constants.NavigationBarFrostedBlurKey
import moe.rukamori.archivetune.constants.PauseListenHistoryKey
import moe.rukamori.archivetune.constants.PlexReportPlaysKey
import moe.rukamori.archivetune.constants.PauseOnDeviceMuteKey
import moe.rukamori.archivetune.constants.PauseSearchHistoryKey
import moe.rukamori.archivetune.constants.PermanentShuffleKey
import moe.rukamori.archivetune.constants.PersistentQueueKey
import moe.rukamori.archivetune.constants.PlaySongKeepsQueueKey
import moe.rukamori.archivetune.constants.ProxyEnabledKey
import moe.rukamori.archivetune.constants.RandomThemeOnStartupKey
import moe.rukamori.archivetune.constants.SeekExtraSeconds
import moe.rukamori.archivetune.constants.ShowHomeCategoryChipsKey
import moe.rukamori.archivetune.constants.ShowPlayerVolumeBarKey
import moe.rukamori.archivetune.constants.ShowSpotifyPlaylistsKey
import moe.rukamori.archivetune.constants.KaraokeModeKey
import moe.rukamori.archivetune.constants.SkipSilenceKey
import moe.rukamori.archivetune.constants.SmartTrimmerKey
import moe.rukamori.archivetune.constants.StopMusicOnTaskClearKey
import moe.rukamori.archivetune.constants.SwipeToSongKey
import moe.rukamori.archivetune.constants.TelegramLosslessOnlyKey
import moe.rukamori.archivetune.constants.TidalArtworkFallbackEnabledKey
import moe.rukamori.archivetune.constants.TidalEnabledKey
import moe.rukamori.archivetune.constants.UseSystemFontKey
import moe.rukamori.archivetune.constants.WakelockKey
import moe.rukamori.archivetune.constants.AllowAgeRestrictedKey
import moe.rukamori.archivetune.constants.AodArtworkGlowKey
import moe.rukamori.archivetune.constants.AodAutoStartScreenOffKey
import moe.rukamori.archivetune.constants.AodShowAlbumKey
import moe.rukamori.archivetune.constants.AodShowArtistKey
import moe.rukamori.archivetune.constants.AodShowControlsKey
import moe.rukamori.archivetune.constants.AodShowExitButtonKey
import moe.rukamori.archivetune.constants.AodShowLyricsKey
import moe.rukamori.archivetune.constants.AodShowProgressKey
import moe.rukamori.archivetune.constants.AodShowThumbnailKey
import moe.rukamori.archivetune.constants.AodShowTimeLabelsKey
import moe.rukamori.archivetune.constants.AutoChoosePlaybackClientKey
import moe.rukamori.archivetune.constants.AutoTranslateLyricsKey
import moe.rukamori.archivetune.constants.DeezerEnabledKey
import moe.rukamori.archivetune.constants.SoundCloudEnabledKey
import moe.rukamori.archivetune.constants.SpotifyDirectEnabledKey
import moe.rukamori.archivetune.constants.SpotifyFillGapsKey
import moe.rukamori.archivetune.constants.EnableDnsOverHttpsKey
import moe.rukamori.archivetune.constants.EnableMusixmatchExperimentalKey
import moe.rukamori.archivetune.constants.HideCachedCardKey
import moe.rukamori.archivetune.constants.HideLikedSongsCardKey
import moe.rukamori.archivetune.constants.HideLocalFilesCardKey
import moe.rukamori.archivetune.constants.HideOfflineCardKey
import moe.rukamori.archivetune.constants.HideTop50CardKey
import moe.rukamori.archivetune.constants.JioSaavnEnabledKey
import moe.rukamori.archivetune.constants.LyricsLineBlurKey
import moe.rukamori.archivetune.constants.LyricsRomanizeChineseKey
import moe.rukamori.archivetune.constants.LyricsRomanizeHindiKey
import moe.rukamori.archivetune.constants.LyricsRomanizeJapaneseKey
import moe.rukamori.archivetune.constants.LyricsRomanizeKoreanKey
import moe.rukamori.archivetune.constants.MinimalHomeModeKey
import moe.rukamori.archivetune.constants.NavigationBarTintFrostedBlurKey
import moe.rukamori.archivetune.constants.QobuzBackupEnabledKey
import moe.rukamori.archivetune.constants.QobuzEnabledKey
import moe.rukamori.archivetune.constants.ShowTagsInLibraryKey
import moe.rukamori.archivetune.constants.StreamBypassProxyKey
import moe.rukamori.archivetune.constants.SwipeThumbnailKey
import moe.rukamori.archivetune.constants.ShowViewCountsKey
import moe.rukamori.archivetune.constants.TabletModeEnabledKey
import moe.rukamori.archivetune.constants.TidalAccountFirstKey
import moe.rukamori.archivetune.constants.ListenTogetherSyncVolumeKey
import moe.rukamori.archivetune.utils.rememberPreference

internal object SettingsIconPalette {
    val Account = Color(0xFF4285F4)
    val Stats = Color(0xFFEC407A)
    val Appearance = Color(0xFFAB47BC)
    val AppearanceExtras = Color(0xFF7E57C2)
    val Aod = Color(0xFF3949AB)
    val NavigationBar = Color(0xFF29B6F6)
    val Playback = Color(0xFFEF5350)
    val Sources = Color(0xFF26A69A)
    val JioSaavn = Color(0xFFFFA726)
    val QqMusic = Color(0xFF7CB342)
    val Deezer = Color(0xFF9C27B0)
    val Lyrics = Color(0xFF42A5F5)
    val LyricsProviders = Color(0xFF26C6DA)
    val LyricsRomanisation = Color(0xFF66BB6A)
    val LanguagePacks = Color(0xFF8D6E63)
    val Content = Color(0xFFFFB300)
    val Behavior = Color(0xFF78909C)
    val AndroidAuto = Color(0xFF00ACC1)
    val Alarms = Color(0xFFFFB547)
    val Integration = Color(0xFF7C4DFF)
    val AiIntegration = Color(0xFFF06292)
    val DiscordExperimental = Color(0xFF5865F2)
    val Tidal = Color(0xFF00BFA5)
    val Qobuz = Color(0xFFFF8A65)
    val Telegram = Color(0xFF29A9EB)
    val Plex = Color(0xFFE5A00D)
    val Internet = Color(0xFF5C6BC0)
    val PoToken = Color(0xFFFFB300)
    val Storage = Color(0xFF78909C)
    val Downloads = Color(0xFF66BB6A)
    val BackupRestore = Color(0xFF8D6E63)
    val DeveloperOptions = Color(0xFF90A4AE)
    val Updates = Color(0xFF26A69A)
    val About = Color(0xFF29B6F6)
    val DefaultLinks = Color(0xFF42A5F5)

    val AppleMusic = Color(0xFFFA2D48)
    val LastFm = Color(0xFFD51007)
    val ListenBrainz = Color(0xFF35B5AC)
    val CrossServiceImport = Color(0xFF5C6BC0)
}

@Composable
private fun SearchResultSwitch(
    key: androidx.datastore.preferences.core.Preferences.Key<Boolean>,
    defaultValue: Boolean,
) {
    val (checked, onCheckedChange) = rememberPreference(key, defaultValue)
    SpringySwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
fun buildSettingsGroups(
    navController: NavController,
    isAndroid12OrLater: Boolean,
    hasUpdate: Boolean,
    context: Context,
    accountImageUrl: String? = null,
    latestVersionName: String = "",
): List<SettingsGroup> {
    val account =
        SettingsItem(
            key = "account",
            icon = painterResource(R.drawable.ic_account),
            title = stringResource(R.string.account),
            subtitle = stringResource(R.string.settings_account_subtitle),
            accentColor = SettingsIconPalette.Account,
            iconUrl = accountImageUrl,
            keywords = listOf("account", "profile", "youtube", "sign in", "login", "logout", "token", "hidden", "playlist", "channels", "switch account"),
            onClick = { navController.navigate("settings/account") },
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_account_switcher), "account_switcher", listOf("account switcher", "switch account", "multiple accounts", "saved accounts", "account channels")),
                SettingsChild(stringResource(R.string.hidden_playlists), "hidden_playlists", listOf("hidden", "hidden playlists", "hide playlist", "hidden music", "private playlist")),
                SettingsChild(stringResource(R.string.settings_search_tap_to_show_tokens), "tap_to_show_tokens", listOf("token", "tokens", "show token", "po token", "innertube", "visitor data", "datasync", "credentials", "advanced login")),
                SettingsChild(stringResource(R.string.save_current_account), "save_current_account", listOf("save account", "remember account", "persist account")),
                SettingsChild(stringResource(R.string.settings_search_logout), "account_logout", listOf("logout", "log out", "sign out", "disconnect")),
            ),
        )
    val stats =
        SettingsItem(
            key = "stats",
            icon = painterResource(R.drawable.stats),
            title = stringResource(R.string.settings_stats_title),
            subtitle = stringResource(R.string.settings_stats_subtitle),
            accentColor = SettingsIconPalette.Stats,
            keywords = listOf("stats", "statistics", "listening", "history", "top", "most played", "time"),
            onClick = { navController.navigate("stats") },
        )
    val appearance =
        SettingsItem(
            key = "appearance",
            icon = painterResource(R.drawable.ic_palette),
            title = stringResource(R.string.appearance),
            subtitle = stringResource(R.string.settings_appearance_subtitle),
            accentColor = SettingsIconPalette.Appearance,
            keywords = listOf("appearance", "theme", "dark", "light", "color", "palette", "style", "design"),
            onClick = { navController.navigate("settings/appearance") },
            children = listOf(
                SettingsChild(stringResource(R.string.random_theme_on_startup), "random_theme_on_startup", listOf("random theme", "random color", "shuffle theme")) { SearchResultSwitch(RandomThemeOnStartupKey, false) },
                SettingsChild(stringResource(R.string.dark_theme), "dark_theme", listOf("dark", "dark theme", "night", "amoled")),
                SettingsChild(stringResource(R.string.color_palette), "color_palette", listOf("color palette", "accent color", "theme color", "color")),
                SettingsChild(stringResource(R.string.settings_search_color_source), "color_source", listOf("color source", "color", "dynamic color", "material you")),
                SettingsChild(stringResource(R.string.app_icon), "app_icon", listOf("icon", "app icon", "icon pack", "launcher icon")),
                SettingsChild(stringResource(R.string.settings_search_disable_blur), "disable_blur", listOf("blur", "disable blur", "no blur", "performance")) { SearchResultSwitch(DisableBlurKey, false) },
                SettingsChild(stringResource(R.string.blur_intensity), "blur_intensity", listOf("blur intensity", "blur amount", "blur level", "blur radius")) { SearchResultSwitch(BackdropEnabledKey, true) },
                SettingsChild(stringResource(R.string.album_backdrop), "backdrop_blur", listOf("backdrop", "backdrop blur", "background blur", "frosted")) { SearchResultSwitch(BackdropEnabledKey, true) },
                SettingsChild(stringResource(R.string.settings_search_font_preference), "font_preference", listOf("font", "font style", "typography")),
                SettingsChild(stringResource(R.string.settings_search_use_system_font), "use_system_font", listOf("system font", "default font", "roboto")) { SearchResultSwitch(UseSystemFontKey, false) },
                SettingsChild(stringResource(R.string.settings_search_thumbnail_corner_radius), "thumbnail_corner_radius", listOf("thumbnail corner", "corner radius", "rounded thumbnail", "thumbnail shape")),
                SettingsChild(stringResource(R.string.settings_search_crop_thumbnail_to_square), "crop_thumbnail_to_square", listOf("crop thumbnail", "square thumbnail", "thumbnail crop")) { SearchResultSwitch(CropThumbnailToSquareKey, false) },
                SettingsChild(stringResource(R.string.album_canvas_enabled), "album_canvas_enabled", listOf("album canvas", "playlist canvas", "artist canvas", "canvas in album", "canvas in playlist", "canvas in artist", "canvas page", "motion artwork", "animated cover", "album header video", "playlist header video", "artist header video")) { SearchResultSwitch(AlbumCanvasEnabledKey, true) },
                SettingsChild(stringResource(R.string.player_design_style), "player_design_style", listOf("player design", "player layout", "player style")),
                SettingsChild(stringResource(R.string.settings_search_show_lyrics_on_main_player_tiktok), "tiktok_main_lyrics", listOf("tiktok lyrics", "main player lyrics", "current line lyrics", "karaoke line", "tiktok player")) { SearchResultSwitch(TikTokMainLyricsEnabledKey, false) },
                SettingsChild(stringResource(R.string.player_background_style), "player_background_style", listOf("player background", "player bg", "background style")),
                SettingsChild(stringResource(R.string.lyrics_background_style), "lyrics_background_style", listOf("lyrics background", "lyrics bg")),
                SettingsChild(stringResource(R.string.mini_player_background_style), "mini_player_background_style", listOf("mini player", "mini player background")),
                SettingsChild(stringResource(R.string.settings_search_player_buttons_style), "player_buttons_style", listOf("player buttons", "button style", "controls style")),
                SettingsChild(stringResource(R.string.player_slider_style), "player_slider_style", listOf("player slider", "slider style", "progress bar")),
                SettingsChild(stringResource(R.string.settings_search_show_player_volume_bar), "show_player_volume_bar", listOf("volume bar", "player volume", "volume slider")) { SearchResultSwitch(ShowPlayerVolumeBarKey, true) },
                SettingsChild(stringResource(R.string.hide_player_thumbnail), "hide_player_thumbnail", listOf("hide thumbnail", "player thumbnail", "hide artwork")) { SearchResultSwitch(HidePlayerThumbnailKey, false) },
                SettingsChild(stringResource(R.string.settings_search_swipe_to_song), "swipe_to_song", listOf("swipe to song", "swipe next", "swipe track")) { SearchResultSwitch(SwipeToSongKey, true) },
                SettingsChild(stringResource(R.string.settings_search_swipe_sensitivity), "swipe_sensitivity", listOf("swipe", "gesture", "sensitivity")),
                SettingsChild(stringResource(R.string.disable_animations), "disable_animations", listOf("animation", "disable animations", "no animations", "performance")) { SearchResultSwitch(DisableAnimationsKey, false) },
                SettingsChild(stringResource(R.string.hide_status_bar), "hide_status_bar", listOf("status bar", "hide status", "immersive", "fullscreen", "hide bar")) { SearchResultSwitch(HideStatusBarKey, false) },
                SettingsChild(stringResource(R.string.force_high_refresh_rate), "force_high_refresh_rate", listOf("refresh rate", "high refresh", "120hz", "90hz", "smooth")) { SearchResultSwitch(ForceHighRefreshRateKey, false) },
                SettingsChild(stringResource(R.string.navigation_bar_frosted_blur), "frosted_nav_bar", listOf("frosted nav", "frosted navigation", "frosted blur")) { SearchResultSwitch(NavigationBarFrostedBlurKey, false) },
                SettingsChild(stringResource(R.string.liquid_glass_nav_bar), "liquid_glass_nav_bar", listOf("liquid glass", "glass nav", "glass navigation", "liquid nav")) { SearchResultSwitch(LiquidGlassNavBarEnabledKey, false) },
                SettingsChild(stringResource(R.string.liquid_glass_effects), "liquid_glass_effects", listOf("liquid glass", "glass effects", "liquid glass effects", "header glass", "mini player glass")) { SearchResultSwitch(LiquidGlassEnabledKey, true) },
                SettingsChild(stringResource(R.string.settings_search_liquid_glass_customisation), "liquid_glass_customisation", listOf("liquid glass tuning", "refraction", "chromatic aberration", "glass intensity", "blur radius", "vibrancy")),
                SettingsChild(stringResource(R.string.liquid_glass_chromatic_aberration), "glass_chromatic_aberration", listOf("chromatic aberration", "prismatic", "color fringing", "lens")) { SearchResultSwitch(LiquidGlassChromaticAberrationKey, true) },
                SettingsChild(stringResource(R.string.liquid_glass_depth_3d), "glass_depth_3d", listOf("3d depth", "depth effect", "spatial refraction", "thick glass")) { SearchResultSwitch(LiquidGlassDepth3DKey, true) },
                SettingsChild(stringResource(R.string.liquid_glass_backdrop_vibrancy), "glass_backdrop_vibrancy", listOf("vibrancy", "saturation", "color boost")) { SearchResultSwitch(LiquidGlassBackdropVibrancyKey, true) },
                SettingsChild(stringResource(R.string.liquid_glass_adaptive_luminance), "glass_adaptive_luminance", listOf("adaptive luminance", "brightness balance", "contrast balance")) { SearchResultSwitch(LiquidGlassAdaptiveLuminanceKey, true) },
                SettingsChild(stringResource(R.string.hide_navigation_bar_labels), "hide_navigation_bar_labels", listOf("hide labels", "navigation labels", "nav labels", "icons only")) { SearchResultSwitch(HideNavigationBarLabelsKey, false) },
                SettingsChild(stringResource(R.string.settings_search_navigation_bar_customization), "navigation_bar_settings", listOf("navigation bar", "nav bar dimensions", "nav bar opacity", "nav bar width", "nav bar height", "nav bar corner radius", "nav bar label spacing")),
                SettingsChild(stringResource(R.string.hide_scrollbar), "hide_scrollbar", listOf("scrollbar", "scroll bar", "hide scroll", "no scrollbar")) { SearchResultSwitch(HideScrollbarKey, false) },
                SettingsChild(stringResource(R.string.back_animation_style), "back_animation_style", listOf("back gesture", "predictive back", "back animation", "gesture animation")),
                SettingsChild(stringResource(R.string.default_open_tab), "default_open_tab", listOf("default tab", "home tab", "start page", "open tab")),
                SettingsChild(stringResource(R.string.show_home_category_chips), "show_home_category_chips", listOf("home chips", "category chips", "home category", "chips")) { SearchResultSwitch(ShowHomeCategoryChipsKey, true) },
                SettingsChild(stringResource(R.string.language_label), "app_language", listOf("language", "app language", "locale")),
                SettingsChild(stringResource(R.string.ui_scale), "ui_scale", listOf("ui scale", "scale", "zoom", "interface size", "display size", "bigger", "smaller")),
                SettingsChild(stringResource(R.string.custom_font), "custom_font", listOf("custom font", "font file", "typeface", "own font")),
                SettingsChild(stringResource(R.string.backdrop_blur_amount), "backdrop_blur_amount", listOf("backdrop blur amount", "backdrop intensity", "background blur amount")),
                SettingsChild(stringResource(R.string.customized_background), "customized_background", listOf("customized background", "custom background", "background image", "wallpaper")),
                SettingsChild(stringResource(R.string.tablet_mode), "tablet_mode", listOf("tablet mode", "tablet", "large screen", "landscape layout")) { SearchResultSwitch(TabletModeEnabledKey, false) },
                SettingsChild(stringResource(R.string.show_view_counts), "show_view_counts", listOf("view count", "views", "show views", "youtube views", "plays")) { SearchResultSwitch(ShowViewCountsKey, true) },
                SettingsChild(stringResource(R.string.minimal_home_mode), "minimal_home_mode", listOf("minimal mode", "minimal home", "simple home", "clean home")) { SearchResultSwitch(MinimalHomeModeKey, false) },
                SettingsChild(stringResource(R.string.liquid_glass_effects), "liquid_glass_effects", listOf("liquid glass", "glass effects", "header glass", "mini player glass")),
                SettingsChild(stringResource(R.string.theme_creator_title), "theme_creator", listOf("theme creator", "create theme", "custom theme", "make theme")),
                SettingsChild(stringResource(R.string.settings_search_palette_picker), "palette_picker", listOf("palette picker", "pick palette", "choose palette", "custom palette")),
                SettingsChild(stringResource(R.string.extras), "extras", listOf("extras", "appearance extras", "home cards", "hide cards", "more appearance")),
            ),
        )

    val appearanceExtras =
        SettingsItem(
            key = "appearance_extras",
            icon = painterResource(R.drawable.palette),
            title = stringResource(R.string.settings_search_appearance_extras),
            subtitle = stringResource(R.string.settings_search_home_and_library_card_visibility),
            accentColor = SettingsIconPalette.AppearanceExtras,
            keywords = listOf("extras", "appearance extras", "home cards", "hide cards", "library cards", "quick picks cards"),
            onClick = { navController.navigate("settings/appearance/extras") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.show_home_category_chips), "show_home_category_chips", listOf("home chips", "category chips", "home category", "chips")) { SearchResultSwitch(ShowHomeCategoryChipsKey, true) },
                SettingsChild(stringResource(R.string.show_tags_in_library), "show_tags_in_library", listOf("tags", "library tags", "show tags")) { SearchResultSwitch(ShowTagsInLibraryKey, true) },
                SettingsChild(stringResource(R.string.hide_liked_songs_card), "hide_liked_songs_card", listOf("hide liked songs", "liked songs card", "favourites card", "hide card")) { SearchResultSwitch(HideLikedSongsCardKey, false) },
                SettingsChild(stringResource(R.string.hide_offline_card), "hide_offline_card", listOf("hide offline", "offline card", "downloaded card", "hide card")) { SearchResultSwitch(HideOfflineCardKey, false) },
                SettingsChild(stringResource(R.string.hide_cached_card), "hide_cached_card", listOf("hide cached", "cached card", "cache card", "hide card")) { SearchResultSwitch(HideCachedCardKey, false) },
                SettingsChild(stringResource(R.string.hide_local_files_card), "hide_local_files_card", listOf("hide local files", "local files card", "local card", "hide card")) { SearchResultSwitch(HideLocalFilesCardKey, false) },
                SettingsChild(stringResource(R.string.hide_top50_card), "hide_top50_card", listOf("hide top 50", "top 50 card", "my top 50", "hide card")) { SearchResultSwitch(HideTop50CardKey, false) },
            ),
        )

    val aodCustomization =
        SettingsItem(
            key = "aod",
            icon = painterResource(R.drawable.palette),
            title = stringResource(R.string.aod_customize_title),
            subtitle = stringResource(R.string.settings_search_always_on_display_layout_and_style),
            accentColor = SettingsIconPalette.Aod,
            keywords = listOf("aod", "always on display", "always-on display", "lockscreen", "screensaver", "idle screen", "ambient display"),
            onClick = { navController.navigate("settings/appearance/aod_customized") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.aod_customize_show_thumbnail), "aod_customize_show_thumbnail", listOf("aod thumbnail", "always on display artwork", "aod cover", "aod show thumbnail")) { SearchResultSwitch(AodShowThumbnailKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_show_artist), "aod_customize_show_artist", listOf("aod artist", "always on display artist", "aod show artist")) { SearchResultSwitch(AodShowArtistKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_show_album), "aod_customize_show_album", listOf("aod album", "always on display album", "aod show album")) { SearchResultSwitch(AodShowAlbumKey, false) },
                SettingsChild(stringResource(R.string.aod_customize_show_progress), "aod_customize_show_progress", listOf("aod progress", "aod progress bar", "always on display progress")) { SearchResultSwitch(AodShowProgressKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_show_time_labels), "aod_customize_show_time_labels", listOf("aod time", "aod timestamps", "aod time labels", "always on display time")) { SearchResultSwitch(AodShowTimeLabelsKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_show_controls), "aod_customize_show_controls", listOf("aod controls", "aod buttons", "always on display controls")) { SearchResultSwitch(AodShowControlsKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_show_exit_button), "aod_customize_show_exit_button", listOf("aod exit", "aod close button", "leave aod")) { SearchResultSwitch(AodShowExitButtonKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_show_lyrics), "aod_customize_show_lyrics", listOf("aod lyrics", "always on display lyrics", "aod show lyrics")) { SearchResultSwitch(AodShowLyricsKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_background_style), "aod_customize_background_style", listOf("aod background", "aod background style", "always on display background")),
                SettingsChild(stringResource(R.string.aod_customize_accent_style), "aod_customize_accent_style", listOf("aod accent", "aod accent style", "aod color")),
                SettingsChild(stringResource(R.string.aod_customize_content_position), "aod_customize_content_position", listOf("aod position", "aod content position", "aod layout")),
                SettingsChild(stringResource(R.string.aod_customize_text_alignment), "aod_customize_text_alignment", listOf("aod text alignment", "aod align", "aod centre", "aod center")),
                SettingsChild(stringResource(R.string.aod_customize_slider_style), "aod_customize_slider_style", listOf("aod slider", "aod slider style", "aod progress style")),
                SettingsChild(stringResource(R.string.aod_customize_artwork_glow), "aod_customize_artwork_glow", listOf("aod glow", "artwork glow", "aod artwork glow", "ambient glow")) { SearchResultSwitch(AodArtworkGlowKey, true) },
                SettingsChild(stringResource(R.string.aod_customize_control_style), "aod_customize_control_style", listOf("aod control style", "aod button style")),
                SettingsChild(stringResource(R.string.aod_customize_auto_start_screen_off), "aod_customize_auto_start_screen_off", listOf("auto aod", "aod screen off", "automatic aod", "screen dim aod")) { SearchResultSwitch(AodAutoStartScreenOffKey, true) },
            ),
        )

    val navigationBar =
        SettingsItem(
            key = "navigation_bar",
            icon = painterResource(R.drawable.palette),
            title = stringResource(R.string.navigation_bar_settings_title),
            subtitle = stringResource(R.string.settings_search_navigation_bar_style_and_dimensions),
            accentColor = SettingsIconPalette.NavigationBar,
            keywords = listOf("navigation bar", "nav bar", "bottom bar", "tab bar", "navbar"),
            onClick = { navController.navigate("settings/appearance/navigation_bar") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.navigation_bar_frosted_blur), "navigation_bar_frosted_blur", listOf("frosted nav", "frosted navigation", "frosted blur")) { SearchResultSwitch(NavigationBarFrostedBlurKey, false) },
                SettingsChild(stringResource(R.string.settings_search_tint_frosted_navigation_bar), "navigation_bar_tint_frosted_blur", listOf("tint frosted", "tint nav bar", "frosted tint", "coloured nav bar")) { SearchResultSwitch(NavigationBarTintFrostedBlurKey, false) },
                SettingsChild(stringResource(R.string.liquid_glass_nav_bar), "liquid_glass_nav_bar", listOf("liquid glass nav", "glass navigation", "liquid nav")) { SearchResultSwitch(LiquidGlassNavBarEnabledKey, false) },
                SettingsChild(stringResource(R.string.sukisu_liquid_glass_nav_bar), "sukisu_liquid_glass_nav_bar", listOf("sukisu nav", "sukisu liquid glass", "floating glass bar", "refraction nav")) { SearchResultSwitch(SukisuLiquidGlassNavBarKey, false) },
                SettingsChild(stringResource(R.string.hide_navigation_bar_labels), "hide_navigation_bar_labels", listOf("hide labels", "navigation labels", "nav labels", "icons only")) { SearchResultSwitch(HideNavigationBarLabelsKey, false) },
                SettingsChild(stringResource(R.string.settings_search_navigation_bar_dimensions), "navigation_bar_dimensions", listOf("nav bar height", "nav bar width", "nav bar opacity", "nav bar corner radius", "nav bar label spacing", "nav bar size")),
            ),
        )

    val playback =
        SettingsItem(
            key = "playback",
            icon = painterResource(R.drawable.music_note),
            title = stringResource(R.string.settings_playback_title),
            subtitle = stringResource(R.string.settings_playback_subtitle),
            accentColor = SettingsIconPalette.Playback,
            keywords = listOf("playback", "player", "audio", "quality", "equalizer", "eq", "volume", "crossfade", "gapless", "flac", "lossless", "hi-res", "sample rate", "bitrate", "video", "music video", "video playback", "pip", "picture in picture", "floating", "minimize"),
            onClick = { navController.navigate("settings/player") },
            children = listOf(
                SettingsChild(stringResource(R.string.low_data_mode_title), "low_data_mode", listOf("data", "data saver", "low quality", "data mode")) { SearchResultSwitch(LowDataModeKey, true) },
                SettingsChild(stringResource(R.string.enable_video_playback), "enable_video_playback", listOf("video", "music video", "mv", "video playback", "captions", "subtitles")) { SearchResultSwitch(EnableVideoPlaybackKey, true) },
                SettingsChild(stringResource(R.string.enable_pip_mode), "enable_pip_mode", listOf("pip", "picture in picture", "floating video", "minimize", "pop out", "overlay")) { SearchResultSwitch(EnablePipModeKey, false) },
                SettingsChild(stringResource(R.string.history_duration), "history_duration", listOf("history", "duration", "recent", "queue length")),
                SettingsChild(stringResource(R.string.audio_crossfade_title), "crossfade", listOf("crossfade", "fade", "transition", "mix", "blend")) { SearchResultSwitch(CrossfadeEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_crossfade_gapless), "crossfade_gapless", listOf("crossfade gapless", "gapless crossfade", "seamless crossfade")) { SearchResultSwitch(CrossfadeGaplessKey, true) },
                SettingsChild(stringResource(R.string.karaoke_mode), "karaoke_mode", listOf("karaoke", "vocals", "voice", "sing", "instrumental", "remove vocals")) { SearchResultSwitch(KaraokeModeKey, false) },
                SettingsChild(stringResource(R.string.karaoke_voice_level), "karaoke_voice", listOf("karaoke", "vocals", "voice level", "guide vocal")),
                SettingsChild(stringResource(R.string.karaoke_quality), "karaoke_quality", listOf("karaoke", "ai", "vocal remover", "separation", "stem")),
                SettingsChild(stringResource(R.string.skip_silence), "skip_silence", listOf("silence", "skip silence", "blank", "quiet")) { SearchResultSwitch(SkipSilenceKey, false) },
                SettingsChild(stringResource(R.string.audio_normalization), "audio_normalization", listOf("normalization", "loudness", "normalize", "volume level")) { SearchResultSwitch(AudioNormalizationKey, true) },
                SettingsChild(stringResource(R.string.replay_gain), "replay_gain", listOf("replaygain", "replay gain", "r128", "gain", "loudness correction", "track gain", "album gain")),
                SettingsChild(stringResource(R.string.audio_offload), "audio_offload", listOf("offload", "audio offload", "hardware decoder")) { SearchResultSwitch(AudioOffload, false) },
                SettingsChild(stringResource(R.string.settings_search_seek_seconds_add_up), "seek_seconds", listOf("seek", "skip", "forward", "rewind", "seconds")) { SearchResultSwitch(SeekExtraSeconds, false) },
                SettingsChild(stringResource(R.string.settings_search_pause_on_device_mute), "pause_mute", listOf("mute", "pause mute", "headphone", "silence detect")) { SearchResultSwitch(PauseOnDeviceMuteKey, false) },
                SettingsChild(stringResource(R.string.settings_search_device_mute_recovery_volume), "device_mute_recovery_volume", listOf("recovery volume", "mute recovery", "volume restore")),
                SettingsChild(stringResource(R.string.settings_search_auto_start_on_bluetooth), "bluetooth_auto_start", listOf("bluetooth", "auto start", "auto play", "connect")) { SearchResultSwitch(AutoStartOnBluetoothKey, false) },
                SettingsChild(stringResource(R.string.archivetune_canvas), "archive_tune_canvas", listOf("canvas", "animated artwork", "motion artwork", "live artwork")) { SearchResultSwitch(ArchiveTuneCanvasKey, false) },
                SettingsChild(stringResource(R.string.spotify_canvas), "spotify_canvas", listOf("spotify", "canvas", "spotify canvas", "looping video", "music video", "video artwork")) { SearchResultSwitch(SpotifyCanvasKey, false) },
                SettingsChild(stringResource(R.string.canvas_resolvers), "canvas_resolvers", listOf("canvas resolver", "canvas resolvers", "canvas endpoint", "canvas fallback", "spotify canvas resolver")),
                SettingsChild(stringResource(R.string.procedural_artwork_group_title), "procedural_artwork", listOf("animate album art", "fluid artwork", "kawarp", "square tunnel", "procedural artwork", "artwork motion", "wave distortion")) { SearchResultSwitch(ProceduralArtworkEnabledKey, false) },
                SettingsChild(stringResource(R.string.procedural_artwork_style), "procedural_artwork_style", listOf("motion style", "kawarp", "square tunnel", "corridor", "fluid wave")),
                SettingsChild(stringResource(R.string.canvas_audio_reactive_title), "canvas_audio_reactive", listOf("audio reactive", "bass", "beats", "music reactive", "experimental")) { SearchResultSwitch(CanvasAudioReactiveKey, false) },
                SettingsChild(stringResource(R.string.settings_search_tidal_artwork_fallback), "tidal_artwork_fallback", listOf("tidal artwork", "artwork fallback", "tidal cover", "hi-res artwork")) { SearchResultSwitch(TidalArtworkFallbackEnabledKey, false) },
                SettingsChild(stringResource(R.string.persistent_queue), "persistent_queue", listOf("queue", "persistent", "save queue", "resume")) { SearchResultSwitch(PersistentQueueKey, true) },
                SettingsChild(stringResource(R.string.play_song_keeps_queue), "play_song_keeps_queue", listOf("queue", "play song", "insert", "keep queue", "replace queue")) { SearchResultSwitch(PlaySongKeepsQueueKey, true) },
                SettingsChild(stringResource(R.string.settings_search_permanent_shuffle), "permanent_shuffle", listOf("shuffle", "random", "permanent")) { SearchResultSwitch(PermanentShuffleKey, false) },
                SettingsChild(stringResource(R.string.settings_search_auto_skip_on_error), "auto_skip_error", listOf("skip", "error", "auto skip", "failed")) { SearchResultSwitch(AutoSkipNextOnErrorKey, false) },
                SettingsChild(stringResource(R.string.stop_music_on_task_clear), "stop_task_clear", listOf("stop", "task clear", "background", "close app")) { SearchResultSwitch(StopMusicOnTaskClearKey, false) },
                SettingsChild(stringResource(R.string.settings_search_wakelock), "wakelock", listOf("wakelock", "wake lock", "keep awake", "cpu")) { SearchResultSwitch(WakelockKey, false) },
                SettingsChild(stringResource(R.string.settings_search_artist_separators), "artist_separators", listOf("artist", "separator", "split", "featuring")),
                SettingsChild(stringResource(R.string.settings_search_manage_playlist_tags), "manage_playlist_tags", listOf("playlist tags", "tag management", "organize playlists")),
                SettingsChild(stringResource(R.string.artwork_priority), "artwork_priority", listOf("artwork priority", "artwork order", "cover priority", "artwork provider order", "artwork source order")),
                SettingsChild(stringResource(R.string.preferred_sources), "preferred_sources", listOf("preferred sources", "source priority", "source order", "audio source order", "which source first")),
                SettingsChild(stringResource(R.string.auto_choose_playback_client), "auto_choose_playback_client", listOf("auto choose client", "playback client auto", "automatic client", "client selection")) { SearchResultSwitch(AutoChoosePlaybackClientKey, true) },
                SettingsChild(stringResource(R.string.player_stream_client), "player_stream_client", listOf("playback client", "stream client", "player client", "innertube client", "android vr", "ios client", "web client")),
                SettingsChild(stringResource(R.string.settings_search_skip_gapless_albums), "crossfade_gapless_title", listOf("skip gapless albums", "gapless album", "gapless")) { SearchResultSwitch(CrossfadeGaplessKey, true) },
                SettingsChild(stringResource(R.string.seek_seconds_addup), "seek_seconds_addup", listOf("progressive seek", "seek add up", "seek accumulate", "double tap seek")) { SearchResultSwitch(SeekExtraSeconds, false) },
                SettingsChild(stringResource(R.string.enable_swipe_thumbnail), "enable_swipe_thumbnail", listOf("swipe thumbnail", "swipe to change song", "swipe artwork", "swipe track")) { SearchResultSwitch(SwipeThumbnailKey, true) },
                SettingsChild(stringResource(R.string.swipe_sensitivity), "swipe_sensitivity", listOf("swipe sensitivity", "mini player swipe", "gesture sensitivity")),
                SettingsChild(stringResource(R.string.check_source), "check_source", listOf("check source", "source health", "test source", "source diagnostics", "verify source", "source status")),

                SettingsChild(stringResource(R.string.audiophile_settings_title), "audiophile", listOf("audiophile", "dsp", "engine", "tryptify", "lastwave", "float", "usb exclusive", "bit perfect", "dac", "autoeq")),
                SettingsChild(stringResource(R.string.dolby_ffmpeg_decoder), "dolby_ffmpeg_decoder", listOf("dolby", "ffmpeg", "ac-4", "ac4", "dts", "software decoder", "decoder extension")) { SearchResultSwitch(DolbyFfmpegDecoderKey, false) },
                SettingsChild(stringResource(R.string.bit_perfect_output), "bit_perfect_output", listOf("bit perfect", "bitperfect", "native output", "direct playback", "pcm24", "pcm32", "sample rate", "native rate")) { SearchResultSwitch(BitPerfectOutputKey, false) },
                SettingsChild(stringResource(R.string.bit_perfect_native_rate), "bit_perfect_native_rate", listOf("native sample rate", "source rate", "resampling", "rate matching")) { SearchResultSwitch(BitPerfectNativeRateKey, true) },
                SettingsChild(stringResource(R.string.float_dsp), "float_dsp", listOf("dsp", "float", "32-bit", "limiter", "dither", "lossless dsp", "bit perfect")) { SearchResultSwitch(FloatDspEnabledKey, false) },
                SettingsChild(stringResource(R.string.usb_exclusive_audio), "usb_exclusive_audio", listOf("usb", "exclusive", "dac", "bit perfect", "direct", "aaudio")) { SearchResultSwitch(UsbExclusiveAudioKey, false) },
                SettingsChild(stringResource(R.string.tryptify_audio_processing), "tryptify_audio_processing", listOf("tryptify", "dsp engine", "autoeq", "equalizer", "bit perfect", "usb dac", "libusb", "oxford", "mixing console")) { SearchResultSwitch(TryptifyAudioProcessingKey, false) },
                SettingsChild(stringResource(R.string.lastwave_audio_processing), "lastwave_audio_processing", listOf("lastwave", "lastwave-native", "dsp engine", "clarity", "studio master", "oboe", "soxr", "bit perfect", "usb dac", "graphic eq")) { SearchResultSwitch(LastwaveAudioProcessingKey, false) },
                SettingsChild(stringResource(R.string.spotify_catalog_source), "spotify_catalog_source", listOf("spotify catalog", "spotify metadata", "spotify source")),
                SettingsChild(stringResource(R.string.tidal_enable), "tidal_enable", listOf("tidal", "enable tidal", "tidal source", "lossless", "hifi")) { SearchResultSwitch(TidalEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_use_my_tidal_account_first), "tidal_account_first", listOf("tidal account first", "my tidal account", "prefer my account")) { SearchResultSwitch(TidalAccountFirstKey, true) },
                SettingsChild(stringResource(R.string.settings_search_tidal_audio_quality), "tidal_audio_quality", listOf("tidal quality", "tidal audio quality", "tidal hifi", "tidal max", "mqa")),
                SettingsChild(stringResource(R.string.tidal_manage_instances), "tidal_manage_instances", listOf("tidal instances", "tidal server", "tidal endpoint", "manage instances")),
                SettingsChild(stringResource(R.string.qobuz_enable), "qobuz_enable", listOf("qobuz", "enable qobuz", "qobuz source", "hi-res", "flac")) { SearchResultSwitch(QobuzEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_qobuz_audio_quality), "qobuz_audio_quality", listOf("qobuz quality", "qobuz audio quality", "hi-res", "flac", "cd quality", "24 bit")),
                SettingsChild(stringResource(R.string.qobuz_backup_enable), "qobuz_backup_enable", listOf("qobuz backup", "backup server", "qobuz backup server", "lossless backup", "fallback server", "kouzu")) { SearchResultSwitch(QobuzBackupEnabledKey, false) },
                SettingsChild(stringResource(R.string.qobuz_backup_endpoints), "qobuz_backup_endpoints", listOf("qobuz backup endpoints", "backup mirror", "backup url", "resolver endpoint", "mirror list", "kouzu")),
                SettingsChild(stringResource(R.string.qobuz_manage_instances), "qobuz_manage_instances", listOf("qobuz instances", "qobuz server", "qobuz endpoint", "manage instances")),
                SettingsChild(stringResource(R.string.deezer_enable), "deezer_enable", listOf("deezer", "enable deezer", "deezer source", "flac")) { SearchResultSwitch(DeezerEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_deezer_audio_quality), "deezer_audio_quality", listOf("deezer quality", "deezer audio quality", "deezer flac")),
                SettingsChild(stringResource(R.string.jiosaavn_enable), "jiosaavn_enable", listOf("jiosaavn", "jio saavn", "saavn", "enable jiosaavn", "indian music")) { SearchResultSwitch(JioSaavnEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_jiosaavn_audio_quality), "jiosaavn_audio_quality", listOf("jiosaavn quality", "saavn quality", "jiosaavn audio quality")),
                SettingsChild(stringResource(R.string.settings_search_enable_soundcloud_source), "soundcloud_enable", listOf("soundcloud", "enable soundcloud", "soundcloud source", "sc streaming")) { SearchResultSwitch(SoundCloudEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_soundcloud_audio_quality), "soundcloud_audio_quality", listOf("soundcloud quality", "soundcloud audio quality", "aac 160", "mp3 128")),
                SettingsChild(stringResource(R.string.soundcloud_auth_token_title), "soundcloud_auth_token", listOf("soundcloud token", "soundcloud oauth", "soundcloud login", "soundcloud cookie")),
                SettingsChild(stringResource(R.string.settings_search_enable_spotify_direct_streaming), "spotify_direct_enable", listOf("spotify direct", "direct spotify", "spotify streaming", "spotify servers")) { SearchResultSwitch(SpotifyDirectEnabledKey, false) },
                SettingsChild(stringResource(R.string.spotify_fill_gaps_title), "spotify_fill_gaps", listOf("spotify only", "spotify missing", "spotify catalog gaps", "missing from youtube music")) { SearchResultSwitch(SpotifyFillGapsKey, true) },
            ),
        )

    val jioSaavn =
        SettingsItem(
            key = "jiosaavn",
            icon = painterResource(R.drawable.provider_tidal),
            title = "JioSaavn",
            subtitle = stringResource(R.string.settings_search_jiosaavn_audio_source),
            accentColor = SettingsIconPalette.JioSaavn,
            keywords = listOf("jiosaavn", "jio saavn", "saavn", "indian music", "bollywood", "vivimusic"),
            onClick = { navController.navigate("settings/jiosaavn") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.jiosaavn_enable), "jiosaavn_enable", listOf("enable jiosaavn", "jiosaavn source", "turn on jiosaavn")) { SearchResultSwitch(JioSaavnEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_jiosaavn_audio_quality), "jiosaavn_audio_quality", listOf("jiosaavn quality", "saavn audio quality", "jiosaavn bitrate")),
                SettingsChild(stringResource(R.string.settings_search_jiosaavn_credit), "jiosaavn_credit", listOf("jiosaavn credit", "vivimusic", "jiosaavn about")),
            ),
        )

    val deezer =
        SettingsItem(
            key = "deezer",
            icon = painterResource(R.drawable.provider_tidal),
            title = "Deezer",
            subtitle = stringResource(R.string.settings_search_deezer_account_and_audio_source),
            accentColor = SettingsIconPalette.Deezer,
            keywords = listOf("deezer", "deezer account", "deezer login", "arl", "deezer premium", "flac"),
            onClick = { navController.navigate("settings/deezer") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.deezer_login), "deezer_login", listOf("deezer login", "deezer sign in", "connect deezer", "deezer arl")),
                SettingsChild(stringResource(R.string.deezer_sign_out), "deezer_sign_out", listOf("deezer logout", "deezer sign out", "disconnect deezer")),
                SettingsChild(stringResource(R.string.deezer_enable), "deezer_enable", listOf("enable deezer", "deezer source", "turn on deezer")) { SearchResultSwitch(DeezerEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_deezer_audio_quality), "deezer_audio_quality", listOf("deezer quality", "deezer audio quality", "deezer flac")),
            ),
        )
    val sources =
        SettingsItem(
            key = "sources",
            icon = painterResource(R.drawable.ic_music),
            title = stringResource(R.string.source_settings),
            subtitle = stringResource(R.string.source_settings_subtitle),
            accentColor = SettingsIconPalette.Sources,
            keywords = listOf("source", "music source", "youtube music", "spotify", "metadata source", "search source", "tidal", "qobuz", "provider", "streaming", "telegram", "telegram channel", "flac", "lossless", "private channel"),
            onClick = { navController.navigate("settings/sources") },

            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.download_source_youtube_music), "youtube_music", listOf("youtube", "youtube music", "yt music")),
                SettingsChild(stringResource(R.string.default_metadata_source), "default_metadata_source", listOf("metadata", "spotify", "catalog", "artwork")),
                SettingsChild(stringResource(R.string.default_search_source), "default_search_source", listOf("search", "spotify", "youtube", "provider")),
                SettingsChild(stringResource(R.string.download_source_qobuz), "qobuz", listOf("qobuz", "hires", "hi-res", "flac", "lossless", "cd quality")),
                SettingsChild(stringResource(R.string.download_source_tidal), "tidal", listOf("tidal", "lossless", "hifi", "master", "mq")),
            ),
        )
    val lyrics =
        SettingsItem(
            key = "lyrics",
            icon = painterResource(R.drawable.ic_lyrics),
            title = stringResource(R.string.lyrics),
            subtitle = stringResource(R.string.settings_lyrics_subtitle),
            accentColor = SettingsIconPalette.Lyrics,
            keywords = listOf("lyrics", "lyric", "subtitle", "text", "sing along", "lrc", "translation", "romanize", "karaoke"),
            onClick = { navController.navigate("settings/lyrics") },

            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_lyrics_provider), "lyrics_provider", listOf("lyrics provider", "source", "lrclib", "kugou", "netease", "musixmatch", "betterlyrics", "portato", "youlyplus", "unison")),

                SettingsChild(stringResource(R.string.settings_search_translate_lyrics), "translate_lyrics", listOf("translate", "translation", "lyrics translation")) { SearchResultSwitch(AutoTranslateLyricsKey, false) },
                SettingsChild(stringResource(R.string.enable_translator), "enable_translator", listOf("translator", "translation engine", "lyrics translator")) { SearchResultSwitch(EnableTranslatorKey, false) },
                SettingsChild(stringResource(R.string.settings_search_lyrics_font_size), "lyrics_font_size", listOf("font size", "lyrics size", "text size", "lyrics text size")),
                SettingsChild(stringResource(R.string.lyrics_line_spacing), "lyrics_line_spacing", listOf("line spacing", "lyrics spacing", "lyrics line gap", "lyrics padding")),
                SettingsChild(stringResource(R.string.settings_search_lyrics_line_blur), "lyrics_line_blur", listOf("lyrics blur", "line blur", "focus blur")) { SearchResultSwitch(LyricsLineBlurKey, false) },
                SettingsChild(stringResource(R.string.settings_search_lyrics_romanize_japanese), "lyrics_romanize_japanese", listOf("romanize", "japanese", "romaji", "furigana")) { SearchResultSwitch(LyricsRomanizeJapaneseKey, false) },
                SettingsChild(stringResource(R.string.settings_search_lyrics_romanize_korean), "lyrics_romanize_korean", listOf("romanize", "korean", "romanization")) { SearchResultSwitch(LyricsRomanizeKoreanKey, true) },
                SettingsChild(stringResource(R.string.settings_search_lyrics_romanize_chinese), "lyrics_romanize_chinese", listOf("romanize", "chinese", "pinyin")) { SearchResultSwitch(LyricsRomanizeChineseKey, true) },
                SettingsChild(stringResource(R.string.settings_search_lyrics_romanize_hindi), "lyrics_romanize_hindi", listOf("romanize", "hindi", "devanagari")) { SearchResultSwitch(LyricsRomanizeHindiKey, true) },
                SettingsChild(stringResource(R.string.settings_search_lyrics_romanize_other_languages), "lyrics_romanize_other", listOf("romanize", "other languages", "arabic", "thai", "cyrillic")),
                SettingsChild(stringResource(R.string.settings_search_lyrics_click_to_seek), "lyrics_click", listOf("click lyrics", "tap lyrics", "seek lyrics")) { SearchResultSwitch(LyricsClickKey, true) },
                SettingsChild(stringResource(R.string.settings_search_lyrics_auto_scroll), "lyrics_scroll", listOf("scroll", "auto scroll", "lyrics scroll")) { SearchResultSwitch(LyricsScrollKey, true) },

                SettingsChild(stringResource(R.string.settings_search_show_lyrics_player_controls), "show_lyrics_player_controls", listOf("player controls", "lyrics controls")) { SearchResultSwitch(ShowLyricsPlayerControlsKey, true) },
                SettingsChild(stringResource(R.string.settings_search_auto_hide_lyrics_player_controls), "auto_hide_lyrics_player_controls", listOf("auto hide", "autohide", "hide controls", "controls fade")) { SearchResultSwitch(AutoHideLyricsPlayerControlsKey, true) },
                SettingsChild(stringResource(R.string.preload_queue_lyrics), "preload_queue_lyrics", listOf("preload", "preload lyrics", "queue lyrics", "preload count", "queue lyrics count", "preload amount", "preload size")),
                SettingsChild(stringResource(R.string.lyrics_background_style), "lyrics_background_style", listOf("lyrics background", "lyrics bg")),
                SettingsChild("BetterLyrics", "betterlyrics", listOf("betterlyrics", "better lyrics", "better lyrics provider")),
                SettingsChild("BetterLyrics Portato", "betterlyrics_portato", listOf("portato", "betterlyrics portato", "portato lyrics")),
                SettingsChild(stringResource(R.string.settings_search_youlyplus_lyrics), "youlyplus_lyrics", listOf("youlyplus", "youlyplus lyrics", "youly plus")),
                SettingsChild("LRCLIB", "lrclib", listOf("lrclib", "lrclib lyrics", "lrclib provider")),
                SettingsChild(stringResource(R.string.settings_search_kugou_lyrics), "kugou", listOf("kugou", "kugou lyrics", "kugou provider", "kugou music")),
                SettingsChild(stringResource(R.string.settings_search_unison_lyrics), "unison_lyrics", listOf("unison", "unison lyrics", "unison provider")),

                SettingsChild(stringResource(R.string.settings_search_first_lyrics_provider), "first_lyrics_provider", listOf("first lyrics", "lyrics priority", "primary lyrics provider", "lyrics order")),
                SettingsChild(stringResource(R.string.set_first_lyrics_provider), "set_first_lyrics_provider", listOf("preferred lyrics provider", "default lyrics provider", "lyrics priority")),
                SettingsChild(stringResource(R.string.prioritize_word_synced_lyrics), "prioritize_word_synced_lyrics", listOf("word synced", "word by word", "karaoke lyrics", "prioritize word synced")),
                SettingsChild(stringResource(R.string.providers), "providers", listOf("lyrics providers", "providers", "lyrics sources", "which lyrics provider")),
                SettingsChild(stringResource(R.string.romanization), "romanization", listOf("romanization", "romanisation", "romanize", "romaji", "transliteration")),
                SettingsChild(stringResource(R.string.language_packs), "language_packs", listOf("language pack", "language packs", "romanization data", "dictionary")),
                SettingsChild(stringResource(R.string.enable_musixmatch_experimental), "enable_musixmatch_experimental", listOf("musixmatch", "musixmatch experimental", "musixmatch lyrics")) { SearchResultSwitch(EnableMusixmatchExperimentalKey, false) },
                SettingsChild(stringResource(R.string.lyrics_text_size), "lyrics_text_size", listOf("lyrics text size", "lyrics font size", "lyrics size", "bigger lyrics")),
            ),
        )

    val lyricsProviders =
        SettingsItem(
            key = "lyrics_providers",
            icon = painterResource(R.drawable.lyrics),
            title = stringResource(R.string.settings_search_lyrics_providers),
            subtitle = stringResource(R.string.settings_search_enable_and_prioritise_lyrics_sources),
            accentColor = SettingsIconPalette.LyricsProviders,
            keywords = listOf("lyrics provider", "lyrics providers", "lyrics source", "lrclib", "kugou", "musixmatch", "betterlyrics", "youlyplus", "unison"),
            onClick = { navController.navigate("settings/lyrics/providers") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.prioritize_word_synced_lyrics), "prioritize_word_synced_lyrics", listOf("word synced", "word by word", "karaoke lyrics")),
                SettingsChild(stringResource(R.string.enable_betterlyrics), "enable_betterlyrics", listOf("betterlyrics", "better lyrics", "enable betterlyrics")),
                SettingsChild(stringResource(R.string.enable_betterlyrics_portato), "enable_betterlyrics_portato", listOf("portato", "betterlyrics portato", "portato lyrics")),
                SettingsChild(stringResource(R.string.enable_youlyplus_lyrics), "enable_youlyplus_lyrics", listOf("youlyplus", "youly plus", "youlyplus lyrics")),
                SettingsChild(stringResource(R.string.enable_lrclib), "enable_lrclib", listOf("lrclib", "lrc lib", "lrclib lyrics")),
                SettingsChild(stringResource(R.string.enable_kugou), "enable_kugou", listOf("kugou", "kugou lyrics", "chinese lyrics")),
                SettingsChild(stringResource(R.string.enable_unison_lyrics), "enable_unison_lyrics", listOf("unison", "unison lyrics")),

                SettingsChild(stringResource(R.string.enable_musixmatch_experimental), "enable_musixmatch_experimental", listOf("musixmatch", "musixmatch experimental")) { SearchResultSwitch(EnableMusixmatchExperimentalKey, false) },
                SettingsChild(stringResource(R.string.set_first_lyrics_provider), "set_first_lyrics_provider", listOf("preferred lyrics provider", "first lyrics provider", "lyrics priority")),
            ),
        )

    val lyricsRomanisation =
        SettingsItem(
            key = "lyrics_romanisation",
            icon = painterResource(R.drawable.translate),
            title = stringResource(R.string.settings_search_lyrics_romanization),
            subtitle = stringResource(R.string.settings_search_transliterate_non_latin_lyrics),
            accentColor = SettingsIconPalette.LyricsRomanisation,
            keywords = listOf("romanization", "romanisation", "romanize", "romaji", "pinyin", "transliteration", "furigana", "hangul"),
            onClick = { navController.navigate("settings/lyrics/romanisation") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.lyrics_romanize_japanese), "lyrics_romanize_japanese", listOf("romanize japanese", "romaji", "furigana", "japanese lyrics")) { SearchResultSwitch(LyricsRomanizeJapaneseKey, false) },
                SettingsChild(stringResource(R.string.lyrics_romanize_korean), "lyrics_romanize_korean", listOf("romanize korean", "hangul", "korean lyrics")) { SearchResultSwitch(LyricsRomanizeKoreanKey, true) },
                SettingsChild(stringResource(R.string.lyrics_romanize_chinese), "lyrics_romanize_chinese", listOf("romanize chinese", "pinyin", "chinese lyrics")) { SearchResultSwitch(LyricsRomanizeChineseKey, true) },
                SettingsChild(stringResource(R.string.lyrics_romanize_hindi), "lyrics_romanize_hindi", listOf("romanize hindi", "devanagari", "hindi lyrics")) { SearchResultSwitch(LyricsRomanizeHindiKey, true) },
                SettingsChild(stringResource(R.string.lyrics_romanize_other_languages), "lyrics_romanize_other_languages", listOf("romanize other", "arabic", "thai", "cyrillic", "other languages")),
            ),
        )
    val content =
        SettingsItem(
            key = "content",
            icon = painterResource(R.drawable.language),
            title = stringResource(R.string.content),
            subtitle = stringResource(R.string.settings_content_subtitle),
            accentColor = SettingsIconPalette.Content,
            keywords = listOf("content", "language", "locale", "country", "region", "app language", "explicit", "age restricted", "age", "mature", "video", "progressive", "quick picks"),
            onClick = { navController.navigate("settings/content") },
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_content_language), "content_language", listOf("language", "content language", "locale", "country")),
                SettingsChild(stringResource(R.string.settings_search_content_country), "content_country", listOf("country", "region", "content country")),
                SettingsChild(stringResource(R.string.settings_search_hide_explicit), "hide_explicit", listOf("explicit", "age", "mature", "age restricted", "clean")) { SearchResultSwitch(HideExplicitKey, false) },
                SettingsChild(stringResource(R.string.settings_search_show_music_videos_in_search), "hide_video", listOf("video", "hide video", "music video", "mv", "clip", "show videos")) { SearchResultSwitch(ShowVideosInSearchKey, false) },
                SettingsChild(stringResource(R.string.settings_search_enable_video), "enable_video", listOf("video", "music video", "mv", "enable video")),
                SettingsChild(stringResource(R.string.quick_picks), "quick_picks", listOf("quick picks", "quick mix", "smart mix", "recommendations")),
                SettingsChild(stringResource(R.string.allow_age_restricted), "allow_age_restricted", listOf("age restricted", "allow age restricted", "mature content", "18+", "restricted")) { SearchResultSwitch(AllowAgeRestrictedKey, false) },
                SettingsChild(stringResource(R.string.you_might_like_source), "you_might_like_source", listOf("recommendation source", "you might like", "playlist recommendation", "suggestions source")),
                SettingsChild(stringResource(R.string.ai_content_filter), "ai_content_filter", listOf("ai content filter", "ai filter", "ai generated", "aislist", "filter ai music")),
                SettingsChild(stringResource(R.string.ai_content_filter_hide), "ai_content_filter_hide", listOf("hide ai generated", "hide ai music", "ai content hide", "block ai")),
                SettingsChild(stringResource(R.string.ai_content_filter_moderate), "ai_content_filter_moderate", listOf("moderate confidence", "ai filter moderate", "ai channels")),
                SettingsChild(stringResource(R.string.ai_content_filter_update), "ai_content_filter_update", listOf("update channel lists", "refresh ai list", "aislist update")),
                SettingsChild(stringResource(R.string.ai_content_filter_source), "ai_content_filter_source", listOf("aislist", "about aislist", "ai list source")),
            ),
        )
    val languagePacks =
        SettingsItem(
            key = "language_packs",
            icon = painterResource(R.drawable.translate),
            title = stringResource(R.string.language_packs),
            subtitle = stringResource(R.string.settings_language_packs_subtitle),
            accentColor = SettingsIconPalette.LanguagePacks,
            keywords = listOf("language pack", "translation", "translate", "localization", "i18n"),
            onClick = { navController.navigate("settings/language_packs") },

            hidden = true,
        )
    val behavior =
        SettingsItem(
            key = "behavior",
            icon = painterResource(R.drawable.swipe),
            title = stringResource(R.string.settings_behavior_title),
            subtitle = stringResource(R.string.settings_behavior_subtitle),
            accentColor = SettingsIconPalette.Behavior,
            keywords = listOf("behavior", "privacy", "swipe", "gesture", "history", "cache", "data", "screenshot", "haptic", "vibrate"),
            onClick = { navController.navigate("settings/privacy") },
            children = listOf(
                SettingsChild(stringResource(R.string.pause_listen_history), "pause_listen_history", listOf("pause listen", "stop history", "private listening")) { SearchResultSwitch(PauseListenHistoryKey, false) },
                SettingsChild(stringResource(R.string.clear_listen_history), "clear_listen_history", listOf("clear history", "delete history", "reset history")),
                SettingsChild(stringResource(R.string.pause_search_history), "pause_search_history", listOf("pause search", "stop search history", "private search")) { SearchResultSwitch(PauseSearchHistoryKey, false) },
                SettingsChild(stringResource(R.string.clear_search_history), "clear_search_history", listOf("clear search", "delete search", "reset search")),
                SettingsChild(stringResource(R.string.settings_search_haptics), "haptics", listOf("haptic", "vibration", "haptic feedback", "vibrate")) { SearchResultSwitch(EnableHapticFeedbackKey, true) },
                SettingsChild(stringResource(R.string.disable_screenshot), "disable_screenshot", listOf("screenshot", "screen capture", "privacy", "no screenshot")) { SearchResultSwitch(DisableScreenshotKey, false) },
                SettingsChild(stringResource(R.string.show_tags_in_library), "show_tags_in_library", listOf("tags", "library tags", "show tags")) { SearchResultSwitch(ShowTagsInLibraryKey, true) },
                SettingsChild(stringResource(R.string.low_data_mode_title), "low_data_mode", listOf("low data", "data saver", "save data", "metered", "data mode")) { SearchResultSwitch(LowDataModeKey, true) },
                SettingsChild(stringResource(R.string.force_high_refresh_rate), "force_high_refresh_rate", listOf("refresh rate", "high refresh", "120hz", "90hz", "smooth")) { SearchResultSwitch(ForceHighRefreshRateKey, false) },
                SettingsChild(stringResource(R.string.overscroll_style), "overscroll_style", listOf("overscroll", "rubber band", "bounce", "stretch", "scroll physics")),
                SettingsChild(stringResource(R.string.overscroll_rubber_band_tension), "overscroll_rubber_band_tension", listOf("overscroll", "rubber band", "tension", "stretch distance")),
                SettingsChild(stringResource(R.string.overscroll_bounce_speed), "overscroll_bounce_speed", listOf("overscroll", "bounce", "settle", "spring", "bounce back")),
                SettingsChild(stringResource(R.string.settings_search_open_supported_links_by_default), "open_supported_links", listOf("open links", "supported links", "default links", "deep link", "default browser app")),
            ),
        )
    val musicAlarms =
        SettingsItem(
            key = "music_alarms",
            icon = painterResource(R.drawable.alarm),
            title = stringResource(R.string.music_alarms),
            subtitle = stringResource(R.string.music_alarms_settings_subtitle),
            accentColor = SettingsIconPalette.Alarms,
            keywords = listOf("alarm", "alarms", "wake up", "clock", "réveil", "réveils", "alarme", "horloge", "sonnerie", "ringtone"),
            onClick = { navController.navigate("alarms") },
            hidden = moe.rukamori.archivetune.ui.tv.LocalTvLayout.current,
        )
    val androidAuto =
        SettingsItem(
            key = "android_auto",
            icon = painterResource(R.drawable.directions_car),
            title = stringResource(R.string.android_auto),
            subtitle = stringResource(R.string.android_auto_settings_subtitle),
            accentColor = SettingsIconPalette.AndroidAuto,
            keywords = listOf("android auto", "androidauto", "car", "automotive", "driving", "aaosp", "vehicle", "head unit"),
            onClick = { navController.navigate("settings/android_auto") },
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_android_auto_online_recommendations), "android_auto_online_recommendations"),
                SettingsChild(stringResource(R.string.settings_search_android_auto_online_voice_search), "android_auto_online_voice_search"),
                SettingsChild(stringResource(R.string.settings_search_android_auto_device_songs), "android_auto_local_songs"),
                SettingsChild(stringResource(R.string.settings_search_android_auto_metered_playback), "android_auto_metered_playback"),
                SettingsChild(stringResource(R.string.settings_search_android_auto_metered_artwork), "android_auto_metered_artwork"),
                SettingsChild(stringResource(R.string.settings_search_android_auto_primary_action), "android_auto_primary_action"),
                SettingsChild(stringResource(R.string.settings_search_android_auto_secondary_action), "android_auto_secondary_action"),
            ),
        )
    val integration =
        SettingsItem(
            key = "integration",
            icon = painterResource(R.drawable.auto_awesome),
            title = stringResource(R.string.integration),
            subtitle = stringResource(R.string.settings_integration_subtitle),
            accentColor = SettingsIconPalette.Integration,
            keywords = listOf("integration", "lastfm", "last.fm", "libre.fm", "scrobble", "scrobbling", "discord", "listenbrainz", "spotify", "apple music"),
            onClick = { navController.navigate("settings/integration") },
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_last_fm_scrobbling), "lastfm_scrobbling", listOf("lastfm", "last.fm", "libre.fm", "scrobble", "scrobbling", "listens")) { SearchResultSwitch(EnableLastFMScrobblingKey, false) },
                SettingsChild(stringResource(R.string.settings_search_last_fm_account), "lastfm_account", listOf("lastfm account", "lastfm login", "lastfm session", "lastfm username")),
                SettingsChild(stringResource(R.string.settings_search_last_fm_options), "lastfm_options", listOf("lastfm options", "lastfm settings", "scrobble toggle", "now playing")),
                SettingsChild(stringResource(R.string.settings_search_last_fm_scrobbling_configuration), "lastfm_scrobbling_config", listOf("scrobble config", "scrobble configuration", "scrobble threshold", "scrobble percentage")),
                SettingsChild(stringResource(R.string.settings_search_discord_rich_presence), "discord_presence", listOf("discord", "rich presence", "rpc", "status", "now playing")) { SearchResultSwitch(EnableDiscordRPCKey, true) },
                SettingsChild(stringResource(R.string.settings_search_discord_account), "discord_account", listOf("discord account", "discord login", "discord token", "discord authorization")),
                SettingsChild(stringResource(R.string.settings_search_discord_options), "discord_options", listOf("discord options", "discord refresh", "refresh discord")),
                SettingsChild(stringResource(R.string.settings_search_discord_connection_settings), "discord_connection", listOf("discord connection", "activity status", "platform status", "discord platform")),
                SettingsChild(stringResource(R.string.settings_search_discord_activity_content), "discord_activity", listOf("discord activity", "activity name", "activity details", "activity state", "activity type", "discord show when paused")),
                SettingsChild(stringResource(R.string.settings_search_discord_image_options), "discord_images", listOf("discord image", "large image", "large text", "discord artwork", "discord cover")),
                SettingsChild("ListenBrainz", "listenbrainz", listOf("listenbrainz", "listen brainz", "scrobble")) { SearchResultSwitch(ListenBrainzEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_listenbrainz_token), "listenbrainz_token", listOf("listenbrainz token", "listenbrainz api key", "listenbrainz credential")),
                SettingsChild(stringResource(R.string.listen_together), "listen_together", listOf("listen together", "listen together settings", "room", "shared playback", "sync playback", "listen party", "group listening", "chat", "together")) { SearchResultSwitch(ListenTogetherSyncVolumeKey, false) },
                SettingsChild(stringResource(R.string.settings_search_listen_together_screen), "listen_together_screen", listOf("listen together screen", "create room", "join room", "room code", "share room", "invite friends")),
                SettingsChild(stringResource(R.string.home_source_spotify), "spotify", listOf("spotify", "spotify connect", "spotify playlists")) { SearchResultSwitch(ShowSpotifyPlaylistsKey, false) },
                SettingsChild(stringResource(R.string.download_source_tidal), "tidal", listOf("tidal", "hifi", "master", "mqa", "lossless", "flac")) { SearchResultSwitch(TidalEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_tidal_account), "tidal_account", listOf("tidal account", "tidal login", "tidal token", "tidal session")),
                SettingsChild(stringResource(R.string.settings_search_tidal_instances), "tidal_instances", listOf("tidal instance", "tidal server", "tidal url", "tidal endpoint")),
                SettingsChild(stringResource(R.string.download_source_qobuz), "qobuz", listOf("qobuz", "hires", "hi-res", "flac", "lossless", "cd quality")),
                SettingsChild(stringResource(R.string.settings_search_qobuz_account), "qobuz_account", listOf("qobuz account", "qobuz login", "qobuz email", "qobuz session")),
                SettingsChild(stringResource(R.string.settings_search_qobuz_tokens), "qobuz_tokens", listOf("qobuz token", "qobuz app secret", "qobuz credential")),
                SettingsChild(stringResource(R.string.qobuz_instances), "qobuz_instances", listOf("qobuz instance", "qobuz server", "qobuz url", "qobuz endpoint")),
                SettingsChild(stringResource(R.string.deezer_integration), "deezer", listOf("deezer", "deezer login", "deezer premium", "deezer account", "deezer session")),
                SettingsChild(stringResource(R.string.settings_search_apple_music_login), "applemusic", listOf("apple music", "applemusic", "itunes", "music kit", "apple login", "apple music login")),
                SettingsChild(stringResource(R.string.about_content_desc_telegram), "telegram", listOf("telegram", "telegram channel", "channel sync", "telegram music", "telegram bot")),
                SettingsChild(stringResource(R.string.telegram_login_title), "telegram_login", listOf("telegram login", "telegram session", "telegram account", "sign in telegram")),
                SettingsChild(stringResource(R.string.settings_search_telegram_browse_channels), "telegram_browse_channels", listOf("browse channels", "channels", "telegram channels", "music channels")),
                SettingsChild(stringResource(R.string.settings_search_telegram_lossless_only), "telegram_lossless_only", listOf("lossless", "flac", "lossless only", "high quality")) { SearchResultSwitch(TelegramLosslessOnlyKey, true) },
                SettingsChild(stringResource(R.string.settings_search_telegram_logout), "telegram_logout", listOf("logout", "log out", "sign out", "disconnect telegram")),
                SettingsChild(stringResource(R.string.cross_service_import_entry_title), "cross_service_import", listOf("import", "import playlist", "cross service", "youtube music import", "apple music import", "tidal import", "deezer import", "playlist url", "import url", "import from url", "playlist from url")),
                SettingsChild(stringResource(R.string.enable_scrobbling), "enable_scrobbling", listOf("enable scrobbling", "scrobble", "scrobbler", "lastfm scrobble")) { SearchResultSwitch(EnableLastFMScrobblingKey, false) },
                SettingsChild(stringResource(R.string.lastfm_now_playing), "lastfm_now_playing", listOf("now playing", "lastfm now playing", "scrobble now playing", "update now playing")),
                SettingsChild(stringResource(R.string.lastfm_prefer_yt_thumbnails), "lastfm_prefer_yt_thumbnails", listOf("prefer youtube thumbnails", "lastfm thumbnails", "scrobble artwork")),
                SettingsChild(stringResource(R.string.scrobble_min_track_duration), "scrobble_min_track_duration", listOf("minimum track duration", "scrobble minimum", "min duration", "scrobble threshold")),
                SettingsChild(stringResource(R.string.scrobble_delay_percent), "scrobble_delay_percent", listOf("scrobble delay percent", "scrobble percentage", "scrobble after percent")),
                SettingsChild(stringResource(R.string.scrobble_delay_minutes), "scrobble_delay_minutes", listOf("scrobble delay", "scrobble seconds", "scrobble delay minutes")),
                SettingsChild(stringResource(R.string.settings_search_connect_last_fm), "lastfm_connect_button", listOf("connect lastfm", "lastfm login", "lastfm sign in")),
                SettingsChild(stringResource(R.string.settings_search_connect_libre_fm), "lastfm_connect_librefm_button", listOf("librefm", "libre.fm", "connect librefm", "librefm login")),
                SettingsChild(stringResource(R.string.settings_search_connect_custom_gnu_fm_server), "lastfm_connect_custom_button", listOf("custom scrobble server", "gnu fm", "custom lastfm server", "self hosted scrobbler")),
                SettingsChild(stringResource(R.string.activity_status), "activity_status", listOf("discord activity status", "activity status", "online status")),
                SettingsChild(stringResource(R.string.platform_status), "platform_status", listOf("discord platform", "platform status", "desktop mobile status")),
                SettingsChild(stringResource(R.string.discord_activity_name), "discord_activity_name", listOf("discord activity name", "activity name", "rpc name")),
                SettingsChild(stringResource(R.string.discord_activity_details), "discord_activity_details", listOf("discord activity details", "activity details", "rpc details")),
                SettingsChild(stringResource(R.string.discord_activity_state), "discord_activity_state", listOf("discord activity state", "activity state", "rpc state")),
                SettingsChild(stringResource(R.string.discord_activity_type), "discord_activity_type", listOf("discord activity type", "activity type", "listening playing")),
                SettingsChild(stringResource(R.string.discord_show_when_paused), "discord_show_when_paused", listOf("show when paused", "discord paused", "rpc paused")),
                SettingsChild(stringResource(R.string.large_image), "large_image", listOf("discord large image", "large image", "rpc large image")),
                SettingsChild(stringResource(R.string.large_text), "large_text", listOf("discord large text", "large text", "rpc large text")),
                SettingsChild(stringResource(R.string.small_image), "small_image", listOf("discord small image", "small image", "rpc small image")),
                SettingsChild(stringResource(R.string.settings_search_discord_experimental_options), "discord_experimental", listOf("discord experimental", "discord buttons", "rpc buttons", "discord translator")),
                SettingsChild(stringResource(R.string.telegram_bots_title), "telegram_bots_title", listOf("telegram bots", "telegram bot", "bot token", "music bot")),
            ),
        )

    val discordExperimental =
        SettingsItem(
            key = "discord_experimental",
            icon = painterResource(R.drawable.auto_awesome),
            title = stringResource(R.string.settings_search_discord_experimental),
            subtitle = stringResource(R.string.settings_search_rich_presence_buttons_and_translation),
            accentColor = SettingsIconPalette.DiscordExperimental,
            keywords = listOf("discord experimental", "discord buttons", "rich presence buttons", "rpc buttons", "discord translator"),
            onClick = { navController.navigate("settings/discord/experimental") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.enable_translator), "enable_translator", listOf("discord translator", "enable translator", "translate presence")) { SearchResultSwitch(EnableTranslatorKey, false) },
                SettingsChild(stringResource(R.string.target_language), "target_language", listOf("target language", "translation language", "discord language")),
                SettingsChild(stringResource(R.string.settings_search_show_button_1), "discord_show_button_1", listOf("discord button", "show button", "rpc button 1")),
                SettingsChild(stringResource(R.string.discord_activity_button_1_url), "discord_activity_button_1_url", listOf("button 1 url", "discord button url", "rpc button link")),
                SettingsChild(stringResource(R.string.settings_search_show_button_2), "discord_show_button_2", listOf("discord button 2", "show second button", "rpc button 2")),
                SettingsChild(stringResource(R.string.discord_activity_button_2_url), "discord_activity_button_2_url", listOf("button 2 url", "discord second button url", "rpc button 2 link")),
            ),
        )

    val tidalDetail =
        SettingsItem(
            key = "tidal",
            icon = painterResource(R.drawable.provider_tidal),
            title = "Tidal",
            subtitle = stringResource(R.string.settings_search_tidal_account_and_instances),
            accentColor = SettingsIconPalette.Tidal,
            keywords = listOf("tidal", "tidal account", "tidal instances", "hifi", "mqa", "lossless", "flac", "tidal login"),
            onClick = { navController.navigate("settings/tidal") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_tidal_account), "tidal_account_connected", listOf("tidal account", "connected account", "tidal user")),
                SettingsChild(stringResource(R.string.tidal_login_web), "tidal_login_web", listOf("tidal login", "tidal sign in", "tidal web login", "connect tidal")),
                SettingsChild(stringResource(R.string.tidal_reconnect), "tidal_reconnect", listOf("reconnect tidal", "refresh tidal", "tidal reconnect")),
                SettingsChild(stringResource(R.string.tidal_disconnect), "tidal_disconnect", listOf("disconnect tidal", "tidal logout", "tidal sign out")),
                SettingsChild(stringResource(R.string.source_manage_instances), "source_manage_instances", listOf("manage instances", "tidal instances", "tidal servers")),
                SettingsChild(stringResource(R.string.qobuz_add_instance), "tidal_add_instance", listOf("add instance", "add tidal instance", "new tidal server")),
                SettingsChild(stringResource(R.string.source_bulk_add), "source_bulk_add", listOf("bulk add", "add many", "paste instances")),
                SettingsChild(stringResource(R.string.source_copy_online), "source_copy_online", listOf("copy online", "copy working instances", "share instances")),
                SettingsChild(stringResource(R.string.source_remove_dead), "source_remove_dead", listOf("remove dead", "remove dead instances", "clean instances")),
                SettingsChild(stringResource(R.string.source_remove_deprecated), "source_remove_deprecated", listOf("remove deprecated", "remove old instances")),
                SettingsChild(stringResource(R.string.qobuz_reset_instances), "tidal_reset_instances", listOf("clear instances", "reset instances", "delete all instances")),
            ),
        )

    val qobuzDetail =
        SettingsItem(
            key = "qobuz",
            icon = painterResource(R.drawable.provider_tidal),
            title = "Qobuz",
            subtitle = stringResource(R.string.settings_search_qobuz_account_tokens_and_instances),
            accentColor = SettingsIconPalette.Qobuz,
            keywords = listOf("qobuz", "qobuz account", "qobuz tokens", "qobuz instances", "hi-res", "flac", "cd quality", "24 bit", "qobuz login"),
            onClick = { navController.navigate("settings/qobuz") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.qobuz_enable), "qobuz_enable", listOf("enable qobuz", "qobuz source", "turn on qobuz")) { SearchResultSwitch(QobuzEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_qobuz_audio_quality), "qobuz_audio_quality", listOf("qobuz quality", "hi-res", "flac", "cd quality", "24 bit")),
                SettingsChild(stringResource(R.string.qobuz_login_web), "qobuz_login_web", listOf("qobuz login", "qobuz sign in", "qobuz web login", "connect qobuz")),
                SettingsChild(stringResource(R.string.qobuz_add_tokens), "qobuz_add_tokens", listOf("add qobuz tokens", "qobuz token", "app secret", "app id", "paste tokens")),
                SettingsChild(stringResource(R.string.qobuz_manage_accounts), "qobuz_manage_accounts", listOf("manage qobuz accounts", "qobuz accounts", "account pool")),
                SettingsChild(stringResource(R.string.qobuz_reset_tokens), "qobuz_reset_tokens", listOf("clear qobuz tokens", "reset tokens", "delete tokens")),
                SettingsChild(stringResource(R.string.source_manage_instances), "source_manage_instances", listOf("manage instances", "qobuz instances", "qobuz servers")),
                SettingsChild(stringResource(R.string.qobuz_add_instance), "qobuz_add_instance", listOf("add instance", "add qobuz instance", "new qobuz server")),
                SettingsChild(stringResource(R.string.source_bulk_add), "source_bulk_add", listOf("bulk add", "add many", "paste instances")),
                SettingsChild(stringResource(R.string.source_copy_online), "source_copy_online", listOf("copy online", "copy working instances")),
                SettingsChild(stringResource(R.string.source_remove_dead), "source_remove_dead", listOf("remove dead", "remove dead instances")),
                SettingsChild(stringResource(R.string.source_remove_deprecated), "source_remove_deprecated", listOf("remove deprecated", "remove old instances")),
                SettingsChild(stringResource(R.string.qobuz_reset_instances), "qobuz_reset_instances", listOf("clear instances", "reset instances", "delete all instances")),
            ),
        )

    val telegramDetail =
        SettingsItem(
            key = "telegram",
            icon = painterResource(R.drawable.ic_telegram),
            title = "Telegram",
            subtitle = stringResource(R.string.settings_search_telegram_account_and_channels),
            accentColor = SettingsIconPalette.Telegram,
            keywords = listOf("telegram", "telegram channel", "telegram login", "telegram music", "telegram bots", "channel sync"),
            onClick = { navController.navigate("settings/telegram") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_signed_in_as), "telegram_logged_in_as", listOf("telegram account", "signed in as", "telegram user")),
                SettingsChild(stringResource(R.string.telegram_login), "telegram_login", listOf("telegram login", "telegram sign in", "connect telegram", "phone code")),
                SettingsChild(stringResource(R.string.applemusic_disconnect), "telegram_logout", listOf("telegram logout", "telegram sign out", "disconnect telegram")),
                SettingsChild(stringResource(R.string.telegram_browse_channels), "telegram_browse_channels", listOf("browse channels", "telegram channels", "music channels", "add channel")),
                SettingsChild(stringResource(R.string.telegram_lossless_only), "telegram_lossless_only", listOf("lossless only", "telegram lossless", "flac only", "high quality only")) { SearchResultSwitch(TelegramLosslessOnlyKey, true) },
                SettingsChild(stringResource(R.string.telegram_bots_title), "telegram_bots_title", listOf("telegram bots", "bot token", "music bot")),
            ),
        )
    val plexDetail =
        SettingsItem(
            key = "plex",
            icon = painterResource(R.drawable.solar_server_linear),
            title = "Plex",
            subtitle = stringResource(R.string.plex_integration_description),
            accentColor = SettingsIconPalette.Plex,
            keywords = listOf("plex", "plex server", "media server", "home server", "serveur", "nas", "my music"),
            onClick = { navController.navigate("settings/plex") },
            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.plex_sign_in), "plex_sign_in", listOf("plex login", "plex sign in", "connect plex")),
                SettingsChild(stringResource(R.string.google_drive_sync_run_now), "plex_sync", listOf("plex sync", "refresh plex library")),
                SettingsChild(stringResource(R.string.plex_report_plays), "plex_report_plays", listOf("plex play count", "plex history", "scrobble plex")) { SearchResultSwitch(PlexReportPlaysKey, true) },
                SettingsChild(stringResource(R.string.plex_reduced_quality), "plex_reduced_quality", listOf("plex quality", "plex data saver", "plex mobile data", "transcode")),
                SettingsChild(stringResource(R.string.cast_disconnect), "plex_sign_out", listOf("plex logout", "disconnect plex")),
            ),
        )
    val aiIntegration =
        SettingsItem(
            key = "ai_integration",
            icon = painterResource(R.drawable.ai),
            title = stringResource(R.string.ai_integration),
            subtitle = stringResource(R.string.ai_integration_desc),
            accentColor = SettingsIconPalette.AiIntegration,
            keywords = listOf("ai", "artificial intelligence", "chatgpt", "openai", "gemini", "llm", "ai integration", "mix", "smart mix"),
            onClick = { navController.navigate("settings/ai_integration") },

            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.ai_provider), "ai_provider", listOf("ai provider", "provider", "openai", "gemini", "claude", "anthropic", "model provider")),
                SettingsChild(stringResource(R.string.ai_custom_endpoint), "ai_custom_endpoint", listOf("custom endpoint", "endpoint", "base url", "api url", "custom api")),
                SettingsChild(stringResource(R.string.settings_search_ai_api_key), "ai_api_key", listOf("api key", "key", "secret", "ai key", "token")),
                SettingsChild(stringResource(R.string.settings_search_ai_model), "ai_model", listOf("model", "ai model", "gpt", "gemini model", "claude model")),
                SettingsChild(stringResource(R.string.ai_test_api), "ai_test_api", listOf("test", "test api", "verify", "test connection", "ai test")),
                SettingsChild(stringResource(R.string.hide_ai_mix), "hide_ai_mix", listOf("hide ai", "ai mix", "smart mix", "hide mix")) { SearchResultSwitch(HideAiMixKey, false) },
                SettingsChild(stringResource(R.string.auto_translate_lyrics), "auto_translate_lyrics", listOf("automatic translation", "auto translate", "auto translate lyrics", "translate automatically")) { SearchResultSwitch(AutoTranslateLyricsKey, false) },
                SettingsChild(stringResource(R.string.auto_translate_excluded_languages), "auto_translate_excluded_languages", listOf("excluded languages", "skip translation", "do not translate", "translation exclusions")),
                SettingsChild(stringResource(R.string.target_language), "translate_language", listOf("target language", "translate to", "translation language")),
                SettingsChild(stringResource(R.string.deepl_api_key), "deepl_api_key", listOf("deepl", "deepl api key", "deepl key", "deepl token")),
                SettingsChild(stringResource(R.string.deepl_formality), "deepl_formality", listOf("deepl formality", "formality", "formal informal")),
                SettingsChild(stringResource(R.string.openrouter_api_key), "openrouter_api_key", listOf("openrouter", "openrouter api key", "openrouter key")),
                SettingsChild(stringResource(R.string.mistral_api_key), "mistral_api_key", listOf("mistral", "mistral api key", "mistral key")),
                SettingsChild(stringResource(R.string.ai_model), "ai_model", listOf("ai model", "model", "gpt", "gemini model", "claude model")),
            ),
        )
    val internet =
        SettingsItem(
            key = "internet",
            icon = painterResource(R.drawable.wifi_proxy),
            title = stringResource(R.string.internet),
            subtitle = stringResource(R.string.settings_internet_subtitle),
            accentColor = SettingsIconPalette.Internet,
            keywords = listOf("internet", "proxy", "vpn", "network", "wifi", "connection", "traffic", "tor", "dns", "dns over https", "region", "country", "spoof", "geobypass", "geo bypass"),
            onClick = { navController.navigate("settings/internet") },
            children = listOf(
                SettingsChild(stringResource(R.string.youtube_music_region), "yt_music_region", listOf("region", "country", "gl", "geo", "location", "spoof", "youtube region", "youtube music country", "geobypass", "geo bypass")),
                SettingsChild("Proxy", "proxy_settings", listOf("proxy", "http proxy", "socks", "vpn")) { SearchResultSwitch(ProxyEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_proxy_host), "proxy_host", listOf("proxy host", "proxy address", "proxy server")),
                SettingsChild(stringResource(R.string.proxy_port), "proxy_port", listOf("proxy port", "port", "proxy port number")),
                SettingsChild(stringResource(R.string.proxy_type), "proxy_type", listOf("proxy type", "socks5", "http proxy type", "proxy protocol")),
                SettingsChild(stringResource(R.string.settings_search_proxy_username), "proxy_username", listOf("proxy username", "proxy auth", "proxy credentials", "proxy login")),
                SettingsChild(stringResource(R.string.settings_search_proxy_password), "proxy_password", listOf("proxy password", "proxy auth", "proxy credentials", "proxy secret")),
                SettingsChild(stringResource(R.string.stream_bypass_proxy), "stream_bypass_proxy", listOf("bypass proxy", "stream proxy", "stream bypass", "skip proxy for streams")) { SearchResultSwitch(StreamBypassProxyKey, false) },
                SettingsChild(stringResource(R.string.test_proxy_connection), "test_proxy", listOf("test proxy", "verify proxy", "check proxy", "proxy test")),
                SettingsChild(stringResource(R.string.dns_over_https), "dns_over_https", listOf("dns", "dns over https", "doh", "encrypted dns", "secure dns")) { SearchResultSwitch(EnableDnsOverHttpsKey, false) },
                SettingsChild(stringResource(R.string.dns_provider), "dns_provider", listOf("dns provider", "dns server", "dns resolver", "dns service")),
                SettingsChild(stringResource(R.string.settings_search_dns_custom_url), "dns_custom_url", listOf("dns custom url", "custom dns", "dns endpoint", "dns url")),
                SettingsChild(stringResource(R.string.ip_rotation), "ip_rotation", listOf("ip rotation", "rotate ip", "ip pool", "ip cycling")),
                SettingsChild(stringResource(R.string.settings_search_enable_tor), "enable_tor", listOf("tor", "onion", "anonymous", "onion routing", "tor network")),
                SettingsChild(stringResource(R.string.settings_search_download_speed_limit), "download_speed_limit", listOf("speed", "limit", "throttle", "bandwidth", "download speed", "download limit", "speed cap")),
            ),
        )
    val poToken =
        SettingsItem(
            key = "po_token",
            icon = painterResource(R.drawable.token),
            title = stringResource(R.string.po_token_generation),
            subtitle = stringResource(R.string.settings_po_token_subtitle),
            accentColor = SettingsIconPalette.PoToken,
            keywords = listOf("po token", "potoken", "botguard", "youtube token", "playability"),
            onClick = { navController.navigate(PO_TOKEN_ROUTE) },

            hidden = true,
            children = listOf(
                SettingsChild(stringResource(R.string.web_client_po_token), "web_client_po_token", listOf("po token", "potoken", "web client po token", "botguard", "playability", "youtube token")),
            ),
        )

    val storage =
        SettingsItem(
            key = "storage",
            icon = painterResource(R.drawable.storage),
            title = stringResource(R.string.storage),
            subtitle = stringResource(R.string.settings_storage_subtitle),
            accentColor = SettingsIconPalette.Storage,
            keywords = listOf("storage", "download", "cache", "disk", "space", "memory", "path", "location", "export", "export songs", "local storage", "save songs"),
            onClick = { navController.navigate("settings/storage") },
            children = listOf(
                SettingsChild(stringResource(R.string.downloaded_songs), "downloaded_songs", listOf("downloaded", "offline songs", "saved songs")),
                SettingsChild(stringResource(R.string.settings_search_song_cache_size), "song_cache_size", listOf("cache size", "song cache", "memory", "download cache")),
                SettingsChild(stringResource(R.string.clear_song_cache), "clear_song_cache", listOf("clear song cache", "delete song cache", "wipe song cache")),
                SettingsChild(stringResource(R.string.settings_search_image_cache_size), "image_cache_size", listOf("image cache", "thumbnail cache", "artwork cache")),
                SettingsChild(stringResource(R.string.clear_image_cache), "clear_image_cache", listOf("clear image cache", "delete image cache", "wipe image cache")),
                SettingsChild(stringResource(R.string.canvas_cache), "canvas_cache", listOf("canvas cache", "motion artwork cache", "animated artwork storage")),
                SettingsChild(stringResource(R.string.clear_canvas_cache), "clear_canvas_cache", listOf("clear canvas cache", "delete canvas cache", "wipe canvas cache")),
                SettingsChild(stringResource(R.string.storage_folder), "storage_folder", listOf("storage path", "storage location", "storage directory")),
                SettingsChild(stringResource(R.string.settings_search_download_location), "download_location", listOf("download path", "location", "folder", "directory", "save to")),
                SettingsChild(stringResource(R.string.smart_trimmer), "smart_trimmer", listOf("smart trimmer", "trim cache", "auto clean cache")) { SearchResultSwitch(SmartTrimmerKey, false) },
                SettingsChild(stringResource(R.string.max_song_cache_size), "max_song_cache_size", listOf("max song cache", "song cache size", "cache limit", "cache size")),
                SettingsChild(stringResource(R.string.max_image_cache_size), "max_image_cache_size", listOf("max image cache", "image cache size", "thumbnail cache size")),
                SettingsChild(stringResource(R.string.settings_search_max_canvas_cache_size), "max_cache_size", listOf("max canvas cache", "canvas cache size", "motion artwork cache size")),
                SettingsChild(stringResource(R.string.clear_lyrics_cache), "clear_lyrics_cache", listOf("clear lyrics cache", "delete lyrics cache", "wipe lyrics cache")),
                SettingsChild(stringResource(R.string.storage_folder_pick), "storage_folder_pick", listOf("choose folder", "pick folder", "storage folder", "select directory")),
                SettingsChild(stringResource(R.string.settings_search_storage_used), "size_used", listOf("storage used", "space used", "size used", "disk usage")),
            ),
        )
    val downloads =
        SettingsItem(
            key = "downloads",
            icon = painterResource(R.drawable.download),
            title = stringResource(R.string.downloads),
            subtitle = stringResource(R.string.settings_downloads_subtitle),
            accentColor = SettingsIconPalette.Downloads,
            keywords = listOf("download", "downloader", "external downloader", "download source", "auto download", "export songs", "clear downloads", "offline"),
            onClick = { navController.navigate("settings/downloads") },
            children = listOf(
                SettingsChild(stringResource(R.string.clear_all_downloads), "clear_all_downloads", listOf("clear downloads", "delete downloads", "remove downloads")),
                SettingsChild(stringResource(R.string.settings_search_export_downloaded_songs), "export_downloaded_songs", listOf("export", "export songs", "save songs", "local storage", "file")),
                SettingsChild(stringResource(R.string.auto_download_on_like), "auto_download_like", listOf("auto download", "like", "download liked")) { SearchResultSwitch(AutoDownloadOnLikeKey, false) },
                SettingsChild(stringResource(R.string.settings_search_download_source), "download_source", listOf("download source", "qobuz download", "tidal download", "youtube music download")),
                SettingsChild(stringResource(R.string.external_downloader), "external_downloader", listOf("external downloader", "download app", "custom downloader")) { SearchResultSwitch(ExternalDownloaderEnabledKey, false) },
                SettingsChild(stringResource(R.string.settings_search_external_downloader_package), "external_downloader_package", listOf("downloader package", "downloader app name")),
            ),
        )
    val backupRestore =
        SettingsItem(
            key = "backup_restore",
            icon = painterResource(R.drawable.backup),
            title = stringResource(R.string.backup_restore),
            subtitle = stringResource(R.string.settings_backup_restore_subtitle),
            accentColor = SettingsIconPalette.BackupRestore,
            keywords = listOf("backup", "restore", "export", "import", "data", "save", "scheduled", "playlist", "csv", "m3u"),
            onClick = { navController.navigate("settings/backup_restore") },
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_scheduled_backup), "scheduled_backup", listOf("scheduled backup", "auto backup", "schedule", "automatic backup", "backup schedule", "periodic backup")),
                SettingsChild(stringResource(R.string.settings_search_scheduled_backup_frequency), "scheduled_backup_frequency", listOf("backup frequency", "schedule frequency", "backup interval")),
                SettingsChild(stringResource(R.string.settings_search_scheduled_backup_directory), "scheduled_backup_directory", listOf("backup directory", "backup folder", "backup location")),
                SettingsChild(stringResource(R.string.settings_search_scheduled_backup_overwrite), "scheduled_backup_overwrite", listOf("overwrite backup", "replace backup")),
                SettingsChild(stringResource(R.string.action_backup), "backup", listOf("backup", "save data", "export backup")),
                SettingsChild(stringResource(R.string.action_restore), "restore", listOf("restore", "import", "recover")),
                SettingsChild(stringResource(R.string.settings_search_import_online_m3u), "import_online", listOf("import online", "m3u", "playlist import")),
                SettingsChild(stringResource(R.string.settings_search_import_csv), "import_csv", listOf("import csv", "csv", "playlist csv")),
                SettingsChild(stringResource(R.string.scheduled_backup_enabled), "scheduled_backup_enabled", listOf("enable scheduled backup", "auto backup", "automatic backup", "periodic backup")),
                SettingsChild(stringResource(R.string.scheduled_backup_overwrite), "scheduled_backup_overwrite", listOf("overwrite backup", "replace backup", "overwrite existing")),
                SettingsChild(stringResource(R.string.google_drive_sync_enabled), "google_drive_sync_enabled", listOf("cloud sync", "google drive", "drive sync", "enable cloud sync", "gdrive", "backup to drive")),
                SettingsChild(stringResource(R.string.google_drive_sync_remote_folder), "google_drive_sync_remote_folder", listOf("drive folder", "google drive folder", "remote folder", "cloud folder")),
                SettingsChild(stringResource(R.string.settings_search_clear_drive_folder), "google_drive_sync_clear_folder", listOf("clear drive folder", "empty drive folder", "delete drive backups")),
                SettingsChild(stringResource(R.string.google_drive_sync_overwrite), "google_drive_sync_overwrite", listOf("overwrite drive backup", "replace drive backup", "drive overwrite")),
                SettingsChild(stringResource(R.string.settings_search_drive_sync_frequency), "google_drive_sync_frequency", listOf("drive sync frequency", "cloud sync frequency", "sync interval", "sync schedule")),
                SettingsChild(stringResource(R.string.google_drive_sync_run_now), "google_drive_sync_run_now", listOf("sync now", "run sync", "backup now", "upload now")),
            ),
        )
    val developerOptions =
        SettingsItem(
            key = "developer_options",
            icon = painterResource(R.drawable.experiment),
            title = stringResource(R.string.settings_developer_options_title),
            subtitle = stringResource(R.string.settings_developer_options_subtitle),
            accentColor = SettingsIconPalette.DeveloperOptions,
            keywords = listOf("developer", "debug", "experimental", "advanced", "logcat", "dev", "manual source", "changelog", "update"),
            onClick = { navController.navigate("settings/misc") },
            children = listOf(
                SettingsChild("Logcat", "logcat", listOf("logcat", "log", "debug log")),
                SettingsChild(stringResource(R.string.changelog), "changelog", listOf("changelog", "changes", "release notes", "what's new")),
                SettingsChild(stringResource(R.string.update_channel), "update_channel", listOf("update channel", "canary", "stable", "beta")),
                SettingsChild(stringResource(R.string.enable_update_notification), "enable_update_notification", listOf("update notification", "notify update", "update alert")),
                SettingsChild(stringResource(R.string.settings_search_manual_source_login), "manual_source_login", listOf("manual source login", "manual login", "dev source login")),
                SettingsChild(stringResource(R.string.settings_search_ytm_sync), "ytm_sync", listOf("ytm sync", "youtube music sync", "sync library")),
                SettingsChild(stringResource(R.string.settings_search_force_sync_on_account_switch), "force_sync_account_switch", listOf("force sync", "account switch sync", "sync on switch")),
                SettingsChild(stringResource(R.string.show_nerd_stats), "show_nerd_stats", listOf("nerd stats", "show nerd stats", "debug stats", "playback stats", "technical info")),
                SettingsChild(stringResource(R.string.display_codec_on_player), "display_codec_on_player", listOf("display codec", "show codec", "codec on player", "bitrate on player")),
                SettingsChild(stringResource(R.string.settings_search_show_discord_debug_ui), "show_discord_debug_ui", listOf("discord debug", "show debug ui", "discord debug ui")),
                SettingsChild(stringResource(R.string.debug_logs), "debug_logs", listOf("debug logs", "verbose logs", "diagnostic logs")),
            ),
        )
    val defaultLinks =
        if (isAndroid12OrLater) {
            SettingsItem(
                key = "default_links",
                icon = painterResource(R.drawable.link),
                title = stringResource(R.string.default_links),
                subtitle = stringResource(R.string.open_supported_links),
                accentColor = SettingsIconPalette.DefaultLinks,
                keywords = listOf("default links", "links", "urls", "deep link", "supported links"),
                onClick = {
                    try {
                        val intent =
                            Intent(
                                Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                                Uri.parse("package:${context.packageName}"),
                            ).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        when (e) {
                            is ActivityNotFoundException,
                            is SecurityException,
                            -> {
                                Toast
                                    .makeText(
                                        context,
                                        R.string.open_app_settings_error,
                                        Toast.LENGTH_LONG,
                                    ).show()
                            }

                            else -> {
                                Toast
                                    .makeText(
                                        context,
                                        R.string.open_app_settings_error,
                                        Toast.LENGTH_LONG,
                                    ).show()
                            }
                        }
                    }
                },

                hidden = true,
            )
        } else {
            null
        }
    val updates =
        if (BuildConfig.UPDATER_AVAILABLE) {
            SettingsItem(
                key = "updates",
                icon = painterResource(R.drawable.ic_refresh),
                title = stringResource(R.string.updates),
                keywords = listOf("update", "upgrade", "version", "new version", "release", "canary", "stable"),
                subtitle =
                    if (hasUpdate) {
                        stringResource(R.string.new_version_available)
                    } else {
                        stringResource(R.string.settings_updates_subtitle)
                    },
                showUpdateIndicator = hasUpdate,
                accentColor = SettingsIconPalette.Updates,
                // With an update waiting, show the version it brings ("5.7 → 6.0"), not the installed one.
                badge =
                    if (hasUpdate && latestVersionName.isNotBlank()) {
                        "${BuildConfig.VERSION_NAME} → ${latestVersionName.removePrefix("v")}"
                    } else {
                        BuildConfig.VERSION_NAME
                    },
                onClick = { navController.navigate("settings/update") },
            )
        } else {
            null
        }
    val about =
        SettingsItem(
            key = "about",
            icon = painterResource(R.drawable.ic_about),
            title = stringResource(R.string.about),
            subtitle = stringResource(R.string.settings_about_subtitle),
            accentColor = SettingsIconPalette.About,
            keywords = listOf("about", "info", "version", "license", "credits", "contributors", "changelog"),
            onClick = { navController.navigate("settings/about") },
            children = listOf(
                SettingsChild(stringResource(R.string.settings_search_version), "about_version", listOf("version", "build")),
                SettingsChild(stringResource(R.string.changelog), "about_changelog", listOf("changelog", "changes", "release notes", "what's new")),
                SettingsChild(stringResource(R.string.about_license), "about_license", listOf("license", "gpl", "open source")),
            ),
        )

    // OpenMusix 2.x: one clear section per kind of setting, no section named like
    // one of its own rows (the old "Intégration" / "Stockage" doubles).
    return listOf(
        SettingsGroup(
            title = "",
            items = listOf(account, stats),
        ),
        SettingsGroup(
            title = stringResource(R.string.settings_section_personalization),
            items =
                listOf(
                    appearance,
                    appearanceExtras,
                    aodCustomization,
                    navigationBar,
                ),
        ),
        SettingsGroup(
            title = stringResource(R.string.settings_section_listening),
            items =
                listOf(
                    playback,
                    musicAlarms,
                    sources,
                    jioSaavn,
                    deezer,
                    lyrics,
                    lyricsProviders,
                    lyricsRomanisation,
                    languagePacks,
                    content,
                    behavior,
                ),
        ),
        SettingsGroup(
            title = stringResource(R.string.settings_section_connections),
            items =
                listOf(
                    integration,
                    androidAuto,
                    aiIntegration,
                    discordExperimental,
                    tidalDetail,
                    qobuzDetail,
                    telegramDetail,
                    plexDetail,
                    internet,
                    poToken,
                ),
        ),
        SettingsGroup(
            title = stringResource(R.string.settings_section_data),
            items = listOf(storage, downloads, backupRestore),
        ),
        SettingsGroup(
            title = stringResource(R.string.settings_section_app),
            items =
                buildList {
                    updates?.let(::add)
                    defaultLinks?.let(::add)
                    add(developerOptions)
                    add(about)
                },
        ),
    )
}
