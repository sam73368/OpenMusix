/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.library.InMemoryStorage
import moe.rukamori.archivetune.shared.shazam.MusicRecognitionStore
import moe.rukamori.archivetune.shared.shazam.RecognizedSong
import moe.rukamori.archivetune.shared.shazam.Shazam
import moe.rukamori.archivetune.shared.shazam.ShazamResponseJson
import moe.rukamori.archivetune.shared.shazam.ShazamSignatureGenerator
import moe.rukamori.archivetune.shared.shazam.crc32
import moe.rukamori.archivetune.shared.shazam.toRecognizedSong
import java.util.zip.CRC32
import kotlin.io.encoding.Base64
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicRecognitionTest {
    @Test
    fun crcMatchesJavaImplementation() {
        assertEquals(0xCBF43926.toInt(), crc32("123456789".encodeToByteArray(), 0, 9))
        val data = ByteArray(4096) { (it * 31 + 7).toByte() }
        val reference = CRC32().apply { update(data, 100, 3000) }.value.toInt()
        assertEquals(reference, crc32(data, 100, 3000))
    }

    private fun tone(seconds: Double): ShortArray {
        val rate = 16_000
        return ShortArray((seconds * rate).toInt()) { i ->
            val t = i.toDouble() / rate
            val sweep = 440.0 + 600.0 * (t % 1.0)
            val value = 0.3 * sin(2 * PI * sweep * t) + 0.2 * sin(2 * PI * 1250.0 * t) + 0.15 * sin(2 * PI * 3100.0 * t + t)
            (value * Short.MAX_VALUE).toInt().toShort()
        }
    }

    @Test
    fun signatureHasShazamHeaderAndValidChecksum() {
        val generator = ShazamSignatureGenerator()
        generator.feedPcm16Mono(tone(8.0))
        val signature = assertNotNull(generator.nextSignatureOrNull())
        val prefix = "data:audio/vnd.shazam.sig;base64,"
        assertTrue(signature.uri.startsWith(prefix))
        assertTrue(signature.sampleDurationMs in 3_000L..8_000L)
        val bytes = Base64.decode(signature.uri.removePrefix(prefix))
        fun intAt(offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)
        assertEquals(0xCAFE2580.toInt(), intAt(0))
        assertEquals(bytes.size - 48, intAt(8))
        val reference = CRC32().apply { update(bytes, 8, bytes.size - 8) }.value.toInt()
        assertEquals(reference, intAt(4))
    }

    @Test
    fun silenceGivesNoSignature() {
        val generator = ShazamSignatureGenerator()
        generator.feedPcm16Mono(ShortArray(100))
        assertNull(generator.nextSignatureOrNull())
    }

    @Test
    fun responseMapsToRecognizedSong() {
        val body =
            """
            {"tagid":"tag-1","matches":[{"id":"123"}],"track":{"key":"123","title":"Les autres c'est nous","subtitle":"Bigflo & Oli",
            "images":{"coverart":"https://img/cover.jpg","coverarthq":"https://img/hq.jpg"},"genres":{"primary":"Hip-hop"},
            "url":"https://www.shazam.com/track/123","isrc":"FR123",
            "sections":[{"type":"SONG","metadata":[{"title":"Album","text":"La cour des grands"},{"title":"Released","text":"2018"},{"title":"Label","text":"Polydor"}]},
            {"type":"LYRICS","text":["Ligne un","Ligne deux"]}]}}
            """.trimIndent()
        val response = Json { ignoreUnknownKeys = true }.decodeFromString(ShazamResponseJson.serializer(), body)
        val result = assertNotNull(with(Shazam) { response.toResult() })
        val song = result.toRecognizedSong(42L)
        assertEquals("Les autres c'est nous", song.title)
        assertEquals("Bigflo & Oli", song.artist)
        assertEquals("La cour des grands", song.album)
        assertEquals("2018", song.releaseDate)
        assertEquals("Polydor", song.label)
        assertEquals("Hip-hop", song.genre)
        assertEquals(listOf("Ligne un", "Ligne deux"), song.lyrics)
        assertEquals("Les autres c'est nous Bigflo & Oli", song.searchQuery)
        assertEquals(42L, song.recognizedAt)
    }

    @Test
    fun historyDedupesAndPersists() {
        val storage = InMemoryStorage()
        val store = MusicRecognitionStore(storage)
        repeat(60) { store.add(RecognizedSong(trackId = "id$it", title = "T$it", artist = "A")) }
        assertEquals(MusicRecognitionStore.HISTORY_LIMIT, store.history.value.size)
        store.add(RecognizedSong(trackId = "id30", title = "T30", artist = "A"))
        assertEquals("id30", store.history.value.first().trackId)
        assertEquals(1, store.history.value.count { it.trackId == "id30" })
        val reloaded = MusicRecognitionStore(storage)
        assertEquals(store.history.value, reloaded.history.value)
        reloaded.remove(reloaded.history.value.first())
        assertTrue(reloaded.history.value.none { it.trackId == "id30" })
    }
}
