/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GiphyItem(
    val id: String,
    val title: String = "",
    val images: GiphyImages = GiphyImages(),
) {
    val shared: SharedGif?
        get() =
            images.fixedHeight
                ?.takeIf { it.url.startsWith("https://") }
                ?.let { SharedGif(it.url, it.width.toIntOrNull() ?: 200, it.height.toIntOrNull() ?: 200) }

    val preview: String?
        get() = images.still?.url?.takeIf { it.isNotBlank() } ?: images.fixedHeight?.url
}

@Serializable
data class GiphyImages(
    @SerialName("fixed_height") val fixedHeight: GiphyImage? = null,
    @SerialName("fixed_height_still") val still: GiphyImage? = null,
)

@Serializable
data class GiphyImage(
    val url: String = "",
    val width: String = "",
    val height: String = "",
)

@Serializable
private data class GiphyResponse(
    val data: List<GiphyItem> = emptyList(),
    val pagination: GiphyPagination? = null,
)

@Serializable
private data class GiphyPagination(
    @SerialName("total_count") val totalCount: Int = 0,
)

data class GiphyPage(
    val items: List<GiphyItem>,
    val nextOffset: Int?,
)

object GiphyApi {
    private val keys = listOf("Gc7131jiJuvI7IdN0HZ1D7nh0ow5BU6g", "L8eXbxrbPETZxlvgXN9kIEzQ55Df04v0")
    private const val BASE = "https://api.giphy.com/v1/gifs"
    private const val PAGE = 30

    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

    private val client by lazy {
        HttpClient {
            install(HttpTimeout) {
                requestTimeoutMillis = 12_000
                connectTimeoutMillis = 8_000
            }
        }
    }

    suspend fun load(
        query: String,
        offset: Int = 0,
    ): GiphyPage? {
        for (key in keys) {
            try {
                val response =
                    client.get(if (query.isBlank()) "$BASE/trending" else "$BASE/search") {
                        parameter("api_key", key)
                        parameter("limit", PAGE)
                        parameter("offset", offset)
                        parameter("rating", "pg-13")
                        if (query.isNotBlank()) parameter("q", query.trim())
                    }
                if (response.status.isSuccess()) return parse(response.bodyAsText(), offset)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                continue
            }
        }
        return null
    }

    fun parse(
        body: String,
        offset: Int,
    ): GiphyPage {
        val response = json.decodeFromString(GiphyResponse.serializer(), body)
        val seen = offset + response.data.size
        val total = response.pagination?.totalCount ?: seen
        return GiphyPage(response.data.filter { it.shared != null }, seen.takeIf { response.data.isNotEmpty() && it < total })
    }
}
