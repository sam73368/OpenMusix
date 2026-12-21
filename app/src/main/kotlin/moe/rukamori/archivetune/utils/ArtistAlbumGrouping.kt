/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.utils

import moe.rukamori.archivetune.innertube.models.AlbumItem
import moe.rukamori.archivetune.innertube.models.AlbumReleaseType
import java.text.Normalizer
import java.util.Locale

object ArtistAlbumGrouping {
    private val combiningMarks = Regex("""\p{Mn}+""")
    private val nonWordRuns = Regex("""[^\p{L}\p{N}]+""")

    enum class Kind { ALBUMS, LIVE, COMPILATIONS, EPS, SINGLES, OTHER_VERSIONS }

    data class Override(
        val kind: Kind,
        val year: Int?,
    )

    data class Group(
        val kind: Kind,
        val albums: List<AlbumItem>,
    )

    private val liveWords =
        setOf("live", "concert", "unplugged", "tour", "en vivo", "ao vivo", "en direct", "in concert", "symphony orchestra")

    fun isLive(title: String): Boolean {
        val text =
            " " +
                Normalizer
                    .normalize(title, Normalizer.Form.NFD)
                    .replace(combiningMarks, "")
                    .lowercase(Locale.ROOT)
                    .replace(nonWordRuns, " ")
                    .trim() +
                " "
        return liveWords.any { " $it " in text }
    }

    fun kindOf(
        album: AlbumItem,
        overrides: Map<String, Override> = emptyMap(),
    ): Kind =
        overrides[album.id]?.kind ?: when {
            album.releaseType == AlbumReleaseType.SINGLE -> Kind.SINGLES
            album.releaseType == AlbumReleaseType.EP -> Kind.EPS
            isLive(album.title) -> Kind.LIVE
            else -> Kind.ALBUMS
        }

    fun newestFirst(
        albums: List<AlbumItem>,
        overrides: Map<String, Override> = emptyMap(),
    ): List<AlbumItem> =
        albums
            .withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<AlbumItem>> {
                    overrides[it.value.id]?.year ?: it.value.year ?: Int.MIN_VALUE
                }.thenBy { it.index },
            ).map { it.value }
            .map { album ->
                val year = overrides[album.id]?.year
                if (year != null && year != album.year) album.copy(year = year) else album
            }

    fun musicBrainzOverrides(
        albums: List<AlbumItem>,
        entries: List<AlbumKindCatalog.Entry>,
    ): Map<String, Override> {
        val overrides = HashMap<String, Override>()
        for (album in albums) {
            val entry = AlbumKindCatalog.lookup(entries, album.title, album.year) ?: continue
            overrides[album.id] = Override(entry.kind, entry.year ?: album.year)
        }
        return overrides
    }

    fun withEditionBases(
        musicBrainz: Map<String, Override>,
        baseOf: Map<String, AlbumItem>,
    ): Map<String, Override> {
        val overrides = HashMap(musicBrainz)
        baseOf.forEach { (displayId, base) ->
            val baseOverride = musicBrainz[base.id]
            val kind = musicBrainz[displayId]?.kind ?: baseOverride?.kind ?: kindOf(base)
            overrides[displayId] = Override(kind, baseOverride?.year ?: base.year)
        }
        return overrides
    }

    /** Marks bloated editions (see AlbumEditions.isBloated) so [group] puts them last, under "Other versions". */
    fun withOtherVersions(
        overrides: Map<String, Override>,
        otherVersions: List<AlbumItem>,
    ): Map<String, Override> {
        if (otherVersions.isEmpty()) return overrides
        val merged = HashMap(overrides)
        otherVersions.forEach { merged[it.id] = Override(Kind.OTHER_VERSIONS, it.year) }
        return merged
    }

    /** The albums a grouped page shows: edition replacements applied, then the bloated editions appended. */
    fun withEditions(
        albums: List<AlbumItem>,
        replacements: Map<String, AlbumItem>,
        otherVersions: List<AlbumItem>,
    ): List<AlbumItem> = (albums.map { replacements[it.id] ?: it } + otherVersions).distinctBy { it.id }

    fun group(
        albums: List<AlbumItem>,
        overrides: Map<String, Override> = emptyMap(),
    ): List<Group> =
        albums
            .groupBy { kindOf(it, overrides) }
            .map { (kind, items) -> Group(kind, newestFirst(items, overrides)) }
            .sortedBy { it.kind.ordinal }
}
