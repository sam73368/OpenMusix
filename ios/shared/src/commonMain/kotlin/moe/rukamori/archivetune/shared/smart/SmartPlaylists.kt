/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.smart

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.library.SavedSong
import moe.rukamori.archivetune.shared.stats.ListenEvent
import kotlin.random.Random

enum class SmartSort(
    val label: String,
) {
    RECENTLY_ADDED("Ajoutés récemment"),
    MOST_PLAYED("Les plus écoutés"),
    LEAST_PLAYED("Les moins écoutés"),
    NOT_HEARD_FOR_LONGEST("Les plus oubliés"),
    RANDOM("Aléatoire"),
    TITLE("Titre A–Z"),
}

enum class LikedFilter(
    val label: String,
) {
    ANY("Tous"),
    LIKED("Aimés seulement"),
    NOT_LIKED("Non aimés"),
}

enum class PlayFilter(
    val label: String,
) {
    ANY("Tous"),
    NEVER("Jamais écoutés"),
    PLAYED("Déjà écoutés"),
}

@Serializable
data class SmartRule(
    val id: String,
    val name: String,
    val liked: LikedFilter = LikedFilter.ANY,
    val plays: PlayFilter = PlayFilter.ANY,
    val idleDays: Int = 0,
    val minPlays: Int = 0,
    val addedWithinDays: Int = 0,
    val allowExplicit: Boolean = true,
    val sort: SmartSort = SmartSort.RECENTLY_ADDED,
    val limit: Int = 0,
    val preset: Boolean = false,
    val description: String = "",
)

data class SongPlayStat(
    val plays: Int,
    val lastPlayed: Long,
)

data class SmartSource(
    val song: SavedSong,
    val liked: Boolean,
    val order: Int,
)

object SmartPlaylists {
    private const val DAY_MS = 24L * 60 * 60 * 1000

    val presets: List<SmartRule> =
        listOf(
            SmartRule(
                id = "preset_rediscover",
                name = "Redécouvertes",
                description = "Titres aimés que tu n'as pas écoutés depuis 3 mois, les plus oubliés en premier",
                liked = LikedFilter.LIKED,
                idleDays = 90,
                sort = SmartSort.NOT_HEARD_FOR_LONGEST,
                limit = 50,
                preset = true,
            ),
            SmartRule(
                id = "preset_never_played",
                name = "Jamais écoutés",
                description = "Titres de ta bibliothèque que tu n'as jamais écoutés (100 au hasard)",
                plays = PlayFilter.NEVER,
                sort = SmartSort.RANDOM,
                limit = 100,
                preset = true,
            ),
            SmartRule(
                id = "preset_recently_added",
                name = "Ajoutés ce mois-ci",
                description = "Tout ce qui a été ajouté à ta bibliothèque ces 30 derniers jours",
                addedWithinDays = 30,
                sort = SmartSort.RECENTLY_ADDED,
                preset = true,
            ),
            SmartRule(
                id = "preset_obsessed",
                name = "En boucle",
                description = "Titres écoutés 5 fois ou plus, les plus écoutés en premier",
                plays = PlayFilter.PLAYED,
                minPlays = 5,
                sort = SmartSort.MOST_PLAYED,
                limit = 50,
                preset = true,
            ),
            SmartRule(
                id = "preset_liked_unheard",
                name = "Aimés mais jamais écoutés",
                description = "Titres que tu as aimés sans jamais les écouter ici",
                liked = LikedFilter.LIKED,
                plays = PlayFilter.NEVER,
                sort = SmartSort.RANDOM,
                preset = true,
            ),
        )

    fun library(
        liked: List<SavedSong>,
        downloaded: List<SavedSong>,
    ): List<SmartSource> {
        val likedIds = liked.mapTo(HashSet()) { it.id }
        val out = LinkedHashMap<String, SmartSource>()
        liked.forEachIndexed { index, song -> out[song.id] = SmartSource(song, true, index) }
        downloaded.forEachIndexed { index, song ->
            val existing = out[song.id]
            if (existing == null) {
                out[song.id] = SmartSource(song, song.id in likedIds, liked.size + index)
            } else if (existing.song.addedAt == 0L && song.addedAt > 0L) {
                out[song.id] = existing.copy(song = existing.song.copy(addedAt = song.addedAt))
            }
        }
        return out.values.toList()
    }

