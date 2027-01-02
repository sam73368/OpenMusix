/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.shared.ui.Tab
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.shared.account.AccountState
import moe.rukamori.archivetune.shared.account.LocalAccount
import moe.rukamori.archivetune.shared.discord.DiscordStore
import moe.rukamori.archivetune.shared.catalog.NewReleaseContent
import moe.rukamori.archivetune.shared.catalog.SharedCatalog
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.plex.LocalPlex
import moe.rukamori.archivetune.shared.plex.PlexState
import moe.rukamori.archivetune.shared.scrobble.LocalScrobble
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsPeriod
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.ItemCard
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.OpenMusixCyan
import moe.rukamori.archivetune.shared.ui.OpenMusixPink
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.SectionTitle
import moe.rukamori.archivetune.shared.ui.SettingsPage
import moe.rukamori.archivetune.shared.ui.Thumbnail
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock

private val ConnectedGreen = Color(0xFF3EE6A0)
private val AccentAmber = Color(0xFFFFB547)
private val AccentViolet = Color(0xFFA98BFF)

@Composable
fun HomeTopBar(navigator: Navigator) {
    val account = LocalAccount.current
    val state by account.state.collectAsState()
    val info = (state as? AccountState.SignedIn)?.info
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer)
                    .clickable { navigator.push(Screen.Account) },
            contentAlignment = Alignment.Center,
        ) {
            val photo = info?.thumbnailUrl
            if (photo != null) {
                Thumbnail(photo, 36.dp, shape = CircleShape)
            } else {
                Icon(AppIcons.Account, contentDescription = "Mon compte", tint = scheme.onPrimaryContainer, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier
                .height(56.dp)
                .clip(CircleShape)
                .background(scheme.surfaceContainer.copy(alpha = 0.92f))
                .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShortcutIcon(AppIcons.NewReleases, "Nouveautés", ShortcutPink) { navigator.push(Screen.NewReleases) }
            ShortcutIcon(AppIcons.Group, "Écoute partagée", ShortcutCyan) { navigator.push(Screen.ListenTogether) }
            ShortcutIcon(AppIcons.Mic, "Reconnaissance musicale", ShortcutViolet) { navigator.push(Screen.MusicRecognition) }
            ShortcutIcon(AppIcons.Alarm, "Réveils musicaux", AccentAmber) { navigator.push(Screen.Alarms) }
            ShortcutIcon(AppIcons.Settings, "Paramètres", scheme.onSurface) { navigator.push(Screen.Settings) }
        }
    }
}

private val ShortcutPink = Color(0xFFFF4FA3)
private val ShortcutCyan = Color(0xFF2FD8FF)
private val ShortcutViolet = Color(0xFF8B6CFF)

@Composable
private fun ShortcutIcon(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
    }
}

private data class HubItem(
    val section: String,
    val label: String,
    val description: String,
    val icon: ImageVector,
    val accent: Color,
    val connected: Boolean? = null,
    val onClick: () -> Unit,
)

@Composable
fun AccountScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    val accountState by LocalAccount.current.state.collectAsState()
    val plexState by LocalPlex.current.state.collectAsState()
    val scrobble by LocalScrobble.current.settings.collectAsState()
    val info = (accountState as? AccountState.SignedIn)?.info
    val youTubeConnected = accountState is AccountState.SignedIn
    val plexServer = (plexState as? PlexState.Connected)?.server
    val discord = DiscordStore.shared
    val discordSettings = discord?.settings?.collectAsState()?.value
    val items =
        listOf(
            HubItem(
                "Comptes connectés",
                "YouTube Music",
                info?.name?.takeIf { youTubeConnected } ?: "Tes playlists, j'aime et recommandations",
                AppIcons.Play,
                OpenMusixPink,
                youTubeConnected,
            ) { navigator.push(Screen.SettingsSection(SettingsPage.ACCOUNT)) },
            HubItem(
                "Comptes connectés",
                "Plex",
                plexServer?.name ?: "Écoute la musique de ton serveur Plex",
                AppIcons.Library,
                AccentAmber,
                plexServer != null,
            ) { navigator.push(Screen.SettingsSection(SettingsPage.INTEGRATION)) },
            HubItem(
                "Comptes connectés",
                "Last.fm",
                scrobble.lastFmUser ?: "Enregistre ce que tu écoutes (scrobble)",
                AppIcons.History,
                AccentViolet,
                scrobble.lastFmUser != null,
            ) { navigator.push(if (scrobble.lastFmUser != null) Screen.LastFmDashboard else Screen.SettingsSection(SettingsPage.INTEGRATION)) },
            HubItem(
                "Comptes connectés",
                "ListenBrainz",
                scrobble.listenBrainzUser ?: "Enregistre tes écoutes sur ListenBrainz",
                AppIcons.History,
                OpenMusixCyan,
                scrobble.listenBrainzUser != null,
            ) { navigator.push(Screen.SettingsSection(SettingsPage.INTEGRATION)) },
            HubItem(
                "Comptes connectés",
                "Discord",
                discordSettings?.account?.displayName ?: "Montre à tes amis ce que tu écoutes",
                AppIcons.Group,
                AccentViolet,
                discordSettings?.account != null,
            ) { navigator.push(Screen.Discord) },
            HubItem(
                "Mon activité",
                "Mes statistiques",
                "Temps d'écoute, chansons et artistes les plus écoutés",
                AppIcons.BarChart,
                AccentAmber,
            ) { navigator.push(Screen.Stats) },
            HubItem(
                "Mon activité",
                "Sauvegarde et restauration",
                "Garder tes favoris et réglages dans un fichier, ou les récupérer",
                AppIcons.Download,
                AccentViolet,
            ) { navigator.push(Screen.Backup) },
        )

    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Mon compte", onBack = navigator::back) }
        item {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { navigator.push(Screen.SettingsSection(SettingsPage.ACCOUNT)) }
                        .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    val photo = info?.thumbnailUrl
                    if (photo != null) Thumbnail(photo, 56.dp, shape = CircleShape) else Icon(AppIcons.Person, contentDescription = null)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        info?.name ?: "Non connecté",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (youTubeConnected) "Gérer mon compte YouTube Music" else "Touche pour te connecter",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items.forEachIndexed { index, item ->
            if (index == 0 || items[index - 1].section != item.section) {
                item(key = "section-${item.section}") {
                    Text(
                        item.section,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                    )
                }
            }
            item(key = "hub-${item.label}") { HubRow(item) }
        }
    }
}

