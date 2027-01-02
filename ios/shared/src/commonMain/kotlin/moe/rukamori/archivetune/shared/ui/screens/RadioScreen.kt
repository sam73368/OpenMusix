/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.network.HttpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.radio.LocalRadioFavorites
import moe.rukamori.archivetune.shared.radio.RadioArea
import moe.rukamori.archivetune.shared.radio.RadioCatalog
import moe.rukamori.archivetune.shared.radio.RadioDirectory
import moe.rukamori.archivetune.shared.radio.RadioFavorite
import moe.rukamori.archivetune.shared.radio.RadioGenre
import moe.rukamori.archivetune.shared.radio.RadioLogoRules
import moe.rukamori.archivetune.shared.radio.RadioLogos
import moe.rukamori.archivetune.shared.radio.RadioRegion
import moe.rukamori.archivetune.shared.radio.RadioStations
import moe.rukamori.archivetune.shared.radio.toFavorite
import moe.rukamori.archivetune.shared.radio.toSongItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.currentSongIdState

private val RadioArea.label: String
    get() =
        when (this) {
            RadioArea.QUEBEC -> "Québec"
            RadioArea.CANADA -> "Canada"
            RadioArea.USA -> "États-Unis"
        }

private sealed interface StationList {
    data object Loading : StationList

    data object Failed : StationList

    data class Loaded(
        val stations: List<RadioFavorite>,
        val searching: Boolean = false,
    ) : StationList
}

@Composable
fun RadioScreen(
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val favoritesStore = LocalRadioFavorites.current
    val favorites by favoritesStore.favorites.collectAsState()
    val allRecents by favoritesStore.recents.collectAsState()
    val logoStore = RadioLogos.shared
    val logos by logoStore.known.collectAsState()
    val currentId = player.currentSongIdState()
    var area by rememberSaveable { mutableStateOf(RadioArea.QUEBEC) }
    var genre by rememberSaveable { mutableStateOf<RadioGenre?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var retry by remember { mutableStateOf(0) }
    var searchResults by remember { mutableStateOf<StationList>(StationList.Loading) }
    var genreResults by remember { mutableStateOf<StationList>(StationList.Loading) }
    val expanded = remember { mutableStateMapOf<RadioRegion, Boolean>() }
    val directory = remember { mutableStateMapOf<RadioRegion, List<RadioFavorite>>() }
    val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.mediaId } }
    val recents = remember(allRecents, favoriteIds) { allRecents.filterNot { it.mediaId in favoriteIds } }

    LaunchedEffect(Unit) { RadioDirectory.canadaIndex() }

    LaunchedEffect(query, retry) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@LaunchedEffect
        // What the phone already knows answers at every letter, the directory once typing pauses.
        val local = withContext(Dispatchers.Default) { RadioCatalog.rank(trimmed, RadioDirectory.canadaIndexIfReady()) }
        searchResults = if (local.isEmpty()) StationList.Loading else StationList.Loaded(local, searching = true)
        delay(350)
        val remote = RadioDirectory.searchCandidates(trimmed)
        val results = withContext(Dispatchers.Default) { RadioCatalog.rank(trimmed, RadioDirectory.canadaIndexIfReady() + remote.orEmpty()) }
        searchResults = if (remote == null && results.isEmpty()) StationList.Failed else StationList.Loaded(results)
    }

    LaunchedEffect(area, genre, retry) {
        val wanted = genre ?: return@LaunchedEffect
        genreResults = StationList.Loading
        genreResults = RadioCatalog.genre(area, wanted)?.let { StationList.Loaded(it) } ?: StationList.Failed
    }

    fun play(station: RadioFavorite) {
        val withLogo = station.copy(artwork = logos[station.mediaId] ?: station.artwork)
        favoritesStore.addRecent(withLogo)
        player.playStation(withLogo.toSongItem(), title = "Radio")
    }

    fun toggle(station: RadioFavorite) = favoritesStore.toggle(station.copy(artwork = logos[station.mediaId] ?: station.artwork))

    val row: @Composable (RadioFavorite) -> Unit = { station ->
        LaunchedEffect(station.mediaId) { logoStore.find(station) }
        StationRow(
            station = station,
            logo = logos[station.mediaId],
            isCurrent = currentId == station.mediaId,
            isFavorite = station.mediaId in favoriteIds,
            onClick = { play(station) },
            onToggleFavorite = { toggle(station) },
        )
    }

    val cards: @Composable (List<RadioFavorite>, Boolean) -> Unit = { stations, withHeart ->
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(stations, key = { it.mediaId }) { station ->
                LaunchedEffect(station.mediaId) { logoStore.find(station) }
                StationCard(
                    station = station,
                    logo = logos[station.mediaId],
                    isCurrent = currentId == station.mediaId,
                    onRemove = if (withHeart) ({ toggle(station) }) else null,
                    onClick = { play(station) },
                )
            }
        }
    }

    LazyColumn(contentPadding = contentPadding) {
        item { Spacer(Modifier.height(12.dp)) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Nom, fréquence, ville ou style") },
                leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                trailingIcon =
                    if (query.isNotEmpty()) {
                        { TextButton(onClick = { query = "" }) { Text("Effacer") } }
                    } else {
                        null
                    },
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (query.isNotBlank()) {
            stationList("search", searchResults, onRetry = { retry++ }, row = row)
            return@LazyColumn
        }
        if (favorites.isNotEmpty()) {
            item { RegionHeader("Favoris", expanded = true, onClick = null) }
            item(key = "favorites") { cards(favorites, true) }
        }
        if (recents.isNotEmpty()) {
            item { RegionHeader("Écoutées récemment", expanded = true, onClick = null) }
            item(key = "recents") { cards(recents, false) }
        }
        item { RegionHeader("Parcourir les stations", expanded = true, onClick = null) }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(RadioArea.entries) { entry ->
                    FilterChip(selected = area == entry, onClick = { area = entry }, label = { Text(entry.label) })
                }
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { FilterChip(selected = genre == null, onClick = { genre = null }, label = { Text("Tout") }) }
                items(RadioGenre.entries) { entry ->
                    FilterChip(selected = genre == entry, onClick = { genre = entry }, label = { Text(entry.nameFr) })
                }
            }
        }
        if (genre != null) {
            stationList("genre", genreResults, onRetry = { retry++ }, row = row)
            return@LazyColumn
        }
        RadioRegion.entries.filter { it.area == area }.forEach { region ->
            val curated = RadioStations.all.filter { it.region == region }.map { it.toFavorite() }
            val isOpen = expanded[region] == true
            item(key = "region-${region.name}") {
                RegionHeader(region.nameFr, expanded = isOpen, count = curated.size, onClick = { expanded[region] = !isOpen })
            }
            if (isOpen) {
                items(curated, key = { "${region.name}-${it.mediaId}" }) { row(it) }
                if (region.hasDirectory) {
                    val loaded = directory[region]
                    if (loaded == null) {
                        item(key = "${region.name}-loading") { LoadingBox() }
                    } else {
                        if (loaded.isEmpty() && curated.isEmpty()) {
                            item(key = "${region.name}-empty") { RadioNote("Aucune station trouvée dans l'annuaire.") }
                        }
                        items(loaded, key = { "${region.name}-dir-${it.mediaId}" }) { row(it) }
                    }
                }
            }
        }
    }

    RadioRegion.entries.filter { it.area == area && it.hasDirectory && expanded[it] == true && it !in directory }.forEach { region ->
        LaunchedEffect(region) {
            directory[region] = RadioCatalog.region(region)
        }
    }
}