    fun stats(events: List<ListenEvent>): Map<String, SongPlayStat> {
        val out = HashMap<String, SongPlayStat>()
        events.forEach { event ->
            val atMs = event.at * 1000
            val current = out[event.id]
            out[event.id] = SongPlayStat((current?.plays ?: 0) + 1, maxOf(current?.lastPlayed ?: 0L, atMs))
        }
        return out
    }

    fun evaluate(
        rule: SmartRule,
        songs: List<SmartSource>,
        stats: Map<String, SongPlayStat>,
        now: Long,
        random: Random = Random.Default,
    ): List<SavedSong> {
        val idleBefore = now - rule.idleDays * DAY_MS
        val addedAfter = now - rule.addedWithinDays * DAY_MS
        val filtered =
            songs.filter { source ->
                val song = source.song
                if (!rule.allowExplicit && song.explicit) return@filter false
                when (rule.liked) {
                    LikedFilter.ANY -> Unit
                    LikedFilter.LIKED -> if (!source.liked) return@filter false
                    LikedFilter.NOT_LIKED -> if (source.liked) return@filter false
                }
                val stat = stats[song.id]
                val played = stat != null && stat.plays > 0
                when (rule.plays) {
                    PlayFilter.ANY -> Unit
                    PlayFilter.NEVER -> if (played) return@filter false
                    PlayFilter.PLAYED -> if (!played) return@filter false
                }
                if (rule.minPlays > 0 && (stat?.plays ?: 0) < rule.minPlays) return@filter false
                if (rule.idleDays > 0 && (stat == null || stat.lastPlayed > idleBefore)) return@filter false
                if (rule.addedWithinDays > 0 && source.song.addedAt < addedAfter) return@filter false
                true
            }
        val sorted =
            when (rule.sort) {
                SmartSort.RECENTLY_ADDED -> filtered.sortedWith(compareByDescending<SmartSource> { it.song.addedAt }.thenBy { it.order })
                SmartSort.MOST_PLAYED -> filtered.sortedByDescending { stats[it.song.id]?.plays ?: 0 }
                SmartSort.LEAST_PLAYED -> filtered.sortedBy { stats[it.song.id]?.plays ?: 0 }
                SmartSort.NOT_HEARD_FOR_LONGEST -> filtered.sortedBy { stats[it.song.id]?.lastPlayed ?: Long.MIN_VALUE }
                SmartSort.RANDOM -> filtered.shuffled(random)
                SmartSort.TITLE -> filtered.sortedBy { it.song.title.lowercase() }
            }.map { it.song }
        return if (rule.limit > 0) sorted.take(rule.limit) else sorted
    }
}

class SmartPlaylistStore(
    private val storage: KeyValueStorage,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(SmartRule.serializer())

    private val _custom =
        MutableStateFlow(storage.get(KEY)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() } ?: emptyList())
    val custom: StateFlow<List<SmartRule>> = _custom.asStateFlow()

    fun all(): List<SmartRule> = SmartPlaylists.presets + _custom.value

    fun rule(id: String): SmartRule? = all().firstOrNull { it.id == id }

    fun save(rule: SmartRule) {
        val cleaned = rule.copy(preset = false, name = rule.name.trim().ifEmpty { "Playlist intelligente" })
        val list = _custom.value
        persist(if (list.any { it.id == cleaned.id }) list.map { if (it.id == cleaned.id) cleaned else it } else list + cleaned)
    }

    fun delete(id: String) = persist(_custom.value.filterNot { it.id == id })

    fun replaceAll(rules: List<SmartRule>) = persist(rules.filterNot { it.preset })

    private fun persist(next: List<SmartRule>) {
        _custom.value = next
        storage.set(KEY, json.encodeToString(serializer, next))
    }

    companion object {
        const val KEY = "openmusix.smartplaylists.v1"

        var shared: SmartPlaylistStore = SmartPlaylistStore(InMemoryStorage())
    }
}
