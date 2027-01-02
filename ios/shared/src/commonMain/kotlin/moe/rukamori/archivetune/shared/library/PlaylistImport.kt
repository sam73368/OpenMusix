/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.library

import moe.rukamori.archivetune.innertube.SearchFilter
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.search.YouTubeSearch

/** Playlist files of Android (CSV and M3U) and links of YouTube Music playlists. */
object PlaylistImport {
    data class Line(
        val title: String,
        val artist: String = "",
        val id: String? = null,
    )

    private val videoId = Regex("^[A-Za-z0-9_-]{11}$")
    private val idInLink = Regex("(?:[?&]v=|youtu\\.be/)([A-Za-z0-9_-]{11})")
    private val listInLink = Regex("[?&]list=([A-Za-z0-9_-]+)")
    private val bareList = Regex("^(?:VL)?(?:PL|RD|OLAK|UU|FL)[A-Za-z0-9_-]{8,}$")
    private val titles = setOf("title", "tracktitle", "songtitle", "trackname", "titre")
    private val artists = setOf("artist", "artists", "artistname", "artistnames", "artiste")
    private val ids = setOf("mediaid", "videoid", "id")

    fun playlistId(link: String): String? {
        val text = link.trim()
        return listInLink.find(text)?.groupValues?.get(1) ?: text.takeIf { bareList.matches(it) }?.removePrefix("VL")
    }

    fun parse(content: String): List<Line> {
        val text = content.removePrefix("\uFEFF")
        val isM3u = text.trimStart().startsWith("#EXTM3U") || text.lineSequence().any { it.startsWith("#EXTINF:") }
        return if (isM3u) m3u(text) else csv(text)
    }

    private fun m3u(text: String): List<Line> {
        val lines = mutableListOf<Line>()
        var info: String? = null
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            when {
                line.startsWith("#EXTINF:") -> info = line.substringAfter(',', "").trim()
                line.startsWith("#") -> Unit
                else -> {
                    val id = idInLink.find(line)?.groupValues?.get(1)
                    val name = info?.takeIf { it.isNotEmpty() } ?: line.substringAfterLast('/').substringBeforeLast('.')
                    val artist = name.substringBefore(" - ", "").trim()
                    val title = if (artist.isEmpty()) name else name.substringAfter(" - ").trim()
                    if (title.isNotEmpty()) lines += Line(title, artist, id)
                    info = null
                }
            }
        }
        return lines
    }

    private fun csv(text: String): List<Line> {
        val rows = rows(text)
        val header = rows.firstOrNull()?.map { cell -> cell.lowercase().filter { it.isLetterOrDigit() } } ?: return emptyList()
        val titleAt = header.indexOfFirst { it in titles }
        val artistAt = header.indexOfFirst { it in artists }
        val named = titleAt >= 0 && artistAt >= 0
        val idAt = if (named) header.indexOfFirst { it in ids } else -1
        return rows.drop(if (named) 1 else 0).mapNotNull { row ->
            val title = row.getOrNull(if (named) titleAt else 0).orEmpty().cell()
            if (title.isEmpty()) return@mapNotNull null
            Line(
                title = title,
                artist = row.getOrNull(if (named) artistAt else 1).orEmpty().cell(),
                id = row.getOrNull(idAt)?.cell()?.takeIf { videoId.matches(it) },
            )
        }
    }

    /** The export puts an apostrophe before =, +, - and @ so that spreadsheets do not run them. */
    private fun String.cell(): String {
        val value = trim()
        return if (value.length > 1 && value[0] == '\'' && value[1] in "=+-@") value.drop(1) else value
    }

    private fun rows(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var at = 0

        fun endRow() {
            row += cell.toString()
            cell.clear()
            if (row.any { it.isNotBlank() }) rows += row
            row = mutableListOf()
        }
        while (at < text.length) {
            val char = text[at]
            when {
                quoted && char == '"' && text.getOrNull(at + 1) == '"' -> {
                    cell.append('"')
                    at++
                }
                char == '"' -> quoted = !quoted
                quoted -> cell.append(char)
                char == ',' -> {
                    row += cell.toString()
                    cell.clear()
                }
                char == '\n' -> endRow()
                char != '\r' -> cell.append(char)
            }
            at++
        }
        endRow()
        return rows
    }

    /** The song of [line] on YouTube Music: found by its id when the file has one, otherwise searched. */
    suspend fun find(line: Line): SongItem? {
        val query = listOf(line.title, line.artist.replace(';', ' ')).joinToString(" ").trim()
        val found =
            YouTubeSearch
                .search(query, SearchFilter.FILTER_SONG)
                .getOrNull()
                ?.items
                .orEmpty()
                .filterIsInstance<SongItem>()
        if (line.id == null) return found.firstOrNull()
        return found.firstOrNull { it.id == line.id }
            ?: SongItem(
                id = line.id,
                title = line.title,
                artists = line.artist.split(';').map { it.trim() }.filter { it.isNotEmpty() }.map { Artist(it, null) },
                thumbnail = "https://i.ytimg.com/vi/${line.id}/hqdefault.jpg",
            )
    }
}
