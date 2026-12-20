/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.covers.CoverCandidate
import moe.rukamori.archivetune.shared.covers.CoverSearch
import moe.rukamori.archivetune.shared.covers.CoverStore
import moe.rukamori.archivetune.shared.platform.CoverImageCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator
import moe.rukamori.archivetune.shared.ui.Screen
import moe.rukamori.archivetune.shared.ui.ScreenHeader
import moe.rukamori.archivetune.shared.ui.Thumbnail
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun CoverPickerScreen(
    screen: Screen.CoverPicker,
    navigator: Navigator,
    platform: PlatformServices,
    contentPadding: PaddingValues,
) {
    val covers = CoverStore.shared
    var query by remember { mutableStateOf(screen.query) }
    var submitted by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<CoverCandidate>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<CoverCandidate?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val hasOverride = covers.hasOverride(screen.albumId)

    fun save(url: String) {
        covers.set(screen.albumId, url, screen.currentThumbnail)
        navigator.back()
    }

    LaunchedEffect(submitted) {
        if (query.isBlank()) return@LaunchedEffect
        searching = true
        message = null
        results =
            try {
                CoverSearch.search(query)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Throwable) {
                emptyList()
            }
        searching = false
        if (results.isNullOrEmpty()) message = "Aucune pochette trouvée. Essaie un autre titre, ou colle un lien d'image."
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(110.dp),
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 8.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ScreenHeader(title = "Changer la pochette", onBack = navigator::back)
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(screen.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Album, artiste ou lien d'image") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submitted++ }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { submitted++ }) { Text("Chercher") }
                    OutlinedButton(onClick = {
                        platform.pickCoverImage(
                            object : CoverImageCallback {
                                override fun onPicked(fileUrl: String?) {
                                    if (fileUrl != null) save(fileUrl)
                                }
                            },
                        )
                    }) { Text("Image de l'iPhone") }
                }
                if (hasOverride) {
                    OutlinedButton(onClick = {
                        covers.clear(screen.albumId)
                        navigator.back()
                    }) { Text("Remettre la pochette d'origine") }
                }
                Text(
                    "Apple Music, Deezer et MusicBrainz. Touche une image pour la voir, puis « Utiliser cette pochette ».",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val choice = selected
        if (choice != null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Thumbnail(choice.previewUrl, 260.dp, shape = RoundedCornerShape(16.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(listOfNotNull(choice.title, choice.artist).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    Text(choice.sourceLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(8.dp))
                    FilledTonalButton(onClick = { save(choice.url) }) { Text("Utiliser cette pochette") }
                }
            }
        }
        when {
            searching -> item(span = { GridItemSpan(maxLineSpan) }) { LoadingBox() }
            message != null -> item(span = { GridItemSpan(maxLineSpan) }) {
                Text(message!!, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
            else -> items(results.orEmpty(), key = { it.url }) { candidate ->
                Column(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .then(
                                if (selected == candidate) {
                                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
                                } else {
                                    Modifier
                                },
                            ).clickable { selected = candidate }
                            .padding(4.dp),
                ) {
                    Thumbnail(candidate.previewUrl, 104.dp, shape = RoundedCornerShape(10.dp))
                    Text(candidate.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(candidate.source, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
    }
}
