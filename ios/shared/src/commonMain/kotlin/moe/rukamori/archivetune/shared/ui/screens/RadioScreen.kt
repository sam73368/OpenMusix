/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.rukamori.archivetune.shared.player.PlayerController
import moe.rukamori.archivetune.shared.radio.DirectoryStation
import moe.rukamori.archivetune.shared.radio.LocalRadioFavorites
import moe.rukamori.archivetune.shared.radio.RadioArea
import moe.rukamori.archivetune.shared.radio.RadioDirectory
import moe.rukamori.archivetune.shared.radio.RadioFavorite
import moe.rukamori.archivetune.shared.radio.RadioRegion
import moe.rukamori.archivetune.shared.radio.RadioStations
import moe.rukamori.archivetune.shared.radio.toFavorite
import moe.rukamori.archivetune.shared.radio.toSongItem
import moe.rukamori.archivetune.shared.ui.AppIcons
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Thumbnail
import moe.rukamori.archivetune.shared.ui.currentSongIdState

private val RadioArea.label: String
    get() =
        when (this) {
            RadioArea.QUEBEC -> "Québec"
            RadioArea.CANADA -> "Canada"
            RadioArea.USA -> "États-Unis"
        }

@Composable
fun RadioScreen(
    player: PlayerController,
    contentPadding: PaddingValues,
) {
    val favoritesStore = LocalRadioFavorites.current
    val favorites by favoritesStore.favorites.collectAsState()
    val currentId = player.currentSongIdState()
    var area by rememberSaveable { mutableStateOf(RadioArea.QUEBEC) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<DirectoryStation>?>(null) }
    val expanded = remember { mutableStateMapOf<RadioRegion, Boolean>() }
    val directory = remember { mutableStateMapOf<RadioRegion, List<DirectoryStation>>() }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            searchResults = null
            return@LaunchedEffect
        }
        searchResults = null
        delay(400)
        searchResults = RadioDirectory.searchNorthAmerica(trimmed)
    }

    fun play(favorite: RadioFavorite) = player.playStation(favorite.toSongItem(), title = "Radio")

    LazyColumn(contentPadding = contentPadding) {
        item { ScreenHeader(title = "Radio", onBack = null) }
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Chercher une station") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (query.trim().length >= 2) {
            val results = searchResults
            when {
                results == null -> item { LoadingBox() }
                results.isEmpty() -> item { RadioNote("Aucune station trouvée.") }
                else ->
                    items(results, key = { "search-${it.uuid}" }) { station ->
                        val favorite = station.toFavorite()
                        StationRow(favorite, currentId == favorite.mediaId, favorites.any { it.mediaId == favorite.mediaId }, { play(favorite) }, { favoritesStore.toggle(favorite) })
                    }
            }
            return@LazyColumn
        }
        if (favorites.isNotEmpty()) {
            item { RegionHeader("Favoris", expanded = true, onClick = null) }
            items(favorites, key = { "fav-${it.mediaId}" }) { favorite ->
                StationRow(favorite, currentId == favorite.mediaId, true, { play(favorite) }, { favoritesStore.toggle(favorite) })
            }
        }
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
        RadioRegion.entries.filter { it.area == area }.forEach { region ->
            val curated = RadioStations.all.filter { it.region == region }
            val isOpen = expanded[region] ?: curated.isNotEmpty()
            item(key = "region-${region.name}") {
                RegionHeader(region.nameFr, expanded = isOpen, onClick = { expanded[region] = !isOpen })
            }
            if (isOpen) {
                regionContent(
                    region = region,
                    curated = curated.map { it.toFavorite() },
                    directory = directory,
                    currentId = currentId,
                    favorites = favorites,
                    onPlay = ::play,
                    onToggle = favoritesStore::toggle,
                )
            }
        }
    }

    RadioRegion.entries.filter { it.area == area && it.hasDirectory && expanded[it] == true && it !in directory }.forEach { region ->
        LaunchedEffect(region) {
            directory[region] = RadioDirectory.regionStations(region)
        }
    }
}

private fun LazyListScope.regionContent(
    region: RadioRegion,
    curated: List<RadioFavorite>,
    directory: Map<RadioRegion, List<DirectoryStation>>,
    currentId: String?,
    favorites: List<RadioFavorite>,
    onPlay: (RadioFavorite) -> Unit,
    onToggle: (RadioFavorite) -> Unit,
) {
    items(curated, key = { "${region.name}-${it.mediaId}" }) { station ->
        StationRow(station, currentId == station.mediaId, favorites.any { it.mediaId == station.mediaId }, { onPlay(station) }, { onToggle(station) })
    }
    if (region.hasDirectory) {
        val loaded = directory[region]
        if (loaded == null) {
            item(key = "${region.name}-loading") { LoadingBox() }
        } else {
            val known = curated.mapTo(HashSet()) { it.name.lowercase() }
            val extra = loaded.map { it.toFavorite() }.filter { known.add(it.name.lowercase()) }
            if (extra.isEmpty() && curated.isEmpty()) {
                item(key = "${region.name}-empty") { RadioNote("Aucune station trouvée dans l'annuaire.") }
            }
            items(extra, key = { "${region.name}-dir-${it.mediaId}" }) { station ->
                StationRow(station, currentId == station.mediaId, favorites.any { it.mediaId == station.mediaId }, { onPlay(station) }, { onToggle(station) })
            }
        }
    }
}

@Composable
private fun RegionHeader(
    title: String,
    expanded: Boolean,
    onClick: (() -> Unit)?,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (onClick != null) {
            Text(if (expanded) "Masquer" else "Afficher", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun StationRow(
    station: RadioFavorite,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(station.artwork, 48.dp, shape = RoundedCornerShape(10.dp))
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

@Composable
private fun RadioNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(24.dp),
    )
}
