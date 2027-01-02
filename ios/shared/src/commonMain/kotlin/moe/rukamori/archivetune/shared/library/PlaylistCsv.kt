/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.library

import moe.rukamori.archivetune.innertube.models.SongItem

object PlaylistCsv {
    private val header = listOf("Title", "Artist", "Album", "Media ID")
    private val formulaPrefixes = setOf('=', '+', '-', '@')
    private const val FORBIDDEN = "\\/:*?\"<>|"
    private const val MAX_NAME = 96

    fun fileName(title: String): String {
        val cleaned = title.trim().map { if (it in FORBIDDEN || it.isISOControl()) '_' else it }.joinToString("").take(MAX_NAME)
        val safe = if (cleaned.lastOrNull()?.isHighSurrogate() == true) cleaned.dropLast(1) else cleaned
        return safe.trimEnd('.', ' ').ifBlank { "playlist" } + ".csv"
    }

    fun content(songs: List<SongItem>): String =
        buildString {
            append('\uFEFF')
            row(header)
            songs.forEach { song -> row(listOf(song.title, song.artists.joinToString("; ") { it.name }, song.album?.name.orEmpty(), song.id)) }
        }

    private fun StringBuilder.row(values: List<String>) {
        values.forEachIndexed { index, value ->
            if (index > 0) append(',')
            val first = value.firstOrNull { !it.isWhitespace() }
            append('"')
            if (first != null && first in formulaPrefixes) append('\'')
            append(value.replace("\"", "\"\""))
            append('"')
        }
        append("\r\n")
    }
}

fun visiblePlaylists(
    data: LibraryData,
    tagId: String?,
    showHidden: Boolean,
): List<SavedPlaylist> {
    val tag = data.playlistTags.firstOrNull { it.id == tagId }
    return data.allPlaylists().filter { playlist ->
        (playlist.id in data.hiddenPlaylists) == (showHidden && data.hiddenPlaylists.isNotEmpty()) &&
            (tag == null || playlist.id in tag.playlistIds)
    }
}
