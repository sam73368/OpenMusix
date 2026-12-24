/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.podcast

import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.YTItem
import moe.rukamori.archivetune.shared.player.PlayerController

/** What sharing an episode sends: its audio file, or its page on OHdio. */
fun episodeLink(mediaId: String): String = podcastAudioUrl(mediaId).let { if (Ohdio.isPage(it)) Ohdio.publicPage(it) else it }

fun EpisodeItem.toSongItem(): SongItem =
    SongItem(
        id = id,
        title = title,
        artists = listOfNotNull(podcast),
        duration = duration,
        thumbnail = thumbnail,
        endpoint = endpoint,
        isPodcast = true,
        thumbnailWidth = thumbnailWidth,
        thumbnailHeight = thumbnailHeight,
    )

fun PlayerController.playEpisodes(
    episodes: List<EpisodeItem>,
    index: Int,
    title: String,
) {
    if (episodes.isEmpty()) return
    playQueue(episodes.map { it.toSongItem() }, index.coerceIn(0, episodes.lastIndex), title = title, continueWithRadio = false)
}

fun PlayerController.playItem(
    item: YTItem,
    siblings: List<YTItem> = listOf(item),
): Boolean =
    when (item) {
        is SongItem -> {
            playRadio(item)
            true
        }
        is EpisodeItem -> {
            val episodes = siblings.filterIsInstance<EpisodeItem>().ifEmpty { listOf(item) }
            playEpisodes(episodes, episodes.indexOf(item).coerceAtLeast(0), item.podcast?.name ?: item.title)
            true
        }
        else -> false
    }
