/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.innertube.models.Album
import moe.rukamori.archivetune.innertube.models.Artist
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.discord.DiscordButton
import moe.rukamori.archivetune.shared.discord.DiscordConfig
import moe.rukamori.archivetune.shared.discord.DiscordLink
import moe.rukamori.archivetune.shared.discord.DiscordPresence
import moe.rukamori.archivetune.shared.discord.DiscordSettings
import moe.rukamori.archivetune.shared.discord.DiscordSource
import moe.rukamori.archivetune.shared.discord.Pkce
import moe.rukamori.archivetune.shared.discord.sha256
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscordTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    @Test
    fun sha256MatchesKnownDigests() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex(sha256(ByteArray(0))))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex(sha256("abc".encodeToByteArray())))
        assertEquals("41edece42d63e8d9bf515a9ba6932e1c20cbc9f5a5d134645adb5db1b9737ea3", hex(sha256(ByteArray(1000) { 'a'.code.toByte() })))
    }

    @Test
    fun pkceChallengeIsBase64UrlWithoutPadding() {
        assertEquals("4Xtix5lnfsR84ZSXoqxQGMnWU1Bq8DzwUgAeakYUbZw", Pkce.challengeFor("dBjftJeZ4CVP-mJ92K9ZbuJ7ZfN6NUMNcGb53fyTnR4"))
        val session = Pkce.create()
        assertTrue(session.verifier.length >= 43)
        assertTrue(DiscordConfig.authorizeUrl(session).contains("code_challenge_method=S256"))
    }

    @Test
    fun redirectIsParsed() {
        val ok = DiscordPresence.parseRedirect("${DiscordConfig.REDIRECT_URI}?code=abc123&state=xyz", "xyz")
        assertEquals("abc123", ok.getOrNull())
        assertTrue(DiscordPresence.parseRedirect("${DiscordConfig.REDIRECT_URI}?code=abc123&state=other", "xyz").isFailure)
        assertTrue(DiscordPresence.parseRedirect("${DiscordConfig.REDIRECT_URI}?error=access_denied&state=xyz", "xyz").isFailure)
    }

    @Test
    fun presencePayloadLooksLikeAndroid() {
        val song =
            SongItem(
                id = "vid123",
                title = "Dommage",
                artists = listOf(Artist("Bigflo & Oli", null)),
                album = Album("La vraie vie", "MPRE1"),
                duration = 200,
                thumbnail = "https://lh3.googleusercontent.com/x=w120-h120",
            )
        val activity = DiscordPresence.activityFor(song, playing = true, positionMs = 20_000L, durationMs = 200_000L, nowMs = 1_000_000L)!!
        assertEquals(980_000L, activity.startMs)
        assertEquals(1_180_000L, activity.endMs)
        val payload = DiscordPresence.payload(activity, "mp:large", "mp:small")
        val entry = payload["activities"]!!.jsonArray[0].jsonObject
        assertEquals("2", entry["type"]!!.jsonPrimitive.content)
        assertEquals("Dommage", entry["details"]!!.jsonPrimitive.content)
        assertEquals("Bigflo & Oli", entry["state"]!!.jsonPrimitive.content)
        assertEquals("https://music.youtube.com/watch?v=vid123", entry["metadata"]!!.jsonObject["button_urls"]!!.jsonArray[0].jsonPrimitive.content)
        assertEquals(0, DiscordPresence.payload(null, null, null)["activities"]!!.jsonArray.size)
        val radio = song.copy(id = "omradio:abc")
        assertNull(DiscordPresence.activityFor(radio, true, 0L, 0L, 0L))
    }

    @Test
    fun customPresentationIsApplied() {
        val song =
            SongItem(
                id = "vid123",
                title = "Dommage",
                artists = listOf(Artist("Bigflo & Oli", "UC1")),
                album = Album("La vraie vie", "MPRE1"),
                duration = 200,
                thumbnail = "https://lh3.googleusercontent.com/x=w120-h120",
            )
        val activity = DiscordPresence.activityFor(song, playing = true, positionMs = 0L, durationMs = 200_000L, nowMs = 1_000_000L)!!
        val settings =
            DiscordSettings(
                nameSource = DiscordSource.ARTIST,
                stateSource = DiscordSource.ALBUM,
                activityType = 3,
                status = "idle",
                largeText = DiscordSource.NONE,
                button1 = DiscordButton("Artiste", DiscordLink.ARTIST),
                button2 = DiscordButton("Mon site", DiscordLink.CUSTOM, "exemple.ca"),
            )
        val payload = DiscordPresence.payload(activity, "mp:large", null, settings)
        assertEquals("idle", payload["status"]!!.jsonPrimitive.content)
        val entry = payload["activities"]!!.jsonArray[0].jsonObject
        assertEquals("3", entry["type"]!!.jsonPrimitive.content)
        assertEquals("Bigflo & Oli", entry["name"]!!.jsonPrimitive.content)
        assertEquals("La vraie vie", entry["state"]!!.jsonPrimitive.content)
        assertNull(entry["assets"]!!.jsonObject["large_text"])
        assertNull(entry["assets"]!!.jsonObject["small_text"])
        val urls = entry["metadata"]!!.jsonObject["button_urls"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("https://music.youtube.com/channel/UC1", "https://exemple.ca"), urls)
        assertEquals(emptyList(), DiscordPresence.buttons(settings.copy(showButtons = false), activity))
    }
}
