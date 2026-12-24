/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * What can be done with an episode: keep it for later, say it was heard, take
 * it off a list. A sheet on phones, a dialog for the remote on TV.
 */

package moe.rukamori.archivetune.ui.screens.podcast

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.rukamori.archivetune.R
import moe.rukamori.archivetune.podcast.PodcastEpisodeRef
import moe.rukamori.archivetune.podcast.PodcastPicks
import moe.rukamori.archivetune.podcast.PodcastProgress
import moe.rukamori.archivetune.podcast.PodcastRecents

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
    tv: Boolean,
    /** Null on the show's own page. */
    onOpenShow: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    if (tv) {
        Dialog(onDismissRequest = onDismiss) {
            Column(
                Modifier
                    .width(440.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    // OK is still held when the menu opens: it must not press its first line.
                    .onPreviewKeyEvent { it.nativeKeyEvent.repeatCount > 0 }
                    .padding(vertical = 16.dp),
            ) { MenuLines(choice, true, onOpenShow, onDismiss) }
        }
    } else {
        ModalBottomSheet(onDismissRequest = onDismiss) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) { MenuLines(choice, false, onOpenShow, onDismiss) }
        }
    }
}

@Composable
private fun MenuLines(
    choice: EpisodeChoice,
    tv: Boolean,
    onOpenShow: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val episode = choice.episode
    val later by PodcastPicks.later.collectAsStateWithLifecycle()
    val progress by PodcastProgress.entries.collectAsStateWithLifecycle()
    val kept = later.any { it.id == episode.id }
    val finished = progress[episode.id]?.finished == true
    val first = remember { FocusRequester() }
    if (tv) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
    }

    @Composable
    fun Line(
        icon: Int,
        text: Int,
        modifier: Modifier = Modifier,
        action: () -> Unit,
    ) = Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp)
                .podcastClickable(tv, 16.dp) {
                    onDismiss()
                    action()
                }.heightIn(min = 52.dp)
                .padding(horizontal = 16.dp),
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        icon = if (kept) R.drawable.bookmark_filled else R.drawable.bookmark,
        text = if (kept) R.string.podcasts_later_remove else R.string.podcasts_later_add,
        modifier = Modifier.focusRequester(first),
    ) { PodcastPicks.toggleLater(context, episode) }
    Line(R.drawable.done, if (finished) R.string.podcasts_mark_unheard else R.string.podcasts_mark_heard) {
        PodcastProgress.setFinished(context, episode, !finished)
        if (!finished && kept) PodcastPicks.toggleLater(context, episode)
    }
    when (choice.list) {
        EpisodeList.RESUME -> Line(R.drawable.close, R.string.podcasts_resume_remove) { PodcastPicks.hide(context, episode.id) }
        EpisodeList.HISTORY -> Line(R.drawable.delete, R.string.podcasts_history_remove) { PodcastRecents.remove(context, episode.id) }
        EpisodeList.OTHER -> Unit
    }
    if (onOpenShow != null) Line(R.drawable.podcasts, R.string.podcasts_open_show) { onOpenShow() }
}
