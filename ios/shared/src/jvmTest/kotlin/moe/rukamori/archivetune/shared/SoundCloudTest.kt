/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import moe.rukamori.archivetune.shared.soundcloud.SoundCloud
import moe.rukamori.archivetune.shared.soundcloud.SoundCloudFormat
import moe.rukamori.archivetune.shared.soundcloud.SoundCloudPublisher
import moe.rukamori.archivetune.shared.soundcloud.SoundCloudTrack
import moe.rukamori.archivetune.shared.soundcloud.SoundCloudTranscoding
import moe.rukamori.archivetune.shared.soundcloud.SoundCloudUser
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SoundCloudTest {
    private fun entry(
        name: String,
        protocol: String,
        mime: String,
        snipped: Boolean = false,
    ) = SoundCloudTranscoding("https://api-v2.soundcloud.com/$name", snipped, SoundCloudFormat(protocol, mime))

    @Test
    fun clientIdIsReadFromTheWebPlayer() {
        val id = "a".repeat(32)
        assertEquals(id, SoundCloud.findClientId("""x={client_id:"$id",env:"production"}"""))
        assertNull(SoundCloud.findClientId("client_id:short"))
    }

    @Test
    fun plainStreamsOnly() {
        val encrypted = entry("a", "ctr-encrypted-hls", "audio/mp4")
        val opus = entry("b", "hls", "audio/ogg; codecs=opus")
        val hlsMp3 = entry("c", "hls", "audio/mpeg")
        val hlsAac = entry("d", "hls", "audio/mp4; codecs=mp4a.40.2")
        val progressive = entry("e", "progressive", "audio/mpeg")
        assertEquals(progressive, SoundCloud.pick(listOf(encrypted, opus, hlsMp3, hlsAac, progressive)))
        assertEquals(hlsAac, SoundCloud.pick(listOf(encrypted, opus, hlsMp3, hlsAac)))
        assertNull(SoundCloud.pick(listOf(encrypted, opus, entry("f", "progressive", "audio/mpeg", snipped = true))))
    }

    @Test
    fun tracksBecomeSongs() {
        val track =
            SoundCloudTrack(
                id = 42,
                title = "Titre",
                fullDuration = 185_400,
                artworkUrl = "https://i1.sndcdn.com/artworks-x-large.jpg",
                publisher = SoundCloudPublisher(artist = ""),
                user = SoundCloudUser(1, "Zaz"),
            )
        val song = track.toSongItem()
        assertEquals("soundcloud:42", song.id)
        assertEquals("Zaz", song.artists.single().name)
        assertEquals(185, song.duration)
        assertEquals("https://i1.sndcdn.com/artworks-x-t500x500.jpg", song.thumbnail)
        assertTrue(track.playable)
        assertTrue(song.id.isOutsideYouTube())
        assertFalse(track.copy(policy = "SNIP").playable)
    }
}
