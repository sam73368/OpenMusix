/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.player

import moe.rukamori.archivetune.shared.settings.ContentPreferences
import moe.rukamori.archivetune.shared.automix.AutoMixPlan
import moe.rukamori.archivetune.shared.automix.AutoMixStyle
import moe.rukamori.archivetune.shared.covers.CoverStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube
import moe.rukamori.archivetune.shared.soundcloud.isSoundCloudId
import moe.rukamori.archivetune.shared.podcast.isPodcastMediaId
import moe.rukamori.archivetune.shared.radio.RadioDirectory
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import kotlin.time.Clock

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

data class PlayerOptions(
    val crossfadeSeconds: Int = 0,
    val preloadNext: Boolean = true,
    val skipOnError: Boolean = true,
    val permanentShuffle: Boolean = false,
    val autoMix: Boolean = false,
    val smartShuffleEvery: Int = 0,
    val noFadeInAlbums: Boolean = false,
    val playSongKeepsQueue: Boolean = false,
)

/** A part of the song played over and over; [endMs] is null while only its start is chosen. */
data class AbLoop(
    val startMs: Long,
    val endMs: Long? = null,
) {
    companion object {
        const val SHORTEST_MS = 1_000L
    }
}

/**
 * Queue logic shared with every platform; the actual audio goes through [AudioEngine].
 *
 * Behaviour mirrors the Android fixes: playing an album or playlist queues every track from the
 * tapped one, and when the queue runs out a YouTube Music radio seeded by the last track is
 * appended (like Android's "infinite queue").
 */
