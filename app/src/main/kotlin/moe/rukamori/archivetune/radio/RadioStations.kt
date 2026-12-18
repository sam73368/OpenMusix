/*
 * OpenMusix (2026) — based on ArchiveTune
 * GPL-3.0 License | Contributors: see git history
 *
 * Live radio: the curated list of Québec stations shown in the Radio tab.
 *
 * A station is played through a media id of the form `omradio:<stationId>`
 * (or `omradio:rb:<h|p>:<uuid>` for a station picked from the Radio Browser
 * directory). The media id IS the MediaItem uri: `playback/MusicService`
 * routes the `omradio` scheme to [RadioDataSource], which resolves the
 * current stream address lazily through [RadioStreamResolver] (candidate
 * URLs first, Radio Browser directory as a self-healing fallback). Because
 * the id carries everything needed, a station replayed from history or from
 * a restored queue plays exactly like one tapped in the Radio tab.
 */

package moe.rukamori.archivetune.radio

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import moe.rukamori.archivetune.extensions.ExtraIsMusicVideo
import moe.rukamori.archivetune.extensions.ExtraIsPodcast
import moe.rukamori.archivetune.models.MediaMetadata

const val RADIO_MEDIA_ID_SCHEME = "omradio"
const val RADIO_MEDIA_ID_PREFIX = "$RADIO_MEDIA_ID_SCHEME:"
private const val RADIO_BROWSER_PREFIX = "${RADIO_MEDIA_ID_PREFIX}rb:"

/** True for a live radio station (curated or from the Radio Browser directory). */
fun String?.isRadioMediaId(): Boolean = this?.startsWith(RADIO_MEDIA_ID_PREFIX) == true

/** Artist line shown under every live station (one shared pseudo-artist, so the library gets a single entry). */
const val RADIO_ARTIST_NAME = "Radio en direct"

enum class RadioRegion { MONTREAL, QUEBEC_CITY, REGIONS }

data class RadioStation(
    val id: String,
    val name: String,
    /** Frequency and short description, e.g. "95,1 FM · Info et culture". */
    val subtitle: String,
    val region: RadioRegion,
    /** Candidate stream URLs, tried in order. */
    val streamUrls: List<String>,
    val hls: Boolean = false,
    /** Name searched in the Radio Browser directory when no candidate URL answers. */
    val directoryQuery: String? = null,
    val logoUrl: String? = null,
) {
    val mediaId: String get() = RADIO_MEDIA_ID_PREFIX + id
}

/** A station that came from the Radio Browser directory (search results in the Radio tab). */
data class DirectoryStation(
    val uuid: String,
    val name: String,
    val url: String,
    val hls: Boolean,
    val favicon: String?,
    val city: String?,
    val tags: String?,
    val codec: String?,
    val bitrate: Int,
) {
    val mediaId: String get() = RADIO_BROWSER_PREFIX + (if (hls) "h:" else "p:") + uuid
}

private const val STW = "https://playerservices.streamtheworld.com/api/livestream-redirect/"
private const val RC = "https://rcavliveaudio.akamaized.net/hls/live/"