private fun LazyListScope.stationList(
    prefix: String,
    state: StationList,
    onRetry: () -> Unit,
    row: @Composable (RadioFavorite) -> Unit,
) {
    when (state) {
        StationList.Loading -> item(key = "$prefix-loading") { LoadingBox() }
        StationList.Failed ->
            item(key = "$prefix-failed") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    RadioNote("Impossible de charger l'annuaire des stations.")
                    TextButton(onClick = onRetry) { Text("Réessayer") }
                }
            }
        is StationList.Loaded -> {
            if (state.stations.isEmpty() && !state.searching) {
                item(key = "$prefix-empty") { RadioNote("Aucune station trouvée.") }
            }
            items(state.stations, key = { "$prefix-${it.mediaId}" }) { row(it) }
            if (state.searching) item(key = "$prefix-more") { LoadingBox() }
        }
    }
}

@Composable
private fun RegionHeader(
    title: String,
    expanded: Boolean,
    onClick: (() -> Unit)?,
    count: Int = 0,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (count > 0) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (onClick != null) {
            Icon(
                AppIcons.ExpandMore,
                contentDescription = if (expanded) "Masquer" else "Afficher",
                modifier = Modifier.size(24.dp).rotate(if (expanded) 180f else 0f),
            )
        }
    }
}

@Composable
private fun StationRow(
    station: RadioFavorite,
    logo: String?,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StationArtwork(station, logo, 56.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                station.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            station.subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                if (isFavorite) AppIcons.Favorite else AppIcons.FavoriteBorder,
                contentDescription = if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                tint = if (isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private val CardSize = 116.dp

/** A station as a logo card, for the favorites and the recent stations. */
@Composable
private fun StationCard(
    station: RadioFavorite,
    logo: String?,
    isCurrent: Boolean,
    onRemove: (() -> Unit)?,
    onClick: () -> Unit,
) {
    Box(Modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)) {
        Column(Modifier.padding(4.dp).width(CardSize)) {
            StationArtwork(
                station = station,
                logo = logo,
                size = CardSize,
                modifier = if (isCurrent) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(CardSize / 4)) else Modifier,
            )
            Text(
                station.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
            )
            Text(
                station.subtitle.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(
                    AppIcons.Favorite,
                    contentDescription = "Retirer des favoris",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier =
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                            .padding(6.dp)
                            .size(16.dp),
                )
            }
        }
    }
}

/** The logo on white, or a colored tile with the frequency or initials until one is found. */
@Composable
private fun StationArtwork(
    station: RadioFavorite,
    logo: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    var loaded by remember(logo) { mutableStateOf(false) }
    val label = remember(station.name) { RadioLogoRules.initials(station.name) }
    val tile = remember(station.name) { Color.hsv(RadioLogoRules.hue(station.name), 0.55f, 0.5f) }
    Box(
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(size / 4))
                .background(if (loaded) Color.White else tile),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Text(
                label,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                fontSize = with(LocalDensity.current) { (size * (if (label.length > 4) 0.22f else 0.27f)).toSp() },
            )
        }
        if (logo != null) {
            AsyncImage(
                model = logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onState = { state ->
                    loaded = state is AsyncImagePainter.State.Success
                    // The address is dead, not the connection: look for another one next time.
                    if ((state as? AsyncImagePainter.State.Error)?.result?.throwable is HttpException) RadioLogos.shared.forget(station.mediaId)
                },
                modifier = Modifier.fillMaxSize().padding(size / 16),
            )
        }
    }
}

@Composable
private fun RadioNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(24.dp),
    )
}
