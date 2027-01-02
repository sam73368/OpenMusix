/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.innertube.models.PlaylistItem
import moe.rukamori.archivetune.innertube.libraryAll
import moe.rukamori.archivetune.innertube.LIBRARY_PLAYLISTS_BROWSE_ID
import moe.rukamori.archivetune.shared.recommendation.RecommendationShelves
import moe.rukamori.archivetune.shared.recommendation.Recommendations
import moe.rukamori.archivetune.shared.download.LocalDownloads
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.padding
import moe.rukamori.archivetune.shared.settings.ContentPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.pages.HomePage
import moe.rukamori.archivetune.shared.account.AccountState
import moe.rukamori.archivetune.shared.account.LocalAccount
import moe.rukamori.archivetune.shared.library.LocalLibrary
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.podcast.playItem
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.stats.LocalStats
import moe.rukamori.archivetune.shared.stats.StatsPeriod
import moe.rukamori.archivetune.shared.stats.StatsStore
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.settings.LocalSettings
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.currentSongIdState
import kotlin.time.Clock

@Composable
fun HomeScreen(
    navigator: Navigator,
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    var reloadKey by remember { mutableIntStateOf(0) }
    var page by remember { mutableStateOf<HomePage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reloadKey) {
        error = null
        YouTube
            .home()
            .onSuccess { first ->
                // Load a couple of continuation pages so the feed is not just two shelves.
                var sections = first.sections
                var continuation = first.continuation
                repeat(3) {
                    val next = continuation?.let { YouTube.home(it).getOrNull() } ?: return@repeat
                    sections = sections + next.sections
                    continuation = next.continuation
                }
                page = first.copy(sections = sections, continuation = continuation)
            }.onFailure { error = it.message ?: it.toString() }
    }

    val settings by LocalSettings.current.settings.collectAsState()
    val minimal = settings.minimalHome
    val account by LocalAccount.current.state.collectAsState()
    val name = (account as? AccountState.SignedIn)?.info?.name?.substringBefore(' ')
    val libraryData by LocalLibrary.current.data.collectAsState()
    val pins = remember(libraryData.pins) { libraryData.pins.mapNotNull { it.toItem() } }
    val statsData by LocalStats.current.data.collectAsState()
    val currentId = player.currentSongIdState()
    var accountPlaylists by remember { mutableStateOf<List<YTItem>>(emptyList()) }
    LaunchedEffect(account, reloadKey) {
        accountPlaylists = if (account is AccountState.SignedIn) YouTube.libraryAll(LIBRARY_PLAYLISTS_BROWSE_ID).getOrNull().orEmpty().filterIsInstance<PlaylistItem>() else emptyList()
    }
    val recent = remember(libraryData.history) { libraryData.history.filterNot { it.id.isRadioMediaId() }.take(RECENT_COUNT).map { it.toSongItem() } }
    val keep = remember(statsData) { keepListening(StatsStore.summarize(statsData, StatsPeriod.MONTH, Clock.System.now().epochSeconds, 8)) }

    val downloaded by LocalDownloads.current.songs.collectAsState()
    var shelves by remember { mutableStateOf(RecommendationShelves()) }
    LaunchedEffect(settings.recommendations, settings.recommendationRecency, libraryData, statsData, currentId) {
        if (!settings.recommendations) return@LaunchedEffect
        shelves =
            withContext(Dispatchers.Default) {
                Recommendations.build(libraryData, statsData, downloaded, player.currentSong, settings.recommendationRecency)
            }
    }

    Box(Modifier.fillMaxSize()) {
        HomeAtmosphere()
        LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
            item(key = "top-bar") { HomeTopBar(navigator) }
            item(key = "welcome") { HomeWelcome(name) }
            if (recent.isNotEmpty()) item(key = "recent") { RecentShelf(recent, currentId) { player.playRadio(it) } }
            if (keep.isNotEmpty()) item(key = "keep") { HomeShelf("Continuez à écouter", keep, currentId) { navigator.open(it) } }
            if (settings.recommendations) {
                listOf("Recommandé pour vous" to shelves.forYou, "Découvrir de nouveaux titres" to shelves.discover, "Dans le même style" to shelves.similar)
                    .filter { it.second.isNotEmpty() }
                    .forEach { (title, songs) -> item(key = "rec-$title") { RecommendationShelf(title, songs, currentId, player) } }
                if (shelves.coldStart && shelves.forYou.isEmpty() && shelves.discover.isEmpty()) {
                    item(key = "rec-hint") {
                        Text(
                            "Écoutez et aimez quelques titres pour obtenir des recommandations personnalisées",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 26.dp),
                        )
                    }
                }
            }
            if (pins.isNotEmpty()) {
                item(key = "quick") { HomeShelf("Accès rapide", pins, currentId) { item -> if (!navigator.open(item)) player.playItem(item, pins) } }
            }
            if (!minimal && accountPlaylists.isNotEmpty()) {
                item(key = "account-playlists") { HomeShelf("Vos playlists YouTube", accountPlaylists, currentId) { navigator.open(it) } }
            }
            when {
                error != null -> item { ErrorBox(error!!, onRetry = { reloadKey++ }) }
                page == null -> item { LoadingBox() }
                else ->
                    itemsIndexed(if (minimal) page!!.sections.filter { it.title.contains("en direct", ignoreCase = true) } else page!!.sections, key = { index, _ -> "shelf-$index" }) { _, section ->
                        HomeShelf(section.title, ContentPreferences.allowed(section.items).distinctBy { it.id }.filterNot { it.id in libraryData.notRecommended }, currentId) { item ->
                            if (!navigator.open(item)) player.playItem(item, section.items)
                        }
                    }
            }
        }
    }
}

private const val RECENT_COUNT = 20
