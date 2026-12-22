/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.discord

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Parameters
import io.ktor.http.URLBuilder
import io.ktor.http.parseQueryString
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.shared.covers.CoverStore
import moe.rukamori.archivetune.shared.library.KeyValueStorage
import moe.rukamori.archivetune.shared.platform.DiscordLoginCallback
import moe.rukamori.archivetune.shared.platform.PlatformServices
import moe.rukamori.archivetune.shared.soundcloud.isOutsideYouTube
import moe.rukamori.archivetune.shared.radio.isRadioMediaId
import moe.rukamori.archivetune.shared.ui.resizedThumbnail
import kotlin.random.Random
import kotlin.time.Clock

object DiscordConfig {
    const val APPLICATION_ID = "1165706613961789445"
    const val REDIRECT_SCHEME = "discord-$APPLICATION_ID"
    const val REDIRECT_URI = "$REDIRECT_SCHEME:/authorize/callback"
    const val AUTHORIZE = "https://discord.com/oauth2/authorize"
    const val TOKEN = "https://discord.com/api/oauth2/token"
    const val API = "https://discord.com/api/v10"
    const val GATEWAY = "wss://gateway.discord.gg/?v=9&encoding=json"
    const val SCOPES = "openid identify sdk.social_layer_presence"
    const val APP_ICON_URL = "https://raw.githubusercontent.com/sam73368/OpenMusix/main/fastlane/metadata/android/en-US/images/icon.png"
    const val PAUSE_IMAGE_URL = "https://raw.githubusercontent.com/sam73368/OpenMusix/main/fastlane/metadata/android/en-US/images/RPC/pause_icon.png"
    const val REPOSITORY_URL = "https://github.com/sam73368/OpenMusix"
    const val CAPABILITIES = (1 shl 4) or (1 shl 5) or (1 shl 12) or (1 shl 16)
    const val INTENTS = (1 shl 12) or (1 shl 18) or (1 shl 19) or (1 shl 22) or (1 shl 23) or (1 shl 27) or (1 shl 28) or (1 shl 29)

    fun authorizeUrl(session: PkceSession): String =
        URLBuilder(AUTHORIZE)
            .apply {
                parameters.append("client_id", APPLICATION_ID)
                parameters.append("response_type", "code")
                parameters.append("redirect_uri", REDIRECT_URI)
                parameters.append("scope", SCOPES)
                parameters.append("state", session.state)
                parameters.append("code_challenge", session.challenge)
                parameters.append("code_challenge_method", "S256")
            }.buildString()
}

@Serializable
data class DiscordTokens(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 0L,
    val expiresAt: Long = 0L,
)

@Serializable
data class DiscordAccount(
    val id: String,
    val username: String,
    val displayName: String,
    val avatarUrl: String? = null,
)

@Serializable
data class DiscordSettings(
    val account: DiscordAccount? = null,
    val enabled: Boolean = true,
    val showWhenPaused: Boolean = true,
    val showButtons: Boolean = true,
    val nameSource: String = DiscordSource.APP,
    val detailsSource: String = DiscordSource.SONG,
    val stateSource: String = DiscordSource.ARTIST,
    val activityType: Int = DiscordChoices.LISTENING,
    val status: String = "online",
    val largeImage: String = DiscordImage.COVER,
    val largeImageUrl: String = "",
    val largeText: String = DiscordSource.ALBUM,
    val largeTextCustom: String = "",
    val smallImage: String = DiscordImage.ARTIST,
    val smallImageUrl: String = "",
    val button1: DiscordButton = DiscordButton("Listen on YouTube Music", DiscordLink.SONG),
    val button2: DiscordButton = DiscordButton("Go to OpenMusix", DiscordLink.CUSTOM, DiscordConfig.REPOSITORY_URL),
)

@Serializable
data class DiscordButton(
    val label: String,
    val link: String,
    val customUrl: String = "",
    val enabled: Boolean = true,
)

object DiscordSource {
    const val APP = "app"
    const val SONG = "song"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    const val CUSTOM = "custom"
    const val NONE = "none"
}