@Composable
private fun HubRow(item: HubItem) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = item.onClick)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(item.accent.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(item.icon, contentDescription = null, tint = item.accent, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                item.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        item.connected?.let { connected ->
            val color = if (connected) ConnectedGreen else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Box(Modifier.size(6.dp).background(color, CircleShape))
                Text(if (connected) "Connecté" else "Non connecté", style = MaterialTheme.typography.labelSmall, color = color)
            }
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun StatsScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(title = "Statistiques", onBack = navigator::back) {
                IconButton(onClick = navigator::goHome) { Icon(AppIcons.Home, contentDescription = "Accueil") }
                IconButton(onClick = { navigator.push(Screen.YearInMusic) }) { Icon(AppIcons.AutoAwesome, contentDescription = "Mon année en musique") }
            }
        }
        item { StatsContent(navigator, player) }
    }
}

@Composable
fun NewReleasesScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val library = LocalLibrary.current
    val stats = LocalStats.current
    var reload by remember { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf<String?>(null) }
    var content by remember { mutableStateOf(SharedCatalog.newReleases.cachedContent()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(reload) {
        error = null
        val data = library.data.value
        val top = StatsStore.summarize(stats.data.value, StatsPeriod.ALL, Clock.System.now().epochSeconds, 30).topArtists
        val followed =
            (
                data.artists.map { it.id to it.name } +
                    top.mapNotNull { artist -> artist.id?.let { it to artist.name } } +
                    data.albums.flatMap { album -> album.artists.mapNotNull { artist -> artist.id?.let { it to artist.name } } } +
                    data.likedSongs.flatMap { song -> song.artists.mapNotNull { artist -> artist.id?.let { it to artist.name } } }
            ).filter { it.first.startsWith("UC") }.distinctBy { it.first }
        try {
            content = SharedCatalog.newReleases.load(followed)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Throwable) {
            if (content == null) error = failure.message ?: "Impossible de charger les nouveautés."
        }
    }
    LazyColumn(contentPadding = contentPadding) {
        item {
            ScreenHeader(title = "", onBack = navigator::back) {
                IconButton(onClick = navigator::goHome) { Icon(AppIcons.Home, contentDescription = "Accueil") }
                IconButton(onClick = { navigator.selectTab(Tab.SEARCH) }) { Icon(AppIcons.Search, contentDescription = "Rechercher") }
            }
        }
        item { Text("Nouveautés", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
        val current = content
        when {
            current == null && error != null -> item { ErrorBox(error!!, onRetry = { reload++ }) }
            current == null -> item { LoadingBox() }
            current.isEmpty -> item {
                Text(
                    "Aucune nouveauté pour l'instant.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(32.dp),
                )
            }
            else -> {
                item(key = "total") {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ReleaseIcon(AppIcons.LibraryMusic)
                        Text("Nombre total de publications", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
                        Text((current.albums.size + current.singles.size + current.eps.size).toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
                item(key = "kinds") { LibraryPills(listOf(null to "Tous", "Albums" to "Albums", "Singles" to "Singles", "EP" to "EP"), kind) { kind = it } }
                releaseSections(current, kind, navigator)
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.releaseSections(
    content: NewReleaseContent,
    kind: String?,
    navigator: Navigator,
) {
    listOf("Albums" to content.albums, "Singles" to content.singles, "EP" to content.eps).forEach { (title, albums) ->
        if (albums.isEmpty() || (kind != null && kind != title)) return@forEach
        item(key = "t-$title") {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                ReleaseIcon(if (title == "Singles") AppIcons.MusicNote else AppIcons.Album)
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 12.dp))
                Text(
                    albums.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        item(key = "r-$title") { ReleaseRow(albums, navigator) }
    }
}

@Composable
private fun ReleaseIcon(icon: ImageVector) =
    Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    }

@Composable
private fun ReleaseRow(
    albums: List<AlbumItem>,
    navigator: Navigator,
) {
    LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
        items(albums, key = { it.id }) { album ->
            ItemCard(album, onClick = { navigator.open(album) })
        }
    }
}