class PlayerController(
    private val engine: AudioEngine,
    private val scope: CoroutineScope,
    private val onSongStarted: (SongItem) -> Unit = {},
    private val radioWhenQueueEnds: () -> Boolean = { true },
    private val outsideStreamUrl: suspend (String) -> String? = { null },
    private val options: () -> PlayerOptions = { PlayerOptions() },
    private val mixPlan: (current: SongItem, upcoming: SongItem, durationMs: Long) -> AutoMixPlan? = { _, _, _ -> null },
    private val podcasts: PodcastMemory? = null,
    private val retryOutside: (songId: String, started: Boolean) -> Boolean = { _, _ -> false },
    private val rejected: () -> Set<String> = { emptySet() },
    private val similarSongs: suspend (String) -> List<SongItem> = { id -> YouTube.next(WatchEndpoint(videoId = id)).getOrNull()?.items.orEmpty() },
) : AudioEngineListener {
    private val _queue = MutableStateFlow<List<SongItem>>(emptyList())
    val queue: StateFlow<List<SongItem>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _queueTitle = MutableStateFlow<String?>(null)
    val queueTitle: StateFlow<String?> = _queueTitle.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _sleepEndsAtMs = MutableStateFlow<Long?>(null)
    val sleepEndsAtMs: StateFlow<Long?> = _sleepEndsAtMs.asStateFlow()

    private val _sleepAtSongEnd = MutableStateFlow(false)
    val sleepAtSongEnd: StateFlow<Boolean> = _sleepAtSongEnd.asStateFlow()

    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private val _volume = MutableStateFlow(1f)
    val volume: StateFlow<Float> = _volume.asStateFlow()
    private var roomGain = 1f

    private val _outputName = MutableStateFlow<String?>(null)
    val outputName: StateFlow<String?> = _outputName.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _abLoop = MutableStateFlow<AbLoop?>(null)
    val abLoop: StateFlow<AbLoop?> = _abLoop.asStateFlow()

    private var musicSpeed = 1f
    private var activeUntilMs = 0L
    private var restoredPositionMs: Long? = null
    private var preloadedId: String? = null
    private var fadedGeneration = -1
    private var endedGeneration = -1
    private var armedPlan: AutoMixPlan? = null
    private var armedId: String? = null
    private var shuffled = false
    private var smartTransitions = 0
    private var smartJob: Job? = null

    private val _smartPicks = MutableStateFlow<Set<String>>(emptySet())
    val smartPicks: StateFlow<Set<String>> = _smartPicks.asStateFlow()

    private var sleepJob: Job? = null

    private var autoRadio = true
    private var radioJob: Job? = null
    private var consecutiveErrors = 0
    private var loadGeneration = 0

    val playGeneration: Int
        get() = loadGeneration

    init {
        engine.setListener(this)
    }

    val currentSong: SongItem?
        get() = _queue.value.getOrNull(_currentIndex.value)

    /** Plays [songs] starting at [startIndex] (album, playlist, list of results...). */
    fun playQueue(
        songs: List<SongItem>,
        startIndex: Int = 0,
        title: String? = null,
        continueWithRadio: Boolean = true,
        autoplay: Boolean = true,
        startPositionMs: Long = 0L,
    ) {
        if (songs.isEmpty()) return
        radioJob?.cancel()
        autoRadio = continueWithRadio && radioWhenQueueEnds()
        _queueTitle.value = title
        resetSmartShuffle()
        val start = startIndex.coerceIn(songs.indices)
        if (options().permanentShuffle && autoplay && songs.size > 1) {
            shuffled = true
            _queue.value = listOf(songs[start]) + (songs.take(start) + songs.drop(start + 1)).shuffled()
            this.startIndex(0, autoplay = true, fromMs = startPositionMs)
        } else {
            _queue.value = songs
            this.startIndex(start, autoplay, startPositionMs)
        }
    }

    /** A song picked on its own goes right after the one being played and starts, and the queue stays; [otherwise] runs when there is no queue to keep. */
    fun playKeepingQueue(
        song: SongItem,
        otherwise: () -> Unit,
    ) {
        if (_queue.value.isEmpty() || !options().playSongKeepsQueue) {
            otherwise()
            return
        }
        playNext(song)
        playIndex(_currentIndex.value + 1)
    }

    /** Plays one song followed by its YouTube Music radio. */
    fun playRadio(song: SongItem) {
        playQueue(listOf(song), 0, title = null, continueWithRadio = true)
        extendWithRadio(song)
    }

    fun playIndex(
        index: Int,
        autoplay: Boolean = true,
    ) = startIndex(index, autoplay, 0L)

    private fun startIndex(
        index: Int,
        autoplay: Boolean,
        fromMs: Long,
    ) {
        val song = _queue.value.getOrNull(index) ?: return
        val startMs = if (fromMs > 0) fromMs else podcasts?.resumeMs(song) ?: 0L
        _currentIndex.value = index
        applySpeed(song)
        _positionMs.value = 0L
        _durationMs.value = (song.duration ?: 0) * 1000L
        _error.value = null
        _abLoop.value = null
        loadGeneration++
        restoredPositionMs = null
        preloadedId = null
        armedPlan = null
        armedId = null
        if (song.id.isRadioMediaId()) {
            loadRadio(song, loadGeneration)
            updateNavigation()
            return
        }
        if (song.id.isOutsideYouTube()) {
            loadOutside(song, loadGeneration, autoplay, startMs)
            onSongStarted(song)
            updateNavigation()
            return
        }
        engine.load(song.toPlayerTrack(), autoplay = autoplay)
        if (startMs > 0) seekTo(startMs)
        onSongStarted(song)
        updateNavigation()
        maybeExtendQueue()
    }

    fun playStation(
        station: SongItem,
        title: String = "Radio",
    ) {
        radioJob?.cancel()
        autoRadio = false
        _queue.value = listOf(station)
        _queueTitle.value = title
        playIndex(0)
    }

    private fun loadOutside(
        song: SongItem,
        generation: Int,
        autoplay: Boolean,
        fromMs: Long,
    ) {
        _isBuffering.value = true
        engine.stop()
        scope.launch {
            val url = outsideStreamUrl(song.id)
            if (generation != loadGeneration) return@launch
            if (url == null) {
                onError(
                    when {
                        song.id.isSoundCloudId() -> "SoundCloud ne peut pas lire cette chanson."
                        song.id.isPodcastMediaId() -> "Cet épisode ne peut pas être lu."
                        else -> "Ton serveur Plex ne répond pas."
                    },
                )
                return@launch
            }
            engine.load(song.toPlayerTrack().copy(streamUrl = url), autoplay = autoplay)
            if (fromMs > 0) seekTo(fromMs)
        }
    }

    private fun loadRadio(
        station: SongItem,
        generation: Int,
    ) {
        _isBuffering.value = true
        engine.stop()
        scope.launch {
            val url = RadioDirectory.resolve(station.id)
            if (generation != loadGeneration) return@launch
            if (url == null) {
                _isBuffering.value = false
                _error.value = "Cette station ne répond pas pour le moment."
                return@launch
            }
            engine.load(station.toPlayerTrack().copy(streamUrl = url, durationMs = 0L), autoplay = true)
        }
    }

    /** Marks the start of the loop, then its end, then removes it, like Android's A-B button. */
    fun cycleAbLoop() {
        val now = _positionMs.value
        val loop = _abLoop.value
        _abLoop.value =
            when {
                loop == null -> AbLoop(now)
                loop.endMs != null -> null
                now - loop.startMs < AbLoop.SHORTEST_MS -> AbLoop(now)
                else -> loop.copy(endMs = now)
            }
    }

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val durationMs = minutes * 60_000L
        _sleepEndsAtMs.value = Clock.System.now().toEpochMilliseconds() + durationMs
        sleepJob =
            scope.launch {
                delay(durationMs)
                engine.pause()
                _sleepEndsAtMs.value = null
            }
    }

    fun sleepAtEndOfSong() {
        cancelSleepTimer()
        _sleepAtSongEnd.value = true
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepEndsAtMs.value = null
        _sleepAtSongEnd.value = false
    }

    /** During a podcast, the speed is remembered for its show and leaves music alone. */
    fun setSpeed(rate: Float) {
        val song = currentSong
        if (podcasts != null && song?.isPodcast == true) podcasts.onSpeedChosen(song, rate) else musicSpeed = rate
        changeRate(rate)
    }

    /** To call when a show's speed was changed outside the player. */
    fun refreshSpeed() {
        currentSong?.let(::applySpeed)
    }

    private fun applySpeed(song: SongItem) {
        val rate = podcasts?.speed(song) ?: musicSpeed
        if (rate != _speed.value) changeRate(rate)
    }

    private fun changeRate(rate: Float) {
        _speed.value = rate
        engine.setPlaybackRate(rate)
    }

    fun setVolume(value: Float) {
        _volume.value = value.coerceIn(0f, 1f)
        applyVolume()
    }

    /** Gain of this device in a listen-together room, on top of the volume of the player. */
    fun setRoomGain(gain: Float) {
        roomGain = gain.coerceIn(0f, 1f)
        applyVolume()
    }

    private fun applyVolume() = engine.setVolume(_volume.value * roomGain)

    fun setContinueWithRadio(enabled: Boolean) {
        val current = currentSong ?: return
        autoRadio = enabled && !current.id.isRadioMediaId() && !current.id.isOutsideYouTube()
        updateNavigation()
        maybeExtendQueue()
    }

    fun clearUpcoming() {
        val played = _currentIndex.value + 1
        if (_queue.value.size <= played) return
        _queue.value = _queue.value.take(played)
        preloadedId = null
        updateNavigation()
    }

    fun restore(
        songs: List<SongItem>,
        index: Int,
        positionMs: Long,
        title: String?,
    ) {
        if (index !in songs.indices || _queue.value.isNotEmpty()) return
        _queue.value = songs
        _queueTitle.value = title
        _currentIndex.value = index
        applySpeed(songs[index])
        _positionMs.value = positionMs
        _durationMs.value = (songs[index].duration ?: 0) * 1000L
        restoredPositionMs = positionMs
        autoRadio = radioWhenQueueEnds() && !songs[index].id.isRadioMediaId() && !songs[index].id.isOutsideYouTube()
    }

    private fun resumeRestored(): Boolean {
        val position = restoredPositionMs ?: return false
        startIndex(_currentIndex.value, autoplay = true, fromMs = position)
        return true
    }

    fun cycleRepeatMode() {
        _repeatMode.value = RepeatMode.entries[(_repeatMode.value.ordinal + 1) % RepeatMode.entries.size]
        updateNavigation()
    }

    fun shuffleUpcoming() {
        val list = _queue.value
        val played = _currentIndex.value + 1
        if (list.size - played < 2) return
        shuffled = true
        _queue.value = list.take(played) + list.drop(played).shuffled()
        preloadedId = null
    }

    fun play() {
        if (currentSong != null && !resumeRestored()) engine.play()
    }

    fun pause() = engine.pause()

    fun togglePlayPause() {
        if (_isPlaying.value) engine.pause() else play()
    }

    fun next() {
        val nextIndex = _currentIndex.value + 1
        if (nextIndex < _queue.value.size) {
            playIndex(nextIndex)
            suggestSimilar()
        } else if (_repeatMode.value == RepeatMode.ALL && _queue.value.isNotEmpty()) {
            playIndex(0)
        } else if (autoRadio) {
            currentSong?.let { extendWithRadio(it, playWhenLoaded = true) }
        }
    }

    fun previous() {
        if (_positionMs.value > 3_000L || _currentIndex.value <= 0) {
            seekTo(0L)
        } else {
            playIndex(_currentIndex.value - 1)
        }
    }

    fun seekTo(positionMs: Long) {
        _positionMs.value = positionMs
        if (restoredPositionMs != null) {
            restoredPositionMs = positionMs
            return
        }
        engine.seekTo(positionMs)
    }

    fun playNext(song: SongItem) {
        val list = _queue.value.toMutableList()
        if (list.isEmpty()) {
            playQueue(listOf(song))
            return
        }
        list.add(_currentIndex.value + 1, song)
        _queue.value = list
        updateNavigation()
    }

    /** A whole album or playlist, right after the song being played and in its own order. */
    fun playAllNext(songs: List<SongItem>) {
        if (_queue.value.isEmpty()) playQueue(songs, 0) else songs.asReversed().forEach(::playNext)
    }

    fun addToQueue(songs: List<SongItem>) {
        if (_queue.value.isEmpty()) {
            playQueue(songs)
            return
        }
        _queue.value = _queue.value + songs
        updateNavigation()
    }

    fun removeFromQueue(index: Int) {
        if (index == _currentIndex.value) return
        val list = _queue.value.toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        _queue.value = list
        if (index < _currentIndex.value) _currentIndex.value -= 1
        updateNavigation()
    }

    /** Puts back a song taken out of the queue by mistake. */
    fun insertInQueue(
        index: Int,
        song: SongItem,
    ) {
        val list = _queue.value.toMutableList()
        val place = index.coerceIn(0, list.size)
        list.add(place, song)
        _queue.value = list
        if (place <= _currentIndex.value) _currentIndex.value += 1
        updateNavigation()
    }

    fun moveInQueue(
        from: Int,
        to: Int,
    ) {
        val list = _queue.value.toMutableList()
        if (from == to || from !in list.indices || to !in list.indices) return
        list.add(to, list.removeAt(from))
        val current = _currentIndex.value
        _currentIndex.value =
            when {
                from == current -> to
                from < current && to >= current -> current - 1
                from > current && to <= current -> current + 1
                else -> current
            }
        _queue.value = list
        preloadedId = null
        updateNavigation()
    }

    fun chooseOutput() = engine.chooseOutput()

    fun dismissError() {
        _error.value = null
    }

    private fun maybeExtendQueue() {
        if (!autoRadio || _repeatMode.value == RepeatMode.ALL) return
        val remaining = _queue.value.size - 1 - _currentIndex.value
        if (remaining <= 2) _queue.value.lastOrNull()?.let { extendWithRadio(it) }
    }

    private fun extendWithRadio(
        seed: SongItem,
        playWhenLoaded: Boolean = false,
    ) {
        if (radioJob?.isActive == true) return
        radioJob =
            scope.launch {
                val result = YouTube.next(WatchEndpoint(videoId = seed.id))
                result.onSuccess { next ->
                    val known = _queue.value.mapTo(HashSet()) { it.id }.apply { addAll(rejected()) }
                    val newSongs = ContentPreferences.allowed(next.items).filter { known.add(it.id) }
                    if (newSongs.isNotEmpty()) {
                        _queue.value = _queue.value + newSongs
                        updateNavigation()
                        if (playWhenLoaded) playIndex(_currentIndex.value + 1)
                    }
                }
            }
    }

    private fun updateNavigation() {
        engine.setQueueNavigation(
            hasNext = _currentIndex.value < _queue.value.size - 1 || autoRadio || _repeatMode.value == RepeatMode.ALL,
            hasPrevious = _currentIndex.value > 0,
        )
    }

    // ---- AudioEngineListener ----

    override fun onOutputChanged(name: String?) {
        _outputName.value = name
    }

    override fun onPlaybackStateChanged(
        isPlaying: Boolean,
        isBuffering: Boolean,
    ) {
        // The engine may report a stop just before the error that caused it.
        if (_isPlaying.value || _isBuffering.value) activeUntilMs = Clock.System.now().toEpochMilliseconds() + ERROR_WINDOW_MS
        _isPlaying.value = isPlaying
        _isBuffering.value = isBuffering
        if (isPlaying) consecutiveErrors = 0
    }

    override fun onProgress(
        positionMs: Long,
        durationMs: Long,
    ) {
        val announced = announcedLengthMs(durationMs)
        _positionMs.value = if (announced != null) positionMs.coerceAtMost(announced) else positionMs
        if (durationMs > 0) _durationMs.value = announced ?: durationMs
        val loop = _abLoop.value
        if (loop?.endMs != null && positionMs >= loop.endMs) {
            seekTo(loop.startMs)
            return
        }
        if (announced != null && positionMs >= announced && _isPlaying.value && endedGeneration != loadGeneration) {
            endedGeneration = loadGeneration
            if (!hasFollowUp()) engine.pause()
            onTrackEnded()
            return
        }
        prepareNext(positionMs, durationMs)
    }

    private fun announcedLengthMs(engineMs: Long): Long? {
        val song = currentSong ?: return null
        if (song.id.isRadioMediaId() || song.id.isOutsideYouTube()) return null
        val announced = (song.duration ?: 0) * 1000L
        return announced.takeIf { it > 0 && engineMs > it * 3 / 2 }
    }

    private fun hasFollowUp(): Boolean =
        _sleepAtSongEnd.value || _repeatMode.value != RepeatMode.OFF || autoRadio || _currentIndex.value < _queue.value.size - 1

    private fun prepareNext(
        positionMs: Long,
        durationMs: Long,
    ) {
        val current = currentSong ?: return
        val upcoming = _queue.value.getOrNull(_currentIndex.value + 1) ?: return
        if (_repeatMode.value == RepeatMode.ONE || _sleepAtSongEnd.value) return
        if (listOf(current.id, upcoming.id).any { it.isRadioMediaId() } || upcoming.id.isOutsideYouTube()) return
        val length = announcedLengthMs(durationMs) ?: durationMs
        val remaining = length - positionMs
        if (length <= 0 || remaining <= 0) return
        val settings = options()
        // The songs of an album played in order already follow each other.
        val sameAlbum = settings.noFadeInAlbums && !shuffled && current.album != null && current.album?.id == upcoming.album?.id
        val fadeMs = if (sameAlbum) 0L else settings.crossfadeSeconds * 1000L
        if (settings.autoMix && !sameAlbum) {
            mix(current, upcoming, positionMs, length)
            return
        }
        if ((settings.preloadNext || fadeMs > 0) && remaining <= PRELOAD_BEFORE_MS && preloadedId != upcoming.id) {
            preloadedId = upcoming.id
            engine.preload(upcoming.toPlayerTrack())
        }
        if (fadeMs > 0 && _isPlaying.value && length > fadeMs * 4 && remaining <= fadeMs && fadedGeneration != loadGeneration) {
            fadedGeneration = loadGeneration
            engine.fadeIntoNextLoad(remaining / 1000f)
            next()
        }
    }

    private fun mix(
        current: SongItem,
        upcoming: SongItem,
        positionMs: Long,
        length: Long,
    ) {
        if (length - positionMs > MIX_PREPARE_MS || length < MIX_MIN_SONG_MS) return
        if (preloadedId != upcoming.id) {
            preloadedId = upcoming.id
            engine.preload(upcoming.toPlayerTrack())
        }
        if (armedId != null && armedId != upcoming.id) {
            engine.disarmMix()
            armedPlan = null
            armedId = null
        }
        val plan = armedPlan ?: mixPlan(current, upcoming, length) ?: return
        if (plan.style == AutoMixStyle.GAPLESS || plan.fadeMs < MIX_MIN_FADE_MS) return
        if (armedId == null && engine.armMix(upcoming.toPlayerTrack(), plan)) {
            armedId = upcoming.id
            armedPlan = plan
        }
        if (positionMs >= plan.transitionStartMs && length - positionMs >= MIX_MIN_FADE_MS) startMix(minOf(plan.fadeMs, length - positionMs))
    }

    private fun startMix(fadeMs: Long) {
        if (!_isPlaying.value || fadedGeneration == loadGeneration) return
        fadedGeneration = loadGeneration
        engine.fadeIntoNextLoad(fadeMs / 1000f)
        next()
    }

    override fun onMixPoint() {
        val plan = armedPlan ?: return
        if (!options().autoMix || _repeatMode.value == RepeatMode.ONE || _sleepAtSongEnd.value) return
        if (_queue.value.getOrNull(_currentIndex.value + 1)?.id != armedId) return
        startMix(plan.fadeMs)
    }

    private fun resetSmartShuffle() {
        shuffled = false
        smartTransitions = 0
        smartJob?.cancel()
        _smartPicks.value = emptySet()
    }

    private fun suggestSimilar() {
        val every = options().smartShuffleEvery
        val seed = currentSong?.id ?: return
        if (!shuffled || every <= 0 || seed.isRadioMediaId() || seed.isOutsideYouTube()) return
        smartTransitions++
        if (smartTransitions % every != 0 || smartJob?.isActive == true) return
        smartJob =
            scope.launch {
                val found = similarSongs(seed)
                if (!shuffled || currentSong?.id != seed) return@launch
                val known = _queue.value.mapTo(HashSet()) { it.id } + _smartPicks.value + rejected()
                val pick = ContentPreferences.allowed(found).filter { it.id !in known }.take(SMART_CANDIDATES).randomOrNull() ?: return@launch
                _smartPicks.value += pick.id
                playNext(pick)
            }
    }

    override fun onTrackEnded() {
        if (_sleepAtSongEnd.value) {
            _sleepAtSongEnd.value = false
            engine.pause()
            return
        }
        if (_repeatMode.value == RepeatMode.ONE) playIndex(_currentIndex.value) else next()
    }

    override fun onError(message: String) {
        val current = currentSong
        if (current != null && current.id.isRadioMediaId()) {
            RadioDirectory.invalidate(current.id)
            _error.value = message
            _isBuffering.value = false
            return
        }
        if (current != null && current.id.isOutsideYouTube() && retryOutside(current.id, _positionMs.value > 0L)) {
            val wasActive = _isPlaying.value || _isBuffering.value || Clock.System.now().toEpochMilliseconds() < activeUntilMs
            loadOutside(current, loadGeneration, autoplay = wasActive, fromMs = _positionMs.value)
            return
        }
        _error.value = message
        _isBuffering.value = false
        consecutiveErrors++
        // Skip unplayable tracks, but never loop forever on a dead queue.
        if (consecutiveErrors < 3 && options().skipOnError) next()
    }

    override fun onRemoteNext() = next()

    override fun onRemotePrevious() = previous()

    private companion object {
        const val ERROR_WINDOW_MS = 2_000L
        const val PRELOAD_BEFORE_MS = 45_000L
        const val MIX_PREPARE_MS = 30_000L
        const val MIX_MIN_SONG_MS = 40_000L
        const val MIX_MIN_FADE_MS = 500L
        const val SMART_CANDIDATES = 5
    }
}

fun SongItem.toPlayerTrack(): PlayerTrack =
    PlayerTrack(
        id = id,
        title = title,
        artist = artists.joinToString { it.name },
        album = album?.name,
        artworkUrl = CoverStore.shared.coverFor(album?.id) ?: thumbnail.resizedThumbnail(720),
        durationMs = (duration ?: 0) * 1000L,
    )