object DiscordImage {
    const val COVER = "cover"
    const val ARTIST = "artist"
    const val APP = "app"
    const val CUSTOM = "custom"
    const val NONE = "none"
}

object DiscordLink {
    const val SONG = "song"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    const val CUSTOM = "custom"
}

object DiscordChoices {
    const val LISTENING = 2
    val types = listOf(LISTENING to "Écoute", 0 to "Joue à", 3 to "Regarde", 5 to "Participe à")
    val statuses = listOf("online" to "En ligne", "idle" to "Absent", "dnd" to "Ne pas déranger", "invisible" to "Invisible")
    val sources = listOf(DiscordSource.APP to "OpenMusix", DiscordSource.SONG to "Titre", DiscordSource.ARTIST to "Artiste", DiscordSource.ALBUM to "Album")
    val largeTexts = sources + listOf(DiscordSource.CUSTOM to "Texte libre", DiscordSource.NONE to "Rien")
    val images =
        listOf(
            DiscordImage.COVER to "Pochette",
            DiscordImage.ARTIST to "Artiste",
            DiscordImage.APP to "OpenMusix",
            DiscordImage.CUSTOM to "Lien",
            DiscordImage.NONE to "Aucune",
        )
    val links = listOf(DiscordLink.SONG to "Chanson", DiscordLink.ARTIST to "Artiste", DiscordLink.ALBUM to "Album", DiscordLink.CUSTOM to "Lien libre")
}

data class DiscordActivity(
    val title: String,
    val artist: String,
    val album: String?,
    val songId: String,
    val image: String?,
    val paused: Boolean,
    val startMs: Long,
    val endMs: Long?,
    val artistId: String? = null,
    val albumId: String? = null,
)

object DiscordPresence {
    fun activityFor(
        song: SongItem,
        playing: Boolean,
        positionMs: Long,
        durationMs: Long,
        nowMs: Long,
    ): DiscordActivity? {
        if (song.id.isRadioMediaId() || song.id.isOutsideYouTube()) return null
        val start = nowMs - positionMs.coerceAtLeast(0L)
        val image =
            (CoverStore.shared.coverFor(song.album?.id) ?: song.thumbnail.resizedThumbnail(544))
                ?.takeIf { it.startsWith("https://") }
        return DiscordActivity(
            title = song.title.take(128).ifBlank { "OpenMusix" },
            artist = song.artists.joinToString(", ") { it.name }.take(128).ifBlank { "OpenMusix" },
            album = song.album?.name?.take(128),
            songId = song.id,
            image = image,
            paused = !playing,
            startMs = start,
            endMs = if (playing && durationMs > 0) start + durationMs else null,
            artistId = song.artists.firstNotNullOfOrNull { it.id?.takeIf(String::isNotBlank) },
            albumId = song.album?.id?.takeIf(String::isNotBlank),
        )
    }

