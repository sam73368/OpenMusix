/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.podcast

import com.google.common.collect.ImmutableList
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.rukamori.archivetune.innertube.models.EpisodeItem
import moe.rukamori.archivetune.models.MediaMetadata
import moe.rukamori.archivetune.models.toMediaMetadata
import javax.inject.Inject

data class PodcastLoadResult(
    val uiState: PodcastUiState,
    val continuation: String?,
)

data class PodcastContinuationResult(
    val episodes: ImmutableList<PodcastEpisodeUiModel>,
    val continuation: String?,
)

class LoadPodcastUseCase
    @Inject
    constructor(
        private val repository: PodcastRepository,
    ) {
        suspend operator fun invoke(browseId: String): Result<PodcastLoadResult> {
            val validatedBrowseId = browseId.trim().takeIf(String::isNotBlank) ?: return Result.failure(IllegalArgumentException())
            if (validatedBrowseId.isPodcastFeedId()) {
                return repository.loadFeed(validatedBrowseId).map { feed ->
                    PodcastLoadResult(withContext(Dispatchers.Default) { feed.toUiState(validatedBrowseId) }, continuation = null)
                }
            }
            return repository.loadPodcast(validatedBrowseId).map { page ->
                val episodes =
                    page.episodes
                        .asSequence()
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() && it.endpoint.videoId?.isNotBlank() == true }
                        .distinctBy(EpisodeItem::id)
                        .map { episode ->
                            episode.toUiModel(
                                fallbackPodcastTitle = page.podcast.title,
                                fallbackPodcastBrowseId = page.podcast.browseId,
                            )
                        }.toList()
                PodcastLoadResult(
                    uiState =
                        PodcastUiState(
                            browseId = page.podcast.browseId,
                            title = page.podcast.title,
                            author = page.podcast.author?.name,
                            description = page.description,
                            thumbnailUrl = page.podcast.thumbnail,
                            episodes = ImmutableList.copyOf(episodes),
                            isLoadingMore = false,
                            canLoadMore = !page.continuation.isNullOrBlank(),
                        ),
                    continuation = page.continuation?.takeIf(String::isNotBlank),
                )
            }
        }
    }

class LoadPodcastContinuationUseCase
    @Inject
    constructor(
        private val repository: PodcastRepository,
    ) {
        suspend operator fun invoke(
            continuation: String,
            podcastTitle: String,
            podcastBrowseId: String,
        ): Result<PodcastContinuationResult> {
            val validatedContinuation = continuation.trim().takeIf(String::isNotBlank) ?: return Result.failure(IllegalArgumentException())
            return repository.loadContinuation(validatedContinuation).map { page ->
                val episodes =
                    page.episodes
                        .asSequence()
                        .filter { it.id.isNotBlank() && it.title.isNotBlank() && it.endpoint.videoId?.isNotBlank() == true }
                        .distinctBy(EpisodeItem::id)
                        .map { episode ->
                            episode.toUiModel(
                                fallbackPodcastTitle = podcastTitle,
                                fallbackPodcastBrowseId = podcastBrowseId,
                            )
                        }.toList()
                PodcastContinuationResult(
                    episodes = ImmutableList.copyOf(episodes),
                    continuation = page.continuation?.takeIf(String::isNotBlank),
                )
            }
        }
    }

private fun PodcastFeed.toUiState(showId: String): PodcastUiState {
    val french = Locale.getDefault().language == "fr"
    val now = System.currentTimeMillis() / 1000L
    val offset = utcOffsetSec(now)
    val isBook = Ohdio.isBook(showId)
    val models =
        episodes.map { episode ->
            val ref = episode.toRef(showId, this)
            PodcastEpisodeUiModel(
                id = ref.id,
                title = ref.title,
                podcastTitle = title,
                description = episode.description,
                dateText = PodcastTexts.date(ref.publishedAt, now, offset, french).takeIf { it.isNotBlank() },
                durationText = PodcastTexts.duration(ref.durationSec).takeIf { it.isNotBlank() },
                thumbnailUrl = ref.artwork,
                playbackMetadata = ref.toMediaMetadata(),
                season = episode.season,
            )
        }
    return PodcastUiState(
        browseId = showId,
        title = title,
        author = author.takeIf { it.isNotBlank() },
        description = description.takeIf { it.isNotBlank() },
        thumbnailUrl = artwork.takeIf { it.isNotBlank() },
        episodes = ImmutableList.copyOf(models),
        isLoadingMore = false,
        canLoadMore = false,
        seasons = ImmutableList.copyOf(PodcastSeasons.of(this)),
        serial = serial,
        isBook = isBook,
        lengthText = if (isBook) PodcastTexts.duration(episodes.sumOf { it.durationSec }).takeIf { it.isNotBlank() } else null,
    )
}

private fun EpisodeItem.toUiModel(
    fallbackPodcastTitle: String,
    fallbackPodcastBrowseId: String,
): PodcastEpisodeUiModel {
    val resolvedPodcastTitle = podcast?.name?.takeIf(String::isNotBlank) ?: fallbackPodcastTitle
    val resolvedPodcastId = podcast?.id?.takeIf(String::isNotBlank) ?: fallbackPodcastBrowseId
    val metadata =
        toMediaMetadata().let { current ->
            current.copy(
                artists =
                    current.artists.ifEmpty {
                        listOf(MediaMetadata.Artist(id = resolvedPodcastId, name = resolvedPodcastTitle))
                    },
                album = current.album ?: MediaMetadata.Album(id = fallbackPodcastBrowseId, title = fallbackPodcastTitle),
            )
        }
    return PodcastEpisodeUiModel(
        id = id,
        title = title,
        podcastTitle = resolvedPodcastTitle,
        description = description,
        dateText = dateText,
        durationText = durationText,
        thumbnailUrl = thumbnail,
        playbackMetadata = metadata,
    )
}
