/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 */

package moe.rukamori.archivetune.plex

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexLowDataTest {
    @Test
    fun onlyHeavyFilesAreConverted() {
        assertTrue(PlexLowData.isWorthwhile(PlexFile("/p", 950, 200_000)))
        assertTrue(PlexLowData.isWorthwhile(PlexFile("/p", 320, 200_000)))
        assertFalse(PlexLowData.isWorthwhile(PlexFile("/p", 128, 200_000)))
        assertFalse(PlexLowData.isWorthwhile(PlexFile("/p", null, 200_000)))
        assertFalse(PlexLowData.isWorthwhile(PlexFile("/p", 950, null)))
    }

    @Test
    fun bytesAndTimeMatch() {
        val length = PlexLowData.lengthBytes(durationMs = 240_000, bitrateKbps = 128)
        assertEquals(3_840_000L, length)
        assertEquals("0.000", PlexLowData.offsetSeconds(0, 128))
        assertEquals("120.000", PlexLowData.offsetSeconds(length / 2, 128))
        assertEquals("60.000", PlexLowData.offsetSeconds(1_440_000, 192))
    }

    @Test
    fun bitrateIsReadFromTheFirstFrame() {
        // MPEG-1 layer III, 128 kbps, 44.1 kHz.
        val frame = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00, 0, 0)
        assertEquals(128, PlexLowData.mp3BitrateKbps(frame, frame.size))
        // The same behind a 20-byte ID3 tag.
        val tag = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0, 0, 0, 0, 20) + ByteArray(20)
        assertEquals(128, PlexLowData.mp3BitrateKbps(tag + frame, tag.size + frame.size))
    }

    @Test
    fun otherFormatsAreRefused() {
        val flac = "fLaC".toByteArray() + ByteArray(60)
        assertNull(PlexLowData.mp3BitrateKbps(flac, flac.size))
        val html = "<html>400 Bad Request</html>".toByteArray()
        assertNull(PlexLowData.mp3BitrateKbps(html, html.size))
        assertNull(PlexLowData.mp3BitrateKbps(ByteArray(4), 0))
    }

    @Test
    fun onlyMusicPlaylistsAreKept() {
        fun parse(raw: String) = PlexClient.parsePlaylist(Json.parseToJsonElement(raw).jsonObject)
        val playlist = parse("""{"ratingKey":"42","title":"Auto","playlistType":"audio","composite":"/playlists/42/composite/1"}""")
        assertEquals(PlexPlaylist("42", "Auto", "/playlists/42/composite/1"), playlist)
        assertNull(parse("""{"ratingKey":"43","title":"Films","playlistType":"video"}"""))
    }

    @Test
    fun plexPlaylistIdsAreRecognised() {
        assertTrue(isPlexPlaylistId(PLEX_PLAYLIST_ID_PREFIX + "42"))
        // A generated id holds letters only, even when it starts the same way.
        assertFalse(isPlexPlaylistId("LPplexabcd"))
        assertFalse(isPlexPlaylistId("LPtg42"))
    }
}