    fun normalizeUrl(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) return null
        val url = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed else "https://$trimmed"
        return url.takeIf { it.length <= 256 }
    }

    private fun sourceText(
        source: String,
        activity: DiscordActivity,
    ): String =
        when (source) {
            DiscordSource.SONG -> activity.title
            DiscordSource.ARTIST -> activity.artist
            DiscordSource.ALBUM -> activity.album ?: activity.title
            else -> "OpenMusix"
        }

    private fun linkUrl(
        button: DiscordButton,
        activity: DiscordActivity,
    ): String? =
        when (button.link) {
            DiscordLink.SONG -> "https://music.youtube.com/watch?v=${activity.songId}"
            DiscordLink.ARTIST -> activity.artistId?.let { "https://music.youtube.com/channel/$it" }
            DiscordLink.ALBUM -> activity.albumId?.let { "https://music.youtube.com/browse/$it" }
            else -> normalizeUrl(button.customUrl)
        }

    fun buttons(
        settings: DiscordSettings,
        activity: DiscordActivity,
    ): List<Pair<String, String>> {
        if (!settings.showButtons) return emptyList()
        return listOf(settings.button1, settings.button2).mapNotNull { button ->
            val label = button.label.trim().take(32)
            if (!button.enabled || label.isEmpty()) null else linkUrl(button, activity)?.let { label to it }
        }
    }

    private fun largeText(
        settings: DiscordSettings,
        activity: DiscordActivity,
    ): String? =
        when (settings.largeText) {
            DiscordSource.NONE -> null
            DiscordSource.CUSTOM -> settings.largeTextCustom.trim()
            else -> sourceText(settings.largeText, activity)
        }?.take(128)?.takeIf { it.length >= 2 }

    private fun smallText(
        settings: DiscordSettings,
        activity: DiscordActivity,
    ): String? {
        if (activity.paused) return "En pause"
        val base =
            when (settings.smallImage) {
                DiscordImage.NONE -> return null
                DiscordImage.APP -> return "OpenMusix sur iPhone"
                DiscordImage.COVER -> activity.album ?: activity.title
                else -> activity.artist
            }
        return "$base on OpenMusix".take(128)
    }

    fun payload(
        activity: DiscordActivity?,
        largeImage: String?,
        smallImage: String?,
        settings: DiscordSettings = DiscordSettings(),
    ): JsonObject =
        buildJsonObject {
            putJsonArray("activities") {
                if (activity != null) {
                    add(
                        buildJsonObject {
                            put("name", sourceText(settings.nameSource, activity))
                            put("type", settings.activityType)
                            put("details", sourceText(settings.detailsSource, activity).atLeastTwo())
                            put("state", sourceText(settings.stateSource, activity).atLeastTwo())
                            put("application_id", DiscordConfig.APPLICATION_ID)
                            putJsonObject("timestamps") {
                                put("start", activity.startMs)
                                activity.endMs?.let { put("end", it) }
                            }
                            putJsonObject("assets") {
                                largeImage?.let { put("large_image", it) }
                                largeText(settings, activity)?.let { put("large_text", it) }
                                smallImage?.let { put("small_image", it) }
                                if (smallImage != null) smallText(settings, activity)?.let { put("small_text", it) }
                            }
                            val buttons = buttons(settings, activity)
                            if (buttons.isNotEmpty()) {
                                putJsonArray("buttons") { buttons.forEach { add(it.first) } }
                                putJsonObject("metadata") {
                                    putJsonArray("button_urls") { buttons.forEach { add(it.second) } }
                                }
                            }
                            put("platform", "ios")
                        },
                    )
                }
            }
            put("afk", false)
            put("since", JsonNull)
            put("status", settings.status)
        }

    private fun String.atLeastTwo(): String = if (length >= 2) this else padEnd(2, '\u2800')

    fun gatewayMessage(
        op: Int,
        data: JsonElement,
    ): String = buildJsonObject {
        put("op", op)
        put("d", data)
    }.toString()

    fun identify(accessToken: String): JsonObject =
        buildJsonObject {
            put("token", "Bearer $accessToken")
            put("capabilities", DiscordConfig.CAPABILITIES)
            put("intents", DiscordConfig.INTENTS)
            putJsonObject("properties") {
                put("os", "iOS")
                put("browser", "OpenMusix")
                put("device", "iPhone")
                put("browser_user_agent", "OpenMusix")
                put("browser_version", "1.0")
                put("client_version", "1.0")
                put("client_build_number", 1)
                put("native_build_number", 1)
                put("release_channel", "unknown")
            }
        }

    fun parseRedirect(
        redirect: String,
        expectedState: String,
    ): Result<String> =
        runCatching {
            require(redirect.startsWith(DiscordConfig.REDIRECT_SCHEME + ":")) { "Retour inattendu de Discord." }
            val parameters = parseQueryString(redirect.substringAfter('?', "").substringBefore('#'))
            parameters["error"]?.let { error -> throw IllegalStateException(parameters["error_description"] ?: error) }
            require(parameters["state"] == expectedState) { "La connexion Discord a expiré, réessaie." }
            requireNotNull(parameters["code"]) { "Discord n'a pas renvoyé de code." }
        }
}

