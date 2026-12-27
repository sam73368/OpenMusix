/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.innertube.models.response.GetSearchSuggestionsResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Rows copied from real answers. YouTube keeps a visitor on one layout, so both must be read. */
@OptIn(ExperimentalSerializationApi::class)
class SearchSuggestionsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }

    private val query =
        """{"searchSuggestionRenderer":{"suggestion":{"runs":[{"text":"marjo","bold":true},{"text":"rie taylor swift"}]},"navigationEndpoint":{"searchEndpoint":{"query":"marjorie taylor swift"}},"icon":{"iconType":"SEARCH"}}}"""

    private val song =
        """{"musicResponsiveListItemRenderer":{"thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://yt3.googleusercontent.com/x=w120-h120","width":120,"height":120}]},"thumbnailCrop":"MUSIC_THUMBNAIL_CROP_UNSPECIFIED","thumbnailScale":"MUSIC_THUMBNAIL_SCALE_ASPECT_FIT"}},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"marjorie","navigationEndpoint":{"watchEndpoint":{"videoId":"NVbdhwUgwmQ"}}}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Titre"},{"text":" • "},{"text":"Taylor Swift","navigationEndpoint":{"browseEndpoint":{"browseId":"UCPC0L1d253x-KuMNwa05TpA","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}}]}}}],"playlistItemData":{"videoId":"NVbdhwUgwmQ"},"navigationEndpoint":{"watchEndpoint":{"videoId":"NVbdhwUgwmQ"}}}}"""

    private fun read(text: String) = json.decodeFromString<GetSearchSuggestionsResponse>(text).toSearchSuggestions()

    @Test
    fun readsTheTwoSectionLayout() {
        val found =
            read(
                """{"contents":[{"searchSuggestionsSectionRenderer":{"contents":[$query]}},""" +
                    """{"searchSuggestionsSectionRenderer":{"contents":[$song]}}]}""",
            )
        assertEquals(listOf("marjorie taylor swift"), found.queries)
        assertEquals(listOf("NVbdhwUgwmQ"), found.recommendedItems.map { it.id })
    }

    @Test
    fun readsTheSingleShelfLayout() {
        val found =
            read(
                """{"contents":[{"sectionListRenderer":{"contents":[{"musicShelfRenderer":{"contents":[$query,$song],""" +
                    """"shelfDivider":{"musicShelfDividerRenderer":{"hidden":true}}}}]}}]}""",
            )
        assertEquals(listOf("marjorie taylor swift"), found.queries)
        assertEquals(listOf("NVbdhwUgwmQ"), found.recommendedItems.map { it.id })
    }

    @Test
    fun anEmptyOrUnknownAnswerIsNotAnError() {
        assertTrue(read("{}").queries.isEmpty())
        assertTrue(read("""{"contents":[{"somethingNew":{}}]}""").recommendedItems.isEmpty())
    }
}
