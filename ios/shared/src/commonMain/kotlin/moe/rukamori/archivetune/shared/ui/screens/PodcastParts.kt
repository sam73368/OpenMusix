/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import moe.rukamori.archivetune.shared.podcast.EpisodeProgress
import moe.rukamori.archivetune.shared.podcast.podcastCover
import moe.rukamori.archivetune.shared.ui.AppIcons

/** A cover over the podcast icon, seen while it loads or when there is none. */
@Composable
internal fun PodcastArtwork(
    url: String,
    size: Dp,
    corner: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(size)
                .clip(RoundedCornerShape(corner))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Icon(
            AppIcons.Podcasts,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(size / 3),
        )
        if (url.isNotBlank()) {
            AsyncImage(
                model = remember(url, size) { podcastCover(url, if (size > 100.dp) 600 else 300) },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun PlayCircle(
    playing: Boolean,
    size: Dp,
    strong: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(CircleShape).background(if (strong) colors.primary else colors.surfaceContainerHighest),
    ) {
        Icon(
            if (playing) AppIcons.Pause else AppIcons.Play,
            contentDescription = null,
            tint = if (strong) colors.onPrimary else colors.primary,
            modifier = Modifier.size(size / 2),
        )
    }
}

internal fun minutesLeft(progress: EpisodeProgress): String {
    val minutes = ((progress.durationMs - progress.positionMs) / 60_000L).coerceAtLeast(1L)
    return if (minutes > 1L) "$minutes min restantes" else "1 min restante"
}