class DiscordApi(
    private val client: HttpClient =
        HttpClient {
            install(WebSockets)
            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
            }
        },
) {
    private val json = Json { ignoreUnknownKeys = true }

    val http: HttpClient
        get() = client

    suspend fun exchange(
        code: String,
        verifier: String,
    ): DiscordTokens =
        token(
            Parameters.build {
                append("client_id", DiscordConfig.APPLICATION_ID)
                append("grant_type", "authorization_code")
                append("code", code)
                append("redirect_uri", DiscordConfig.REDIRECT_URI)
                append("code_verifier", verifier)
            },
        )

    suspend fun refresh(refreshToken: String): DiscordTokens =
        token(
            Parameters.build {
                append("client_id", DiscordConfig.APPLICATION_ID)
                append("grant_type", "refresh_token")
                append("refresh_token", refreshToken)
            },
        )

    private suspend fun token(parameters: Parameters): DiscordTokens {
        val response = client.submitForm(DiscordConfig.TOKEN, parameters)
        val body = response.bodyAsText()
        check(response.status.isSuccess()) { "Discord a refusé la connexion (${response.status.value})." }
        val tokens = json.decodeFromString(DiscordTokens.serializer(), body)
        return tokens.copy(expiresAt = Clock.System.now().toEpochMilliseconds() + tokens.expiresIn * 1000L)
    }

    suspend fun account(accessToken: String): DiscordAccount {
        val response = client.get("${DiscordConfig.API}/users/@me") { header("Authorization", "Bearer $accessToken") }
        check(response.status.isSuccess()) { "Compte Discord introuvable (${response.status.value})." }
        val obj = json.parseToJsonElement(response.bodyAsText()).jsonObject
        val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val username = obj["username"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val avatar = obj["avatar"]?.jsonPrimitive?.contentOrNull
        return DiscordAccount(
            id = id,
            username = username,
            displayName = obj["global_name"]?.jsonPrimitive?.contentOrNull ?: username,
            avatarUrl =
                if (avatar != null) {
                    "https://cdn.discordapp.com/avatars/$id/$avatar.${if (avatar.startsWith("a_")) "gif" else "png"}?size=256"
                } else {
                    "https://cdn.discordapp.com/embed/avatars/${(id.toLongOrNull() ?: 0L).ushr(22).rem(6)}.png"
                },
        )
    }

    suspend fun externalAssets(
        accessToken: String,
        urls: List<String>,
    ): List<String?> {
        if (urls.isEmpty()) return emptyList()
        val response =
            client.post("${DiscordConfig.API}/applications/${DiscordConfig.APPLICATION_ID}/external-assets") {
                header("Authorization", "Bearer $accessToken")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { putJsonArray("urls") { urls.forEach { add(it) } } }.toString())
            }
        if (!response.status.isSuccess()) return urls.map { null }
        val array = runCatching { json.parseToJsonElement(response.bodyAsText()).jsonArray }.getOrNull() ?: return urls.map { null }
        return urls.indices.map { i -> (array.getOrNull(i) as? JsonObject)?.get("external_asset_path")?.jsonPrimitive?.contentOrNull }
    }
}

