/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.library.LibraryStore
import moe.rukamori.archivetune.shared.lyrics.LrcParser
import moe.rukamori.archivetune.shared.lyrics.LyricLine
import moe.rukamori.archivetune.shared.lyrics.Lyrics
import moe.rukamori.archivetune.shared.lyrics.LyricsRepository
import moe.rukamori.archivetune.shared.lyrics.asLrc
import moe.rukamori.archivetune.shared.settings.ContentPreferences
import moe.rukamori.archivetune.shared.settings.SettingsStore
import moe.rukamori.archivetune.shared.ui.screens.AppReleases
import kotlin.test.Test
import kotlin.test.assertEquals

class LyricsToolsTest {
    private val song = SongItem(id = "abc", title = "Titre", artists = listOf(Artist("Someone", null)), thumbnail = "", explicit = true)

    @Test
    fun writtenLyricsAndTheirOffsetAreKept() =
        runBlocking {
            val storage = InMemoryStorage()
            val first = LyricsRepository(storage = storage)
            first.keep(song, Lyrics.Plain("Une ligne"))
            first.setOffsetMs(song, -500)
            val reopened = LyricsRepository(storage = storage)
            assertEquals(Lyrics.Plain("Une ligne"), reopened.lyricsFor(song))
            assertEquals(-500, reopened.offsetMs(song))
            reopened.setOffsetMs(song, 0)
            assertEquals(0, LyricsRepository(storage = storage).offsetMs(song))
        }

    @Test
    fun exportedLyricsReadTheSame() {
        val lines = listOf(LyricLine(1_230, "Un"), LyricLine(754_560, "Deux"))
        assertEquals(lines, LrcParser.parse(Lyrics.Synced(lines).asLrc()))
    }

    @Test
    fun contentSettingsReachYouTube() {
        val settings = SettingsStore(InMemoryStorage())
        try {
            settings.update { it.copy(hideExplicit = true, contentCountry = "FR") }
            assertEquals("FR", YouTube.innerTube.locale.gl)
            assertEquals(emptyList(), ContentPreferences.allowed(listOf(song)))
        } finally {
            settings.update { it.copy(hideExplicit = false, contentCountry = "CA") }
        }
        assertEquals(listOf(song), ContentPreferences.allowed(listOf(song)))
    }

    @Test
    fun onlyANewLikeIsAnnounced() {
        val liked = mutableListOf<String>()
        val library = LibraryStore(InMemoryStorage()) { liked += it.id }
        library.toggleLike(song)
        library.toggleLike(song)
        assertEquals(listOf("abc"), liked)
    }

    @Test
    fun releaseNotesAreCleaned() {
        val releases = AppReleases.parse("""[{"tag_name":"v29.3","body":"## Nouveau\n- **Playlists** ici\n\n| a | b |"},{"tag_name":"play-car-3","body":"x"}]""")
        assertEquals(listOf("v29.3"), releases.map { it.tag })
        assertEquals(listOf("Nouveau", "• Playlists ici"), releases.single().lines)
    }
}
