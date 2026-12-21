/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.ai

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class AiProvider(
    val label: String,
    val defaultModel: String,
    val endpoint: String?,
) {
    NONE("Aucun", "", null),
    CHATGPT("ChatGPT (OpenAI)", "gpt-4o", "https://api.openai.com/v1/chat/completions"),
    GEMINI("Gemini (Google)", "gemini-3.5-flash", null),
    MISTRAL("Mistral", "mistral-small-latest", "https://api.mistral.ai/v1/chat/completions"),
    OPENROUTER("OpenRouter", "~openai/gpt-latest", "https://openrouter.ai/api/v1/chat/completions"),
    DEEPL("DeepL (traduction seulement)", "", null),
    CUSTOM("Serveur compatible OpenAI", "", null),
    ;

    companion object {
        fun from(name: String): AiProvider = entries.firstOrNull { it.name == name } ?: NONE
    }
}

data class AiConfig(
    val provider: AiProvider,
    val apiKey: String,
    val model: String,
    val endpoint: String,
) {
    val canCall: Boolean
        get() = provider != AiProvider.NONE && apiKey.isNotBlank() && (provider != AiProvider.CUSTOM || endpoint.isNotBlank())

    val canRomanize: Boolean
        get() = canCall && provider != AiProvider.DEEPL
}

class AiException(
    message: String,
) : Exception(message)

object TranslationLanguages {
    val all: List<Pair<String, String>> =
        listOf(
            "French" to "Français",
            "English" to "Anglais",
            "Spanish" to "Espagnol",
            "Portuguese" to "Portugais",
            "Italian" to "Italien",
            "German" to "Allemand",
            "Japanese" to "Japonais",
            "Korean" to "Coréen",
            "Chinese" to "Chinois",
            "Arabic" to "Arabe",
        )

    fun label(code: String): String = all.firstOrNull { it.first == code }?.second ?: code
}