class DiscordGateway(
    private val scope: CoroutineScope,
    private val client: HttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private var session: DefaultClientWebSocketSession? = null
    private var job: Job? = null
    private var connected = false
    private var sequence: Int? = null
    private var token: String? = null

    val isReady: Boolean
        get() = connected && session != null

    suspend fun ensure(accessToken: String): Boolean {
        if (isReady && token == accessToken) return true
        close()
        token = accessToken
        val waiter = CompletableDeferred<Boolean>()
        job =
            scope.launch {
                runCatching {
                    client.webSocket(urlString = DiscordConfig.GATEWAY) {
                        session = this
                        var heartbeat: Job? = null
                        try {
                            for (frame in incoming) {
                                val text = (frame as? Frame.Text)?.readText() ?: continue
                                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: continue
                                obj["s"]?.jsonPrimitive?.intOrNull?.let { sequence = it }
                                when (obj["op"]?.jsonPrimitive?.intOrNull) {
                                    10 -> {
                                        val interval = obj["d"]?.jsonObject?.get("heartbeat_interval")?.jsonPrimitive?.longOrNull ?: 41_250L
                                        heartbeat?.cancel()
                                        heartbeat =
                                            launch {
                                                delay((interval * Random.nextDouble()).toLong())
                                                while (isActive) {
                                                    send(Frame.Text(DiscordPresence.gatewayMessage(1, sequence?.let { JsonPrimitive(it) } ?: JsonNull)))
                                                    delay(interval)
                                                }
                                            }
                                        send(Frame.Text(DiscordPresence.gatewayMessage(2, DiscordPresence.identify(accessToken))))
                                    }
                                    1 -> send(Frame.Text(DiscordPresence.gatewayMessage(1, sequence?.let { JsonPrimitive(it) } ?: JsonNull)))
                                    7, 9 -> break
                                    0 -> {
                                        val type = obj["t"]?.jsonPrimitive?.contentOrNull
                                        if (type == "READY" || type == "RESUMED") {
                                            connected = true
                                            waiter.complete(true)
                                        }
                                    }
                                }
                            }
                        } finally {
                            heartbeat?.cancel()
                            if (session === this) {
                                session = null
                                connected = false
                            }
                        }
                    }
                }
                waiter.complete(false)
            }
        return withTimeoutOrNull(20_000L) { waiter.await() } == true
    }

    suspend fun send(presence: JsonObject): Boolean {
        val open = session ?: return false
        if (!isReady) return false
        return runCatching { open.send(Frame.Text(DiscordPresence.gatewayMessage(3, presence))) }.isSuccess
    }

    fun close() {
        job?.cancel()
        job = null
        session = null
        connected = false
        sequence = null
    }
}

