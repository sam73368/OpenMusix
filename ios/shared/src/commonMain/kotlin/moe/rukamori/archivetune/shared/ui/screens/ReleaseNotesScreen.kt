/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ui.screens

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import moe.rukamori.archivetune.shared.ui.ErrorBox
import moe.rukamori.archivetune.shared.ui.LoadingBox
import moe.rukamori.archivetune.shared.ui.Navigator

@Serializable
internal data class AppRelease(
    @SerialName("tag_name") val tag: String,
    val body: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
) {
    /** The notes without their Markdown signs nor the links to the files. */
    val lines: List<String>
        get() =
            body
                .orEmpty()
                .lines()
                .map { it.trim().trimStart('#', ' ').replace("**", "").replace("`", "") }
                .map { if (it.startsWith("- ") || it.startsWith("* ")) "• " + it.drop(2) else it }
                .filter { it.isNotBlank() && !it.startsWith("|") && !it.startsWith("---") }
}

internal object AppReleases {
    private const val ADDRESS = "https://api.github.com/repos/sam73368/OpenMusix/releases?per_page=20"
    private val json = Json { ignoreUnknownKeys = true }
    private var kept: List<AppRelease>? = null

    private val version = Regex("^v?\\d+(\\.\\d+)+$")

    /** Other releases only hold files for tests. */
    fun parse(text: String): List<AppRelease> = json.decodeFromString<List<AppRelease>>(text).filter { version.matches(it.tag) }

    suspend fun load(): List<AppRelease> {
        kept?.let { return it }
        val client = HttpClient()
        try {
            val answer =
                client.get(ADDRESS) {
                    header("User-Agent", "OpenMusix")
                    header("Accept", "application/vnd.github+json")
                }
            check(answer.status.isSuccess()) { "GitHub ne répond pas (${answer.status.value})" }
            return parse(answer.bodyAsText()).also { kept = it }
        } finally {
            client.close()
        }
    }
}

@Composable
internal fun ReleaseNotesScreen(
    navigator: Navigator,
    contentPadding: PaddingValues,
) {
    var releases by remember { mutableStateOf<List<AppRelease>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        error = null
        try {
            releases = AppReleases.load()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (problem: Exception) {
            error = problem.message ?: "erreur réseau"
        }
    }
    SettingsLayout("Notes de version", navigator::back, contentPadding) {
        val loaded = releases
        when {
            error != null -> item { ErrorBox(error.orEmpty(), onRetry = { attempt++ }) }
            loaded == null -> item { LoadingBox() }
            else ->
                items(loaded, key = { it.tag }) { release ->
                    SettingsGroup(
                        listOfNotNull("Version ${release.tag.removePrefix("v")}", release.publishedAt?.take(10)).joinToString(" • "),
                        listOf {
                            Text(
                                release.lines.joinToString("\n").ifBlank { "Corrections et améliorations." },
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(16.dp),
                            )
                        },
                    )
                }
        }
    }
}
