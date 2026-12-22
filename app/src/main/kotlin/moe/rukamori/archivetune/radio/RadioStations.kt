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

/** The three tabs (chips) of the Radio screen. */
enum class RadioArea(
    val countryCode: String,
) {
    QUEBEC("CA"),
    CANADA("CA"),
    USA("US"),
}

/**
 * A collapsible section of the Radio screen. A section lists the curated
 * stations whose [RadioStation.region] is this region, then, when
 * [directoryStates] is set, the most listened stations the Radio Browser
 * directory places in those states/provinces (an empty list with
 * [directoryTop] = true means the most listened of the whole country).
 * Directory sections only load when opened.
 */
enum class RadioRegion(
    val area: RadioArea,
    val nameFr: String,
    val nameEn: String,
    val directoryStates: List<String> = emptyList(),
    val directoryTop: Boolean = false,
) {
    // ---- Québec
    MONTREAL(RadioArea.QUEBEC, "Montréal", "Montréal"),
    QUEBEC_CITY(RadioArea.QUEBEC, "Québec (ville)", "Québec City"),
    REGIONS(RadioArea.QUEBEC, "Ailleurs au Québec", "Elsewhere in Québec"),
    QUEBEC_MORE(RadioArea.QUEBEC, "Plus de radios du Québec", "More Québec stations", listOf("Quebec", "Québec")),

    // ---- Canada
    CANADA_FEATURED(RadioArea.CANADA, "Incontournables", "Must-listen"),
    CANADA_TOP(RadioArea.CANADA, "Les plus écoutées au Canada", "Most listened in Canada", directoryTop = true),
    ONTARIO(RadioArea.CANADA, "Ontario", "Ontario", listOf("Ontario")),
    BRITISH_COLUMBIA(RadioArea.CANADA, "Colombie-Britannique", "British Columbia", listOf("British Columbia")),
    ALBERTA(RadioArea.CANADA, "Alberta", "Alberta", listOf("Alberta")),
    MANITOBA(RadioArea.CANADA, "Manitoba", "Manitoba", listOf("Manitoba")),
    SASKATCHEWAN(RadioArea.CANADA, "Saskatchewan", "Saskatchewan", listOf("Saskatchewan")),
    NEW_BRUNSWICK(RadioArea.CANADA, "Nouveau-Brunswick", "New Brunswick", listOf("New Brunswick")),
    NOVA_SCOTIA(RadioArea.CANADA, "Nouvelle-Écosse", "Nova Scotia", listOf("Nova Scotia")),
    PEI(RadioArea.CANADA, "Île-du-Prince-Édouard", "Prince Edward Island", listOf("Prince Edward Island")),
    NEWFOUNDLAND(RadioArea.CANADA, "Terre-Neuve-et-Labrador", "Newfoundland and Labrador", listOf("Newfoundland")),
    TERRITORIES(RadioArea.CANADA, "Territoires du Nord", "Northern territories", listOf("Yukon", "Northwest Territories", "Nunavut")),

    // ---- États-Unis
    USA_FEATURED(RadioArea.USA, "Incontournables", "Must-listen"),
    USA_TOP(RadioArea.USA, "Les plus écoutées aux États-Unis", "Most listened in the US", directoryTop = true),
    US_AL(RadioArea.USA, "Alabama", "Alabama", listOf("Alabama")),
    US_AK(RadioArea.USA, "Alaska", "Alaska", listOf("Alaska")),
    US_AZ(RadioArea.USA, "Arizona", "Arizona", listOf("Arizona")),
    US_AR(RadioArea.USA, "Arkansas", "Arkansas", listOf("Arkansas")),
    US_CA(RadioArea.USA, "Californie", "California", listOf("California")),
    US_NC(RadioArea.USA, "Caroline du Nord", "North Carolina", listOf("North Carolina")),
    US_SC(RadioArea.USA, "Caroline du Sud", "South Carolina", listOf("South Carolina")),
    US_CO(RadioArea.USA, "Colorado", "Colorado", listOf("Colorado")),
    US_CT(RadioArea.USA, "Connecticut", "Connecticut", listOf("Connecticut")),
    US_ND(RadioArea.USA, "Dakota du Nord", "North Dakota", listOf("North Dakota")),
    US_SD(RadioArea.USA, "Dakota du Sud", "South Dakota", listOf("South Dakota")),
    US_DE(RadioArea.USA, "Delaware", "Delaware", listOf("Delaware")),
    US_DC(RadioArea.USA, "District de Columbia", "District of Columbia", listOf("District of Columbia", "Washington DC", "Washington, D.C.")),
    US_FL(RadioArea.USA, "Floride", "Florida", listOf("Florida")),
    US_GA(RadioArea.USA, "Géorgie", "Georgia", listOf("Georgia")),
    US_HI(RadioArea.USA, "Hawaï", "Hawaii", listOf("Hawaii")),
    US_ID(RadioArea.USA, "Idaho", "Idaho", listOf("Idaho")),
    US_IL(RadioArea.USA, "Illinois", "Illinois", listOf("Illinois")),
    US_IN(RadioArea.USA, "Indiana", "Indiana", listOf("Indiana")),
    US_IA(RadioArea.USA, "Iowa", "Iowa", listOf("Iowa")),
    US_KS(RadioArea.USA, "Kansas", "Kansas", listOf("Kansas")),
    US_KY(RadioArea.USA, "Kentucky", "Kentucky", listOf("Kentucky")),
    US_LA(RadioArea.USA, "Louisiane", "Louisiana", listOf("Louisiana")),
    US_ME(RadioArea.USA, "Maine", "Maine", listOf("Maine")),
    US_MD(RadioArea.USA, "Maryland", "Maryland", listOf("Maryland")),
    US_MA(RadioArea.USA, "Massachusetts", "Massachusetts", listOf("Massachusetts")),
    US_MI(RadioArea.USA, "Michigan", "Michigan", listOf("Michigan")),
    US_MN(RadioArea.USA, "Minnesota", "Minnesota", listOf("Minnesota")),
    US_MS(RadioArea.USA, "Mississippi", "Mississippi", listOf("Mississippi")),
    US_MO(RadioArea.USA, "Missouri", "Missouri", listOf("Missouri")),
    US_MT(RadioArea.USA, "Montana", "Montana", listOf("Montana")),
    US_NE(RadioArea.USA, "Nebraska", "Nebraska", listOf("Nebraska")),
    US_NV(RadioArea.USA, "Nevada", "Nevada", listOf("Nevada")),
    US_NH(RadioArea.USA, "New Hampshire", "New Hampshire", listOf("New Hampshire")),
    US_NJ(RadioArea.USA, "New Jersey", "New Jersey", listOf("New Jersey")),
    US_NY(RadioArea.USA, "New York", "New York", listOf("New York")),
    US_NM(RadioArea.USA, "Nouveau-Mexique", "New Mexico", listOf("New Mexico")),
    US_OH(RadioArea.USA, "Ohio", "Ohio", listOf("Ohio")),
    US_OK(RadioArea.USA, "Oklahoma", "Oklahoma", listOf("Oklahoma")),
    US_OR(RadioArea.USA, "Oregon", "Oregon", listOf("Oregon")),
    US_PA(RadioArea.USA, "Pennsylvanie", "Pennsylvania", listOf("Pennsylvania")),
    US_RI(RadioArea.USA, "Rhode Island", "Rhode Island", listOf("Rhode Island")),
    US_TN(RadioArea.USA, "Tennessee", "Tennessee", listOf("Tennessee")),
    US_TX(RadioArea.USA, "Texas", "Texas", listOf("Texas")),
    US_UT(RadioArea.USA, "Utah", "Utah", listOf("Utah")),
    US_VT(RadioArea.USA, "Vermont", "Vermont", listOf("Vermont")),
    US_VA(RadioArea.USA, "Virginie", "Virginia", listOf("Virginia")),
    US_WV(RadioArea.USA, "Virginie-Occidentale", "West Virginia", listOf("West Virginia")),
    US_WA(RadioArea.USA, "Washington (État)", "Washington State", listOf("Washington")),
    US_WI(RadioArea.USA, "Wisconsin", "Wisconsin", listOf("Wisconsin")),
    US_WY(RadioArea.USA, "Wyoming", "Wyoming", listOf("Wyoming")),
    ;

    val hasDirectory: Boolean get() = directoryTop || directoryStates.isNotEmpty()

    fun label(french: Boolean): String = if (french) nameFr else nameEn
}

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
    /** Country searched in the directory when the candidate URLs fail. */
    val countryCode: String get() = region.area.countryCode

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
    val homepage: String? = null,
    val countryCode: String = "",
    /** Votes and recent plays in the directory. */
    val popularity: Int = 0,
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
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "ici-musique-mtl",
                name = "ICI Musique Montréal",
                subtitle = "100,7 FM · Musique variée",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${RC}2006979/M-7QMTL0_MTL/master.m3u8"),
                hls = true,
                logoUrl = "https://cdn-profiles.tunein.com/s1917/images/logod.png",
            ),
            RadioStation(
                id = "985-mtl",
                name = "98,5 Montréal",
                subtitle = "98,5 FM · Info et sports",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CHMPFMAAC.aac", "${STW}CHMPFM.mp3"),
                directoryQuery = "98.5 Montreal",
                logoUrl = "https://cdn-profiles.tunein.com/s12468/images/logod.png",
            ),
            RadioStation(
                id = "rouge-mtl",
                name = "Rouge 107,3",
                subtitle = "107,3 FM · Pop adulte",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CITEFMAAC.aac", "${STW}CITEFM.mp3"),
                directoryQuery = "Rouge 107.3",
                logoUrl = "https://cdn.onlineradiobox.com/img/l/0/11210.v20.png",
            ),
            RadioStation(
                id = "energie-mtl",
                name = "Énergie 94,3",
                subtitle = "94,3 FM · Rock et humour",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CKMFFMAAC.aac", "${STW}CKMFFM.mp3"),
                directoryQuery = "Energie 94.3",
                logoUrl = "https://cdn.onlineradiobox.com/img/l/4/11724.v15.png",
            ),
            RadioStation(
                id = "ckoi-mtl",
                name = "CKOI 96,9",
                subtitle = "96,9 FM · Hits et humour",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CKOIFMAAC.aac", "${STW}CKOIFM.mp3"),
                directoryQuery = "CKOI",
                logoUrl = "https://cdn-profiles.tunein.com/s24774/images/logod.png",
            ),
            RadioStation(
                id = "rythme-mtl",
                name = "Rythme 105,7",
                subtitle = "105,7 FM · Succès d'hier et d'aujourd'hui",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CFGLFMAAC.aac", "${STW}CFGLFM.mp3"),
                directoryQuery = "Rythme 105.7",
                logoUrl = "https://cdn-profiles.tunein.com/s31119/images/logod.jpg",
            ),
            RadioStation(
                id = "chom-mtl",
                name = "CHOM 97,7",
                subtitle = "97,7 FM · Rock (en anglais)",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CHOMFMAAC.aac", "${STW}CHOMFM.mp3"),
                directoryQuery = "CHOM",
                logoUrl = "https://cdn-profiles.tunein.com/s31168/images/logod.png",
            ),
            RadioStation(
                id = "thebeat-mtl",
                name = "The Beat 92,5",
                subtitle = "92,5 FM · Hits (en anglais)",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CKBEFMAAC.aac", "${STW}CKBEFM.mp3"),
                directoryQuery = "The Beat 92.5",
                logoUrl = "https://cdn.onlineradiobox.com/img/l/0/12180.v15.png",
            ),
            RadioStation(
                id = "cibl-mtl",
                name = "CIBL 101,5",
                subtitle = "101,5 FM · Radio communautaire",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "CIBL",
                logoUrl = "https://cdn-profiles.tunein.com/s24677/images/logod.jpg",
            ),
            RadioStation(
                id = "cism-mtl",
                name = "CISM 89,3",
                subtitle = "89,3 FM · Radio étudiante (UdeM)",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "CISM",
                logoUrl = "https://cdn-profiles.tunein.com/s24807/images/logod.png",
            ),
            RadioStation(
                id = "cjad-mtl",
                name = "CJAD 800",
                subtitle = "800 AM · Info et débats (en anglais)",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CJADAMAAC.aac", "${STW}CJADAM.mp3"),
                directoryQuery = "CJAD",
                logoUrl = "https://cdn-profiles.tunein.com/s31204/images/logod.png",
            ),
            RadioStation(
                id = "virgin-mtl",
                name = "Virgin Radio 95,9",
                subtitle = "95,9 FM · Hits (en anglais)",
                region = RadioRegion.MONTREAL,
                streamUrls = listOf("${STW}CJFMFMAAC.aac", "${STW}CJFMFM.mp3"),
                directoryQuery = "Virgin Radio 95.9",
                logoUrl = "https://cdn-profiles.tunein.com/s31213/images/logod.png",
            ),
            RadioStation(
                id = "cbc-one-mtl",
                name = "CBC Radio One Montréal",
                subtitle = "88,5 FM · Info et culture (en anglais)",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "CBC Radio One Montreal",
                logoUrl = "https://cdn-profiles.tunein.com/s25436/images/logod.jpg",
            ),
            RadioStation(
                id = "qub-mtl",
                name = "QUB radio",
                subtitle = "Web · Info et opinion",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "QUB",
                logoUrl = "https://cdn-profiles.tunein.com/s306934/images/logod.jpg",
            ),
            RadioStation(
                id = "ckut-mtl",
                name = "CKUT 90,3",
                subtitle = "90,3 FM · Radio communautaire (McGill)",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "CKUT",
                logoUrl = "https://cdn-radiotime-logos.tunein.com/s31297d.png",
            ),
            RadioStation(
                id = "rvm-mtl",
                name = "Radio Ville-Marie 91,3",
                subtitle = "91,3 FM · Radio spirituelle",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "Radio Ville-Marie",
                logoUrl = "https://cdn-radiotime-logos.tunein.com/s16572d.png",
            ),
            RadioStation(
                id = "rcv-mtl",
                name = "Radio Centre-Ville 102,3",
                subtitle = "102,3 FM · Radio communautaire multilingue",
                region = RadioRegion.MONTREAL,
                streamUrls = emptyList(),
                directoryQuery = "Centre-Ville",
            ),
            // ---- Québec
            RadioStation(
                id = "ici-premiere-qc",
                name = "ICI Première Québec",
                subtitle = "106,3 FM · Info et culture",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${RC}2006953/P-2QQUE0_QUE/master.m3u8"),
                hls = true,
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "ici-musique-qc",
                name = "ICI Musique Québec",
                subtitle = "95,3 FM · Musique variée",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${RC}2006650/M-7QQUE0_QUE/master.m3u8"),
                hls = true,
                logoUrl = "https://cdn-profiles.tunein.com/s1917/images/logod.png",
            ),
            RadioStation(
                id = "fm93-qc",
                name = "FM93",
                subtitle = "93,3 FM · Info et opinion",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${STW}CJMFFMAAC.aac", "${STW}CJMFFM.mp3"),
                directoryQuery = "FM93",
                logoUrl = "https://cdn-profiles.tunein.com/s7732/images/logod.png",
            ),
            RadioStation(
                id = "choi-qc",
                name = "CHOI 98,1 Radio X",
                subtitle = "98,1 FM · Opinion et rock",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "CHOI",
                logoUrl = "https://cdn-profiles.tunein.com/s12492/images/logod.png",
            ),
            RadioStation(
                id = "wknd-qc",
                name = "WKND 91,9",
                subtitle = "91,9 FM · Pop",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "WKND",
                logoUrl = "https://cdn-profiles.tunein.com/s113510/images/logod.png",
            ),
            RadioStation(
                id = "ckrl-qc",
                name = "CKRL 89,1",
                subtitle = "89,1 FM · Radio communautaire",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "CKRL",
                logoUrl = "https://cdn-profiles.tunein.com/s24687/images/logod.jpg",
            ),
            RadioStation(
                id = "rouge-qc",
                name = "Rouge 107,5",
                subtitle = "107,5 FM · Pop adulte",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${STW}CITFFMAAC.aac", "${STW}CITFFM.mp3"),
                directoryQuery = "Rouge 107.5",
                logoUrl = "https://cdn.onlineradiobox.com/img/l/9/11619.v9.png",
            ),
            RadioStation(
                id = "energie-qc",
                name = "Énergie 98,9",
                subtitle = "98,9 FM · Rock et humour",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = listOf("${STW}CHIKFMAAC.aac", "${STW}CHIKFM.mp3"),
                directoryQuery = "Energie 98.9",
                logoUrl = "https://cdn.onlineradiobox.com/img/l/2/11722.v16.png",
            ),
            RadioStation(
                id = "chyz-qc",
                name = "CHYZ 94,3",
                subtitle = "94,3 FM · Radio étudiante (Laval)",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "CHYZ",
                logoUrl = "https://cdn-radiotime-logos.tunein.com/s24676d.png",
            ),
            RadioStation(
                id = "ckia-qc",
                name = "CKIA 88,3",
                subtitle = "88,3 FM · Radio communautaire",
                region = RadioRegion.QUEBEC_CITY,
                streamUrls = emptyList(),
                directoryQuery = "CKIA",
                logoUrl = "https://cdn-profiles.tunein.com/s24773/images/logod.png",
            ),
            // ---- Ailleurs au Québec
            RadioStation(
                id = "ici-premiere-she",
                name = "ICI Première Estrie",
                subtitle = "Sherbrooke · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006971/P-2QSHE0_SHE/master.m3u8"),
                hls = true,
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "ici-premiere-trv",
                name = "ICI Première Mauricie",
                subtitle = "Trois-Rivières · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006974/P-2QTRV0_TRV/master.m3u8"),
                hls = true,
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "ici-premiere-sag",
                name = "ICI Première Saguenay–Lac-Saint-Jean",
                subtitle = "Saguenay · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006969/P-2QSAG0_SAG/master.m3u8"),
                hls = true,
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "ici-premiere-ott",
                name = "ICI Première Ottawa-Gatineau",
                subtitle = "Gatineau · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006652/P-2OOTT0_OTT/master.m3u8"),
                hls = true,
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "ici-premiere-rim",
                name = "ICI Première Bas-Saint-Laurent",
                subtitle = "Rimouski · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006651/P-2QRIM0_RIM/master.m3u8"),
                hls = true,
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "ici-premiere-rou",
                name = "ICI Première Abitibi-Témiscamingue",
                subtitle = "Rouyn-Noranda · Info et culture",
                region = RadioRegion.REGIONS,
                streamUrls = listOf("${RC}2006955/P-2QROU0_ROU/master.m3u8"),
                hls = true,
                logoUrl = "https://www.google.com/s2/favicons?domain=ici.radio-canada.ca&sz=128",
            ),
            RadioStation(
                id = "cfou-trv",
                name = "CFOU 89,1",
                subtitle = "Trois-Rivières · Radio communautaire",
                region = RadioRegion.REGIONS,
                streamUrls = emptyList(),
                directoryQuery = "CFOU",
                logoUrl = "https://cdn-profiles.tunein.com/s7693/images/logod.jpg",
            ),
            RadioStation(
                id = "cflx-she",
                name = "CFLX 95,5",
                subtitle = "Sherbrooke · Radio communautaire",
                region = RadioRegion.REGIONS,
                streamUrls = emptyList(),
                directoryQuery = "CFLX",
                logoUrl = "https://cdn-radiotime-logos.tunein.com/s12503d.png",
            ),
            // ---- Canada
            RadioStation(
                id = "cbc-one-tor",
                name = "CBC Radio One Toronto",
                subtitle = "99,1 FM · Info et culture (en anglais)",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "CBC Radio One Toronto",
                logoUrl = "https://cdn-profiles.tunein.com/s20305/images/logod.jpg",
            ),
            RadioStation(
                id = "cbc-music",
                name = "CBC Music",
                subtitle = "Musique canadienne (en anglais)",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "CBC Music",
                logoUrl = "https://cdn-profiles.tunein.com/s66855/images/logod.png",
            ),
            RadioStation(
                id = "cbc-one-van",
                name = "CBC Radio One Vancouver",
                subtitle = "88,1 FM · Info et culture (en anglais)",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "CBC Radio One Vancouver",
                logoUrl = "https://cdn-profiles.tunein.com/s31104/images/logod.jpg",
            ),
            RadioStation(
                id = "jazzfm-tor",
                name = "JAZZ.FM91",
                subtitle = "Toronto · Jazz",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "Jazz FM 91",
                logoUrl = "https://cdn-profiles.tunein.com/s31229/images/logod.jpg",
            ),
            RadioStation(
                id = "chfi-tor",
                name = "CHFI 98,1",
                subtitle = "Toronto · Pop adulte",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "CHFI",
                logoUrl = "https://cdn-radiotime-logos.tunein.com/s31160d.png",
            ),
            RadioStation(
                id = "virgin-tor",
                name = "Virgin Radio 99,9",
                subtitle = "Toronto · Hits",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "Virgin Radio 99.9",
                logoUrl = "https://cdn.onlineradiobox.com/img/l/1/11071.v15.png",
            ),
            RadioStation(
                id = "cknw-van",
                name = "CKNW 980",
                subtitle = "Vancouver · Info et débats",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "CKNW",
                logoUrl = "https://cdn-profiles.tunein.com/s31271/images/logod.jpg",
            ),
            RadioStation(
                id = "cfra-ott",
                name = "CFRA 580",
                subtitle = "Ottawa · Info et débats",
                region = RadioRegion.CANADA_FEATURED,
                streamUrls = listOf("${STW}CFRAAMAAC.aac", "${STW}CFRAAM.mp3"),
                directoryQuery = "CFRA",
                logoUrl = "https://cdn-profiles.tunein.com/s31140/images/logod.png",
            ),
            // ---- États-Unis
            RadioStation(
                id = "kexp-sea",
                name = "KEXP 90,3",
                subtitle = "Seattle · Indie et découvertes",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://kexp.streamguys1.com/kexp160.aac"),
                directoryQuery = "KEXP",
                logoUrl = "https://cdn-profiles.tunein.com/s32537/images/logod.png",
            ),
            RadioStation(
                id = "wnyc-nyc",
                name = "WNYC 93,9",
                subtitle = "New York · Info (NPR)",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://fm939.wnyc.org/wnycfm"),
                directoryQuery = "WNYC",
                logoUrl = "https://cdn-profiles.tunein.com/s21606/images/logod.png",
            ),
            RadioStation(
                id = "wqxr-nyc",
                name = "WQXR 105,9",
                subtitle = "New York · Classique",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://stream.wqxr.org/wqxr"),
                directoryQuery = "WQXR",
                logoUrl = "https://cdn-profiles.tunein.com/s27729/images/logod.png",
            ),
            RadioStation(
                id = "kcrw-la",
                name = "KCRW 89,9",
                subtitle = "Los Angeles · Musique éclectique et info",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://kcrw.streamguys1.com/kcrw_192k_mp3_on_air"),
                directoryQuery = "KCRW",
                logoUrl = "https://cdn-profiles.tunein.com/s32152/images/logod.png",
            ),
            RadioStation(
                id = "kqed-sf",
                name = "KQED 88,5",
                subtitle = "San Francisco · Info (NPR)",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://streams.kqed.org/kqedradio"),
                directoryQuery = "KQED",
                logoUrl = "https://cdn-profiles.tunein.com/s34804/images/logod.png",
            ),
            RadioStation(
                id = "wwoz-nola",
                name = "WWOZ 90,7",
                subtitle = "La Nouvelle-Orléans · Jazz et blues",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://wwoz-sc.streamguys1.com/wwoz-hi.mp3"),
                directoryQuery = "WWOZ",
                logoUrl = "https://cdn-profiles.tunein.com/s23833/images/logod.jpg",
            ),
            RadioStation(
                id = "wbgo-nwk",
                name = "WBGO 88,3",
                subtitle = "Newark · Jazz",
                region = RadioRegion.USA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "WBGO",
                logoUrl = "https://cdn-profiles.tunein.com/s27437/images/logod.jpg",
            ),
            RadioStation(
                id = "wfuv-nyc",
                name = "WFUV 90,7",
                subtitle = "New York · Rock adulte",
                region = RadioRegion.USA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "WFUV",
                logoUrl = "https://cdn-profiles.tunein.com/s28907/images/logod.png",
            ),
            RadioStation(
                id = "kutx-aus",
                name = "KUTX 98,9",
                subtitle = "Austin · Musique d'Austin",
                region = RadioRegion.USA_FEATURED,
                streamUrls = emptyList(),
                directoryQuery = "KUTX",
                logoUrl = "https://cdn-profiles.tunein.com/s32961/images/logod.png",
            ),
            RadioStation(
                id = "radioparadise",
                name = "Radio Paradise",
                subtitle = "Californie · Web, rock éclectique",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://stream.radioparadise.com/aac-320"),
                directoryQuery = "Radio Paradise",
                logoUrl = "https://cdn-profiles.tunein.com/s13606/images/logod.png",
            ),
            RadioStation(
                id = "somafm-groove",
                name = "SomaFM Groove Salad",
                subtitle = "San Francisco · Web, ambient et downtempo",
                region = RadioRegion.USA_FEATURED,
                streamUrls = listOf("https://ice1.somafm.com/groovesalad-128-mp3"),
                directoryQuery = "Groove Salad",
                logoUrl = "https://cdn-profiles.tunein.com/s2591/images/logod.png",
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