object RadioStations {
    val all: List<RadioStation> =
        listOf(
            // ---- Montréal
            RadioStation(
                id = "ici-premiere-mtl",
                name = "ICI Première Montréal",
                subtitle = "95,1 FM · Info et culture",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${RC}2006635/P-2QMTL0_MTL/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "ici-musique-mtl",
                name = "ICI Musique Montréal",
                subtitle = "100,7 FM · Musique variée",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${RC}2006979/M-7QMTL0_MTL/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "985-mtl",
                name = "98,5 Montréal",
                subtitle = "98,5 FM · Info et sports",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CHMPFMAAC.aac", "${STW}CHMPFM.mp3"),
                directoryQuery = "98.5 Montreal",
            ),
            RadioStation(
                id = "rouge-mtl",
                name = "Rouge 107,3",
                subtitle = "107,3 FM · Pop adulte",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CITEFMAAC.aac", "${STW}CITEFM.mp3"),
                directoryQuery = "Rouge 107.3",
            ),
            RadioStation(
                id = "energie-mtl",
                name = "Énergie 94,3",
                subtitle = "94,3 FM · Rock et humour",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CKMFFMAAC.aac", "${STW}CKMFFM.mp3"),
                directoryQuery = "Energie 94.3",
            ),
            RadioStation(
                id = "ckoi-mtl",
                name = "CKOI 96,9",
                subtitle = "96,9 FM · Hits et humour",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CKOIFMAAC.aac", "${STW}CKOIFM.mp3"),
                directoryQuery = "CKOI",
            ),
            RadioStation(
                id = "rythme-mtl",
                name = "Rythme 105,7",
                subtitle = "105,7 FM · Succès d'hier et d'aujourd'hui",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CFGLFMAAC.aac", "${STW}CFGLFM.mp3"),
                directoryQuery = "Rythme 105.7",
            ),
            RadioStation(
                id = "chom-mtl",
                name = "CHOM 97,7",
                subtitle = "97,7 FM · Rock (en anglais)",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CHOMFMAAC.aac", "${STW}CHOMFM.mp3"),
                directoryQuery = "CHOM",
            ),
            RadioStation(
                id = "thebeat-mtl",
                name = "The Beat 92,5",
                subtitle = "92,5 FM · Hits (en anglais)",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CKBEFMAAC.aac", "${STW}CKBEFM.mp3"),
                directoryQuery = "The Beat 92.5",
            ),
            RadioStation(
                id = "cibl-mtl",
                name = "CIBL 101,5",
                subtitle = "101,5 FM · Radio communautaire",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "CIBL",
            ),
            RadioStation(
                id = "cism-mtl",
                name = "CISM 89,3",
                subtitle = "89,3 FM · Radio étudiante (UdeM)",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "CISM",
            ),
            // ---- Québec
            RadioStation(
                id = "ici-premiere-qc",
                name = "ICI Première Québec",
                subtitle = "106,3 FM · Info et culture",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${RC}2006953/P-2QQUE0_QUE/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "ici-musique-qc",
                name = "ICI Musique Québec",
                subtitle = "95,3 FM · Musique variée",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${RC}2006650/M-7QQUE0_QUE/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "fm93-qc",
                name = "FM93",
                subtitle = "93,3 FM · Info et opinion",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${STW}CJMFFMAAC.aac", "${STW}CJMFFM.mp3"),
                directoryQuery = "FM93",
            ),
            RadioStation(
                id = "choi-qc",
                name = "CHOI 98,1 Radio X",
                subtitle = "98,1 FM · Opinion et rock",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "CHOI",
            ),
            RadioStation(
                id = "wknd-qc",
                name = "WKND 91,9",
                subtitle = "91,9 FM · Pop",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "WKND",
            ),
            RadioStation(
                id = "ckrl-qc",
                name = "CKRL 89,1",
                subtitle = "89,1 FM · Radio communautaire",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "CKRL",
            ),
            // ---- Ailleurs au Québec
            RadioStation(
                id = "ici-premiere-she",
                name = "ICI Première Estrie",
                subtitle = "Sherbrooke · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006971/P-2QSHE0_SHE/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "ici-premiere-trv",
                name = "ICI Première Mauricie",
                subtitle = "Trois-Rivières · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006974/P-2QTRV0_TRV/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "ici-premiere-sag",
                name = "ICI Première Saguenay–Lac-Saint-Jean",
                subtitle = "Saguenay · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006969/P-2QSAG0_SAG/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "ici-premiere-ott",
                name = "ICI Première Ottawa-Gatineau",
                subtitle = "Gatineau · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006652/P-2OOTT0_OTT/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "ici-premiere-rim",
                name = "ICI Première Bas-Saint-Laurent",
                subtitle = "Rimouski · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006651/P-2QRIM0_RIM/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "ici-premiere-rou",
                name = "ICI Première Abitibi-Témiscamingue",
                subtitle = "Rouyn-Noranda · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006955/P-2QROU0_ROU/master.m3u8"),
                hls = true,
            ),
            RadioStation(
                id = "cfou-trv",
                name = "CFOU 89,1",
                subtitle = "Trois-Rivières · Radio communautaire",
                region = RadioRegion.REGIONS,
                streamUrls = emptyList(),
                directoryQuery = "CFOU",
            ),
            RadioStation(
                id = "cflx-she",
                name = "CFLX 95,5",
                subtitle = "Sherbrooke · Radio communautaire",
                region = RadioRegion.REGIONS,
                streamUrls = emptyList(),
                directoryQuery = "CFLX",
            ),
        )

    private val byId = all.associateBy { it.id }

    fun byId(id: String): RadioStation? = byId[id]

    /** The curated station behind a media id, if any. */
    fun forMediaId(mediaId: String): RadioStation? =
        mediaId.removePrefix(RADIO_MEDIA_ID_PREFIX).takeUnless { mediaId == it }?.let(byId::get)

    /** True when the stream behind this media id is HLS (decides the MediaItem mime type). */
    fun isHls(mediaId: String): Boolean =
        forMediaId(mediaId)?.hls
            ?: mediaId.startsWith("${RADIO_BROWSER_PREFIX}h:")

    /** The Radio Browser uuid behind a directory media id. */
    fun directoryUuid(mediaId: String): String? =
        mediaId
            .takeIf { it.startsWith(RADIO_BROWSER_PREFIX) }
            ?.removePrefix(RADIO_BROWSER_PREFIX)
            ?.substringAfter(':')
            ?.takeIf { it.isNotBlank() }
}