class AiLyricsService(
    private val client: HttpClient = HttpClient { install(HttpTimeout) { requestTimeoutMillis = 90_000 } },
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun translate(
        config: AiConfig,
        targetLanguage: String,
        lines: List<String>,
    ): List<String> {
        if (lines.isEmpty()) return emptyList()
        if (config.provider == AiProvider.DEEPL) return deepL(config, targetLanguage, lines)
        val prompt =
            """
            You are an expert song lyrics translator.
            Translate each input string into $targetLanguage with natural, accurate lyric phrasing.
            Preserve meaning, tone, profanity level, names, repeated hooks, and line-level intent.
            Do not add timestamps, IDs, XML, markdown, explanations, or extra lines.
            Return only a JSON array of strings with exactly ${lines.size} items in the same order.
            The caller will reconstruct the LRC lyrics container separately.
            """.trimIndent()
        return parseArray(complete(config, prompt, encode(lines), 0.15), lines.size)
    }

    suspend fun romanize(
        config: AiConfig,
        lines: List<String>,
    ): List<String> {
        if (lines.isEmpty()) return emptyList()
        val prompt =
            """
            You are an expert lyrics romanisation (transliteration) assistant.
            Transliterate each input string into the Latin alphabet exactly as it is sung.
            DO NOT TRANSLATE. Never convey meaning — only how the words sound.
            Use the standard scheme for the script: Hepburn for Japanese, Revised
            Romanization for Korean, Hanyu Pinyin without tone marks for Chinese,
            IAST-style for Devanagari, and the common romanisation otherwise.
            Keep the original word order, punctuation and casing style.
            If a line is already written in the Latin alphabet, return it unchanged.
            Do not add timestamps, IDs, XML, markdown, explanations, or extra lines.
            Return only a JSON array of strings with exactly ${lines.size} items in the same order.
            The caller will reconstruct the LRC lyrics container separately.
            """.trimIndent()
        return parseArray(complete(config, prompt, encode(lines), 0.0), lines.size)
    }

    private fun encode(lines: List<String>): String = JsonArray(lines.map(::JsonPrimitive)).toString()

    fun parseArray(
        response: String,
        expected: Int,
    ): List<String> {
        val start = response.indexOf('[')
        val end = response.lastIndexOf(']')
        if (start < 0 || end <= start) throw AiException("Réponse de l'IA illisible.")
        val array = json.parseToJsonElement(response.substring(start, end + 1)).jsonArray
        if (array.size != expected) throw AiException("L'IA n'a pas renvoyé le bon nombre de lignes.")
        return array.map { (it as? JsonPrimitive)?.contentOrNull.orEmpty() }
    }

    private suspend fun complete(
        config: AiConfig,
        system: String,
        user: String,
        temperature: Double,
    ): String {
        if (!config.canCall) throw AiException("Aucun service d'IA n'est configuré.")
        val model = config.model.ifBlank { config.provider.defaultModel }
        if (model.isBlank()) throw AiException("Aucun modèle d'IA n'est choisi.")
        return if (config.provider == AiProvider.GEMINI) gemini(config.apiKey, model, system, user, temperature) else openAiCompatible(config, model, system, user, temperature)
    }

    private suspend fun openAiCompatible(
        config: AiConfig,
        model: String,
        system: String,
        user: String,
        temperature: Double,
    ): String {
        val endpoint = (if (config.provider == AiProvider.CUSTOM) config.endpoint else config.provider.endpoint).orEmpty().trim()
        val body =
            buildJsonObject {
                put("model", model)
                put(
                    "messages",
                    buildJsonArray {
                        add(buildJsonObject { put("role", "system"); put("content", system) })
                        add(buildJsonObject { put("role", "user"); put("content", user) })
                    },
                )
                put("temperature", temperature)
                put("max_tokens", 8192)
            }
        val response =
            client.post(endpoint) {
                header("Authorization", "Bearer ${config.apiKey.trim()}")
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        val raw = response.bodyAsText()
        if (response.status.value !in 200..299) throw AiException(errorMessage(response.status.value, raw))
        return json
            .parseToJsonElement(raw)
            .jsonObject["choices"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("message")
            ?.jsonObject
            ?.get("content")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: throw AiException("L'IA a renvoyé une réponse vide.")
    }

    private suspend fun gemini(
        apiKey: String,
        model: String,
        system: String,
        user: String,
        temperature: Double,
    ): String {
        val body =
            buildJsonObject {
                put(
                    "contents",
                    buildJsonArray {
                        add(buildJsonObject { put("parts", buildJsonArray { add(buildJsonObject { put("text", "$system\n\n$user") }) }) })
                    },
                )
                put(
                    "generationConfig",
                    buildJsonObject {
                        put("temperature", temperature)
                        put("maxOutputTokens", 8192)
                    },
                )
            }
        val response =
            client.post("https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent") {
                header("x-goog-api-key", apiKey.trim())
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        val raw = response.bodyAsText()
        if (response.status.value !in 200..299) throw AiException(errorMessage(response.status.value, raw))
        return json
            .parseToJsonElement(raw)
            .jsonObject["candidates"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("content")
            ?.jsonObject
            ?.get("parts")
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("text")
            ?.jsonPrimitive
            ?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: throw AiException("L'IA a renvoyé une réponse vide.")
    }

    private suspend fun deepL(
        config: AiConfig,
        targetLanguage: String,
        lines: List<String>,
    ): List<String> {
        if (config.apiKey.isBlank()) throw AiException("Aucune clé DeepL n'est configurée.")
        val endpoint = if (config.apiKey.trim().endsWith(":fx")) "https://api-free.deepl.com/v2/translate" else "https://api.deepl.com/v2/translate"
        val body =
            buildJsonObject {
                put("text", JsonArray(lines.map(::JsonPrimitive)))
                put("target_lang", deepLLanguageCode(targetLanguage))
            }
        val response =
            client.post(endpoint) {
                header("Authorization", "DeepL-Auth-Key ${config.apiKey.trim()}")
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        val raw = response.bodyAsText()
        if (response.status.value !in 200..299) throw AiException(errorMessage(response.status.value, raw))
        val translations = json.parseToJsonElement(raw).jsonObject["translations"]?.jsonArray ?: throw AiException("DeepL n'a renvoyé aucune traduction.")
        if (translations.size < lines.size) throw AiException("DeepL a renvoyé moins de lignes que demandé.")
        return List(lines.size) { index -> translations[index].jsonObject["text"]?.jsonPrimitive?.contentOrNull.orEmpty() }
    }

    private fun errorMessage(
        status: Int,
        raw: String,
    ): String {
        val detail =
            runCatching {
                val root: JsonElement = json.parseToJsonElement(raw)
                val error = root.jsonObject["error"]
                (error as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: (error as? JsonPrimitive)?.contentOrNull ?: root.jsonObject["message"]?.jsonPrimitive?.contentOrNull
            }.getOrNull()
        return when (status) {
            401, 403 -> "Clé d'API refusée ($status)."
            429 -> "Trop de demandes au service d'IA, réessaie dans un moment."
            else -> "Erreur du service d'IA ($status)" + (detail?.let { " : $it" } ?: ".")
        }
    }

    companion object {
        const val KEY_SECRET = "openmusix.ai.key"

        fun deepLLanguageCode(language: String): String =
            when (language.trim().uppercase()) {
                "ENGLISH", "EN", "EN-US", "EN-GB" -> "EN-US"
                "PORTUGUESE", "PT", "PT-BR" -> "PT-BR"
                "CHINESE", "ZH", "ZH-CN", "ZH-TW" -> "ZH"
                else ->
                    language
                        .trim()
                        .uppercase()
                        .take(2)
                        .takeIf { it.length == 2 && it[0].isLetter() }
                        ?: "EN-US"
            }
    }
}
