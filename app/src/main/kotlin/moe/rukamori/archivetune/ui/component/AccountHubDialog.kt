/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.constants.DiscordNameKey
import moe.rukamori.archivetune.constants.DiscordTokenKey
import moe.rukamori.archivetune.constants.DiscordUsernameKey
import moe.rukamori.archivetune.constants.InnerTubeCookieKey
import moe.rukamori.archivetune.constants.LastFMSessionKey
import moe.rukamori.archivetune.constants.LastFMUsernameKey
import moe.rukamori.archivetune.constants.PlexAccountTokenKey
import moe.rukamori.archivetune.constants.PlexServerNameKey
import moe.rukamori.archivetune.constants.PlexServerTokenKey
import moe.rukamori.archivetune.constants.SpotifyAccountNameKey
import moe.rukamori.archivetune.constants.SpotifySpDcKey
import moe.rukamori.archivetune.innertube.utils.hasYouTubeLoginCookie
import moe.rukamori.archivetune.ui.screens.HomeShortcutAccents
import moe.rukamori.archivetune.utils.rememberPreference

@Composable
fun AccountHubDialog(
    navController: NavController,
    accountName: String,
    accountImageUrl: String?,
    hasUnreadNews: Boolean,
    onDismiss: () -> Unit,
) {
    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    val (plexAccountToken) = rememberPreference(PlexAccountTokenKey, "")
    val (plexServerToken) = rememberPreference(PlexServerTokenKey, "")
    val (plexServerName) = rememberPreference(PlexServerNameKey, "")
    val (spotifySpDc) = rememberPreference(SpotifySpDcKey, "")
    val (spotifyAccountName) = rememberPreference(SpotifyAccountNameKey, "")
    val (lastFmSession) = rememberPreference(LastFMSessionKey, "")
    val (lastFmUsername) = rememberPreference(LastFMUsernameKey, "")
    val (discordToken) = rememberPreference(DiscordTokenKey, "")
    val (discordName) = rememberPreference(DiscordNameKey, "")
    val (discordUsername) = rememberPreference(DiscordUsernameKey, "")

    val youTubeConnected = remember(innerTubeCookie) { hasYouTubeLoginCookie(innerTubeCookie) }
    val plexConnected = plexServerToken.isNotBlank() || plexAccountToken.isNotBlank()
    val spotifyConnected = spotifySpDc.isNotBlank()
    val lastFmConnected = lastFmSession.isNotBlank()
    val discordConnected = discordToken.isNotBlank()

    val accountsSection = stringResource(R.string.account_hub_section_accounts)
    val activitySection = stringResource(R.string.account_hub_section_activity)
    val dataSection = stringResource(R.string.account_hub_section_data)

    fun go(route: String) {
        onDismiss()
        navController.navigate(route)
    }

    val items =
        listOf(
            ProfileMenuItem(
                icon = R.drawable.youtube_icon,
                label = stringResource(R.string.account_hub_youtube),
                description =
                    if (youTubeConnected && accountName.isNotBlank()) {
                        accountName
                    } else {
                        stringResource(R.string.account_hub_youtube_hint)
                    },
                accent = HomeShortcutAccents.Pink,
                section = accountsSection,
                connected = youTubeConnected,
                onClick = { go("settings/account") },
            ),
            ProfileMenuItem(
                icon = R.drawable.solar_server_linear,
                label = stringResource(R.string.account_hub_plex),
                description = plexServerName.takeIf { plexConnected && it.isNotBlank() }
                    ?: stringResource(R.string.account_hub_plex_hint),
                accent = HomeShortcutAccents.Amber,
                section = accountsSection,
                connected = plexConnected,
                onClick = { go("settings/plex") },
            ),
            ProfileMenuItem(
                icon = R.drawable.spotify_icon,
                label = stringResource(R.string.spotify),
                description = spotifyAccountName.takeIf { spotifyConnected && it.isNotBlank() }
                    ?: stringResource(R.string.account_hub_spotify_hint),
                accent = HomeShortcutAccents.Green,
                section = accountsSection,
                connected = spotifyConnected,
                onClick = { go("settings/sources") },
            ),
            ProfileMenuItem(
                icon = R.drawable.token,
                label = stringResource(R.string.account_hub_lastfm),
                description = lastFmUsername.takeIf { lastFmConnected && it.isNotBlank() }
                    ?: stringResource(R.string.account_hub_lastfm_hint),
                accent = HomeShortcutAccents.Violet,
                section = accountsSection,
                connected = lastFmConnected,
                onClick = { go("settings/lastfm") },
            ),
            ProfileMenuItem(
                icon = R.drawable.discord,
                label = stringResource(R.string.account_hub_discord),
                description = (discordName.ifBlank { discordUsername }).takeIf { discordConnected && it.isNotBlank() }
                    ?: stringResource(R.string.account_hub_discord_hint),
                accent = HomeShortcutAccents.Cyan,
                section = accountsSection,
                connected = discordConnected,
                onClick = { go("settings/discord") },
            ),
            ProfileMenuItem(
                icon = R.drawable.stats,
                label = stringResource(R.string.lastfm_dashboard),
                description = stringResource(R.string.home_shortcut_lastfm_subtitle),
                accent = HomeShortcutAccents.Amber,
                section = activitySection,
                onClick = { go("lastfm_dashboard") },
            ),
            ProfileMenuItem(
                icon = R.drawable.newspaper,
                label = stringResource(R.string.news),
                description = stringResource(R.string.home_shortcut_news_subtitle),
                accent = HomeShortcutAccents.Green,
                showBadge = hasUnreadNews,
                section = activitySection,
                onClick = { go("news") },
            ),
            ProfileMenuItem(
                icon = R.drawable.backup,
                label = stringResource(R.string.account_hub_backup),
                description = stringResource(R.string.account_hub_backup_hint),
                accent = HomeShortcutAccents.Cyan,
                section = dataSection,
                onClick = { go("settings/backup_restore") },
            ),
        )

    ProfileMenuDialog(
        accountName = accountName.ifBlank { stringResource(R.string.not_logged_in) },
        accountImageUrl = accountImageUrl.takeIf { youTubeConnected },
        headerSubtitle =
            stringResource(
                if (youTubeConnected) R.string.account_hub_manage else R.string.account_hub_sign_in,
            ),
        onHeaderClick = { go("settings/account") },
        items = items,
        onDismiss = onDismiss,
    )
}
