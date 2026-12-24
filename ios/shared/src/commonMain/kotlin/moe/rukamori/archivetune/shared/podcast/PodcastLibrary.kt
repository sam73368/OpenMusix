/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.shared.podcast

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.player.PlayerController
import kotlin.time.Clock

/** Followed shows and the last episodes played. */
class PodcastLibrary(
    private val storage: KeyValueStorage,
) {
    private val _followed = MutableStateFlow(PodcastLists.decodeShows(storage.get(FOLLOWS_KEY).orEmpty()))
    val followed: StateFlow<List<PodcastShow>> = _followed.asStateFlow()

    private val _recents = MutableStateFlow(PodcastLists.decodeEpisodes(storage.get(RECENTS_KEY).orEmpty()))
    val recents: StateFlow<List<PodcastEpisodeRef>> = _recents.asStateFlow()

    private val _area = MutableStateFlow(PodcastArea.entries.firstOrNull { it.name == storage.get(AREA_KEY) } ?: PodcastArea.QUEBEC)
    val area: StateFlow<PodcastArea> = _area.asStateFlow()

    private val _place = MutableStateFlow(SearchPlace.named(storage.get(PLACE_KEY)))

    /** Where the search looks: it stays as it was chosen. */
    val place: StateFlow<SearchPlace> = _place.asStateFlow()

    private val _searches = MutableStateFlow(PodcastLists.decodeSearches(storage.get(SEARCHES_KEY).orEmpty()))

    /** Last searches that led somewhere. */
    val searches: StateFlow<List<String>> = _searches.asStateFlow()

    fun keepSearch(text: String) {
        if (text.isBlank()) return
        val updated = PodcastLists.addSearch(storage.get(SEARCHES_KEY).orEmpty(), text)
        _searches.value = PodcastLists.decodeSearches(updated)
        storage.set(SEARCHES_KEY, updated)
    }

    fun clearSearches() {
        _searches.value = emptyList()
        storage.set(SEARCHES_KEY, "")
    }

    fun toggle(show: PodcastShow) {
        val updated = PodcastLists.toggle(PodcastLists.encodeShows(_followed.value), show)
        _followed.value = PodcastLists.decodeShows(updated)
        storage.set(FOLLOWS_KEY, updated)
    }

    fun recordPlay(song: SongItem) {
        if (!song.isPodcast || _recents.value.firstOrNull()?.id == song.id) return
        _recents.value = PodcastLists.addRecent(_recents.value, song.toEpisodeRef())
        storage.set(RECENTS_KEY, PodcastLists.encodeEpisodes(_recents.value))
    }

    private val _later = MutableStateFlow(PodcastLists.decodeEpisodes(storage.get(LATER_KEY).orEmpty()))

    /** Episodes kept for later, in the order they were added. */
    val later: StateFlow<List<PodcastEpisodeRef>> = _later.asStateFlow()

    private val _hidden = MutableStateFlow(PodcastLists.decodeTimes(storage.get(HIDDEN_KEY).orEmpty()))

    /** When each episode was taken off "Reprendre l'écoute". */
    val hidden: StateFlow<Map<String, Long>> = _hidden.asStateFlow()

    fun toggleLater(episode: PodcastEpisodeRef) {
        val others = _later.value.filterNot { it.id == episode.id }
        val added = others.size == _later.value.size
        // One already heard is wanted again.
        if (added && PodcastStore.shared.progress.value[episode.id]?.finished == true) PodcastStore.shared.setFinished(episode, false)
        _later.value = if (added) others + episode else others
        storage.set(LATER_KEY, PodcastLists.encodeEpisodes(_later.value))
    }

    fun hide(episodeId: String) {
        _hidden.value =
            (_hidden.value + (episodeId to Clock.System.now().toEpochMilliseconds()))
                .entries
                .sortedByDescending { it.value }
                .take(MAX_HIDDEN)
                .associate { it.key to it.value }
        storage.set(HIDDEN_KEY, PodcastLists.encodeTimes(_hidden.value))
    }

    /** Takes one episode off the history. */
    fun forget(episodeId: String) {
        _recents.value = _recents.value.filterNot { it.id == episodeId }
        storage.set(RECENTS_KEY, PodcastLists.encodeEpisodes(_recents.value))
    }

    /** What is still to finish stays: it is not on the history's list. */
    fun clearHistory(kept: List<PodcastEpisodeRef>) {
        _recents.value = kept
        storage.set(RECENTS_KEY, PodcastLists.encodeEpisodes(kept))
    }

    fun chooseArea(area: PodcastArea) {
        _area.value = area
        storage.set(AREA_KEY, area.name)
    }

    fun choosePlace(place: SearchPlace) {
        _place.value = place
        storage.set(PLACE_KEY, place.name)
    }

    companion object {
        const val FOLLOWS_KEY = "openmusix.podcast.follows.v1"
        const val RECENTS_KEY = "openmusix.podcast.recents.v1"
        const val AREA_KEY = "openmusix.podcast.area.v1"
        const val LATER_KEY = "openmusix.podcast.later.v1"
        const val HIDDEN_KEY = "openmusix.podcast.hidden.v1"
        private const val MAX_HIDDEN = 60
        const val PLACE_KEY = "openmusix.podcast.place.v1"
        const val SEARCHES_KEY = "openmusix.podcast.searches.v1"

        var shared: PodcastLibrary = PodcastLibrary(InMemoryStorage())

        /** One for the whole app, so the tab and the show page share what was read. */
        var directory: PodcastDirectory = PodcastDirectory(PodcastNetwork(InMemoryStorage()))

        /** Seconds between UTC and the phone's clock. */
        var utcOffsetSec: () -> Int = { 0 }
    }
}

fun SongItem.toEpisodeRef(): PodcastEpisodeRef =
    PodcastEpisodeRef(
        id = id,
        title = title,
        showId = artists.firstOrNull()?.id.orEmpty(),
        showTitle = artists.firstOrNull()?.name.orEmpty(),
        artwork = thumbnail,
        durationSec = duration ?: 0,
    )

fun PodcastEpisodeRef.toSongItem(): SongItem =
    SongItem(
        id = id,
        title = title,
        artists = listOf(Artist(name = showTitle, id = showId.takeIf { it.isNotBlank() })),
        duration = durationSec.takeIf { it > 0 },
        thumbnail = artwork,
        isPodcast = true,
    )

private const val EPISODES_BEFORE = 10
private const val EPISODES_AFTER = 50

/** Plays [index] with its neighbours: a show can have thousands of episodes. */
fun PlayerController.playShow(
    episodes: List<SongItem>,
    index: Int,
    title: String,
) {
    if (index !in episodes.indices) return
    if (currentSong?.id == episodes[index].id) {
        togglePlayPause()
        return
    }
    val from = (index - EPISODES_BEFORE).coerceAtLeast(0)
    val to = (index + EPISODES_AFTER).coerceAtMost(episodes.size)
    playQueue(episodes.subList(from, to), index - from, title = title, continueWithRadio = false)
}