fun radioMediaMetadata(
    mediaId: String,
    name: String,
    artworkUrl: String?,
): MediaMetadata =
    MediaMetadata(
        id = mediaId,
        title = name,
        artists = listOf(MediaMetadata.Artist(id = null, name = RADIO_ARTIST_NAME)),
        duration = -1,
        thumbnailUrl = artworkUrl,
    )

fun RadioStation.toMediaMetadata(artworkUrl: String? = logoUrl): MediaMetadata =
    radioMediaMetadata(mediaId, name, artworkUrl)

fun DirectoryStation.toMediaMetadata(): MediaMetadata =
    radioMediaMetadata(mediaId, name, favicon?.takeIf { it.startsWith("http") })

/**
 * Builds the MediaItem for a live station. Used by the generic
 * `toMediaItem()` extensions too, so history and restored queues keep the
 * HLS mime type and never get a cache key.
 */
fun MediaMetadata.toRadioMediaItem(): MediaItem =
    MediaItem
        .Builder()
        .setMediaId(id)
        .setUri(id)
        .setMimeType(if (RadioStations.isHls(id)) MimeTypes.APPLICATION_M3U8 else null)
        // 45 s behind live: enough margin that a slow segment or a playlist refresh never empties the buffer.
        // Speed fixed at 1x: Media3 would otherwise speed up/slow down the audio to hold that offset.
        .setLiveConfiguration(
            MediaItem.LiveConfiguration
                .Builder()
                .setTargetOffsetMs(45_000)
                .setMinOffsetMs(30_000)
                .setMinPlaybackSpeed(1f)
                .setMaxPlaybackSpeed(1f)
                .build(),
        )
        .setTag(this)
        .setMediaMetadata(
            androidx.media3.common.MediaMetadata
                .Builder()
                .setTitle(title)
                .setSubtitle(artists.joinToString { it.name })
                .setArtist(artists.joinToString { it.name })
                .setArtworkUri(thumbnailUrl?.toUri())
                .setIsPlayable(true)
                .setMediaType(androidx.media3.common.MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                .setExtras(
                    Bundle().apply {
                        putBoolean(ExtraIsMusicVideo, false)
                        putBoolean(ExtraIsPodcast, false)
                    },
                ).build(),
        ).build()