class DiscordStore(
    private val platform: PlatformServices,
    private val storage: KeyValueStorage,
    private val scope: CoroutineScope,
    private val api: DiscordApi = DiscordApi(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val gateway = DiscordGateway(scope, api.http)
    private val mutex = Mutex()
    private val assetCache = HashMap<String, String>()
    private val artistImages = HashMap<String, String?>()

    private val _settings =
        MutableStateFlow(storage.get(KEY)?.let { runCatching { json.decodeFromString(DiscordSettings.serializer(), it) }.getOrNull() } ?: DiscordSettings())
    val settings: StateFlow<DiscordSettings> = _settings.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _live = MutableStateFlow(false)
    val live: StateFlow<Boolean> = _live.asStateFlow()

    private var lastKey: String? = null
    private var lastStartMs = 0L
    private var lastSentAt = 0L
    private var shown = false

    fun update(change: (DiscordSettings) -> DiscordSettings) {
        val next = change(_settings.value)
        _settings.value = next
        storage.set(KEY, json.encodeToString(DiscordSettings.serializer(), next))
        lastKey = null
        if (!next.enabled) scope.launch { clear() }
    }

    fun dismissMessage() {
        _message.value = null
    }

    fun login() {
        if (_busy.value) return
        val session = Pkce.create()
        _busy.value = true
        _message.value = null
        platform.startDiscordLogin(
            DiscordConfig.authorizeUrl(session),
            DiscordConfig.REDIRECT_SCHEME,
            object : DiscordLoginCallback {
                override fun onFinished(
                    redirectUrl: String?,
                    error: String?,
                ) {
                    if (redirectUrl == null) {
                        _busy.value = false
                        _message.value = error
                        return
                    }
                    scope.launch { finishLogin(redirectUrl, session) }
                }
            },
        )
    }

    private suspend fun finishLogin(
        redirect: String,
        session: PkceSession,
    ) {
        runCatching {
            val code = DiscordPresence.parseRedirect(redirect, session.state).getOrThrow()
            val tokens = api.exchange(code, session.verifier)
            saveTokens(tokens)
            val account = api.account(tokens.accessToken)
            update { it.copy(account = account, enabled = true) }
            _message.value = "Connecté à Discord en tant que ${account.displayName}."
        }.onFailure { _message.value = it.message ?: "Connexion Discord impossible." }
        _busy.value = false
    }

    fun logout() {
        scope.launch {
            clear()
            gateway.close()
            platform.writeSecret(TOKEN_SECRET, null)
            assetCache.clear()
            update { it.copy(account = null) }
            _live.value = false
        }
    }

    private fun saveTokens(tokens: DiscordTokens) = platform.writeSecret(TOKEN_SECRET, json.encodeToString(DiscordTokens.serializer(), tokens))

    private suspend fun accessToken(): String? {
        val tokens = platform.readSecret(TOKEN_SECRET)?.let { runCatching { json.decodeFromString(DiscordTokens.serializer(), it) }.getOrNull() } ?: return null
        val now = Clock.System.now().toEpochMilliseconds()
        if (tokens.expiresAt == 0L || now + 60_000L < tokens.expiresAt) return tokens.accessToken
        val refresh = tokens.refreshToken ?: return tokens.accessToken
        return runCatching { api.refresh(refresh) }
            .onSuccess { saveTokens(it.copy(refreshToken = it.refreshToken ?: refresh)) }
            .getOrNull()
            ?.accessToken ?: tokens.accessToken
    }

    fun onPlayback(
        song: SongItem?,
        playing: Boolean,
        positionMs: Long,
        durationMs: Long,
    ) {
        val settings = _settings.value
        if (settings.account == null || !settings.enabled) return
        val now = Clock.System.now().toEpochMilliseconds()
        val activity =
            song?.let { DiscordPresence.activityFor(it, playing, positionMs, durationMs, now) }
                ?.takeIf { !it.paused || settings.showWhenPaused }
        val key = activity?.let { "${it.songId}:${it.paused}" }
        val drift = activity != null && !activity.paused && kotlin.math.abs(activity.startMs - lastStartMs) > 4_000L
        if (key == lastKey && !drift) return
        if (now - lastSentAt < MIN_INTERVAL_MS && key == lastKey) return
        lastKey = key
        lastStartMs = activity?.startMs ?: 0L
        lastSentAt = now
        if (activity == null && !shown) return
        scope.launch { send(activity) }
    }

    private suspend fun send(activity: DiscordActivity?) {
        mutex.withLock {
            val token = accessToken() ?: return
            if (!gateway.ensure(token)) {
                _live.value = false
                return
            }
            val settings = _settings.value
            val largeUrl = activity?.let { imageUrl(settings.largeImage, settings.largeImageUrl, it) }
            val smallUrl =
                activity?.let {
                    if (it.paused) DiscordConfig.PAUSE_IMAGE_URL else imageUrl(settings.smallImage, settings.smallImageUrl, it)
                }
            val missing = listOfNotNull(largeUrl, smallUrl).filter { it !in assetCache }.distinct()
            if (missing.isNotEmpty()) {
                api.runCatching { externalAssets(token, missing) }.getOrNull()?.forEachIndexed { i, path ->
                    if (path != null) assetCache[missing[i]] = "mp:$path"
                }
            }
            val sent = gateway.send(DiscordPresence.payload(activity, largeUrl?.let { assetCache[it] }, smallUrl?.let { assetCache[it] }, settings))
            shown = sent && activity != null
            _live.value = shown
            if (!sent) lastKey = null
        }
    }

    private suspend fun imageUrl(
        choice: String,
        customUrl: String,
        activity: DiscordActivity,
    ): String? =
        when (choice) {
            DiscordImage.NONE -> null
            DiscordImage.APP -> DiscordConfig.APP_ICON_URL
            DiscordImage.CUSTOM -> DiscordPresence.normalizeUrl(customUrl) ?: DiscordConfig.APP_ICON_URL
            DiscordImage.ARTIST -> artistImage(activity.artistId) ?: DiscordConfig.APP_ICON_URL
            else -> activity.image ?: DiscordConfig.APP_ICON_URL
        }

    private suspend fun artistImage(artistId: String?): String? {
        if (artistId == null) return null
        if (artistId in artistImages) return artistImages[artistId]
        val page = YouTube.artist(artistId).getOrNull() ?: return null
        val image = page.artist.thumbnail?.resizedThumbnail(256)?.takeIf { it.startsWith("https://") }
        artistImages[artistId] = image
        return image
    }

    private suspend fun clear() {
        if (!shown) return
        send(null)
    }

    companion object {
        const val KEY = "openmusix.discord.v1"
        const val TOKEN_SECRET = "openmusix.discord.token"
        const val MIN_INTERVAL_MS = 4_000L

        var shared: DiscordStore? = null
    }
}
