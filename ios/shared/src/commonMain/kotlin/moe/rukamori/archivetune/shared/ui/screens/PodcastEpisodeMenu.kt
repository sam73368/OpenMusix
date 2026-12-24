/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * What can be done with an episode: keep it for later, say it was heard, take
 * it off a list.
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.rukamori.archivetune.shared.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.shared.podcast.PodcastLibrary
import moe.rukamori.archivetune.shared.podcast.PodcastStore
import moe.rukamori.archivetune.shared.ui.AppIcons

/** The list the episode was picked in, which it can be taken off. */
internal enum class EpisodeList { RESUME, HISTORY, OTHER }

internal data class EpisodeChoice(
    val episode: PodcastEpisodeRef,
    val list: EpisodeList = EpisodeList.OTHER,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpisodeMenu(
    choice: EpisodeChoice,
    /** Null on the show's own page. */
    onOpenShow: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) { MenuLines(choice, onOpenShow, onDismiss) }
    }
}

@Composable
private fun MenuLines(
    choice: EpisodeChoice,
    onOpenShow: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val library = PodcastLibrary.shared
    val episode = choice.episode
    val later by library.later.collectAsState()
    val progress by PodcastStore.shared.progress.collectAsState()
    val kept = later.any { it.id == episode.id }
    val finished = progress[episode.id]?.finished == true

    @Composable
    fun Line(
        icon: ImageVector,
        text: String,
        action: () -> Unit,
    ) = Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .roundedClickable(16.dp) {
                    onDismiss()
                    action()
                }.heightIn(min = 52.dp)
                .padding(horizontal = 16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    ) {
        PodcastArtwork(episode.artwork, 56.dp, 12.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = episode.showTitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 12.dp), color = glass(0.08f))
    Line(
        icon = if (kept) AppIcons.BookmarkFilled else AppIcons.Bookmark,
        text = if (kept) "Retirer de « À écouter plus tard »" else "Écouter plus tard",
    ) { library.toggleLater(episode) }
    Line(AppIcons.Check, if (finished) "Marquer comme non écouté" else "Marquer comme écouté") {
        PodcastStore.shared.setFinished(episode, !finished)
        if (!finished && kept) library.toggleLater(episode)
    }
    when (choice.list) {
        EpisodeList.RESUME -> Line(AppIcons.Close, "Retirer de « Reprendre l'écoute »") { library.hide(episode.id) }
        EpisodeList.HISTORY -> Line(AppIcons.Delete, "Retirer de l'historique") { library.forget(episode.id) }
        EpisodeList.OTHER -> Unit
    }
    if (onOpenShow != null) Line(AppIcons.Podcasts, "Voir le balado") { onOpenShow() }
}
