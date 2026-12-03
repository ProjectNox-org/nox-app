package eu.kanade.tachiyomi.data.telegram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import tachiyomi.domain.telegram.TelegramPreferences
import java.util.Locale

@Serializable
data class TelegramWorkDestination(
    val mangaId: Long = 0L,
    val mangaTitle: String = "",
    val chatId: String = "",
    val topicId: Long? = null,
    val topicTitle: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

@Serializable
data class TelegramKnownTopic(
    val chatId: String,
    val topicId: Long,
    val title: String,
    val lastUsedEpochMs: Long = System.currentTimeMillis(),
)

data class ResolvedTelegramDestination(
    val chatId: Long,
    val topicId: Long?,
    val topicTitle: String?,
    val isWorkOverride: Boolean,
)

data class ParsedTelegramTopicLink(
    val chatIdHint: String?,
    val topicId: Long,
)

/**
 * Stores and resolves per-work Telegram Cloud destinations (`chatId` + optional `topicId` / forum thread),
 * parses `t.me` topic URLs, caches known topics, and offers Bot API forum topic creation.
 *
 * Hierarchy: work override (matched by `mangaId > 0` or normalized `mangaTitle`) -> global `preferences.chatId`.
 * Note: Uploads targeted at a specific `topicId` fail strictly on error without falling back silently
 * to the main group or another topic.
 */
object TelegramCloudDestination {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private fun normTitle(title: String): String =
        title.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    fun loadWorkDestinations(preferences: TelegramPreferences): List<TelegramWorkDestination> {
        val raw = preferences.cloudWorkDestinationsJson.get().trim()
        if (raw.isBlank() || raw == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<TelegramWorkDestination>>(raw) }
            .getOrDefault(emptyList())
    }

    fun saveWorkDestinations(preferences: TelegramPreferences, items: List<TelegramWorkDestination>) {
        preferences.cloudWorkDestinationsJson.set(json.encodeToString(items))
    }

    fun upsertWorkDestination(
        preferences: TelegramPreferences,
        destination: TelegramWorkDestination,
    ): List<TelegramWorkDestination> {
        val current = loadWorkDestinations(preferences).toMutableList()
        val norm = normTitle(destination.mangaTitle)
        current.removeAll {
            (destination.mangaId > 0L && it.mangaId == destination.mangaId) ||
                (norm.isNotEmpty() && normTitle(it.mangaTitle) == norm)
        }
        val clean = destination.copy(
            chatId = destination.chatId.trim(),
            topicTitle = destination.topicTitle?.trim()?.takeIf { it.isNotEmpty() },
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        current.add(clean)
        saveWorkDestinations(preferences, current)
        val effectiveChat = clean.chatId.ifBlank { preferences.chatId.get().trim() }
        val tid = clean.topicId
        if (effectiveChat.isNotBlank() && tid != null && tid > 0L) {
            recordKnownTopic(
                preferences = preferences,
                chatId = effectiveChat,
                topicId = tid,
                title = clean.topicTitle ?: "Tópico #$tid",
            )
        }
        return current
    }

    fun clearWorkDestination(
        preferences: TelegramPreferences,
        mangaId: Long = 0L,
        mangaTitle: String = "",
    ): List<TelegramWorkDestination> {
        val norm = normTitle(mangaTitle)
        val updated = loadWorkDestinations(preferences).filterNot {
            (mangaId > 0L && it.mangaId == mangaId) ||
                (norm.isNotEmpty() && normTitle(it.mangaTitle) == norm)
        }
        saveWorkDestinations(preferences, updated)
        return updated
    }

    fun findWorkDestination(
        preferences: TelegramPreferences,
        mangaId: Long = 0L,
        mangaTitle: String = "",
    ): TelegramWorkDestination? {
        val all = loadWorkDestinations(preferences)
        if (mangaId > 0L) {
            all.firstOrNull { it.mangaId == mangaId }?.let { return it }
        }
        val norm = normTitle(mangaTitle)
        if (norm.isNotEmpty()) {
            all.firstOrNull { normTitle(it.mangaTitle) == norm }?.let { return it }
        }
        return null
    }

    fun resolveDestination(
        preferences: TelegramPreferences,
        mangaId: Long = 0L,
        mangaTitle: String = "",
    ): ResolvedTelegramDestination? {
        val override = findWorkDestination(preferences, mangaId, mangaTitle)
        val globalChat = preferences.chatId.get().trim()
        val chosenChatStr = override?.chatId?.trim()?.takeIf { it.isNotEmpty() } ?: globalChat
        val chatId = chosenChatStr.toLongOrNull()?.takeIf { it != 0L } ?: return null
        val topicId = override?.topicId?.takeIf { it > 0L }
        return ResolvedTelegramDestination(
            chatId = chatId,
            topicId = topicId,
            topicTitle = override?.topicTitle,
            isWorkOverride = override != null && (override.chatId.isNotBlank() || topicId != null),
        )
    }

    /**
     * Parses `t.me` forum topic links:
     * - Private supergroup: `https://t.me/c/1234567890/42` -> `chatId = -1001234567890`, `topicId = 42`
     * - Public group: `https://t.me/groupname/42` -> `chatIdHint = "@groupname"`, `topicId = 42`
     * - Plain numeric topic id: `"42"` -> `chatIdHint = null`, `topicId = 42`
     */
    fun parseTopicInput(raw: String): ParsedTelegramTopicLink? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        clean.toLongOrNull()?.takeIf { it > 0L }?.let { id ->
            return ParsedTelegramTopicLink(chatIdHint = null, topicId = id)
        }
        val privateMatch = Regex("""(?:https?://)?t\.me/c/(\d+)/(\d+)""", RegexOption.IGNORE_CASE).find(clean)
        if (privateMatch != null) {
            val internalId = privateMatch.groupValues[1]
            val topicId = privateMatch.groupValues[2].toLongOrNull()?.takeIf { it > 0L } ?: return null
            return ParsedTelegramTopicLink(chatIdHint = "-100$internalId", topicId = topicId)
        }
        val publicMatch = Regex("""(?:https?://)?t\.me/([A-Za-z0-9_]+)/(\d+)""", RegexOption.IGNORE_CASE).find(clean)
        if (publicMatch != null) {
            val username = publicMatch.groupValues[1]
            val topicId = publicMatch.groupValues[2].toLongOrNull()?.takeIf { it > 0L } ?: return null
            return ParsedTelegramTopicLink(chatIdHint = "@$username", topicId = topicId)
        }
        return null
    }

    fun loadKnownTopics(preferences: TelegramPreferences): List<TelegramKnownTopic> {
        val raw = preferences.cloudKnownTopicsJson.get().trim()
        if (raw.isBlank() || raw == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<TelegramKnownTopic>>(raw) }
            .getOrDefault(emptyList())
            .sortedByDescending { it.lastUsedEpochMs }
    }

    fun recordKnownTopic(
        preferences: TelegramPreferences,
        chatId: String,
        topicId: Long,
        title: String,
    ) {
        if (chatId.isBlank() || topicId <= 0L) return
        val existing = loadKnownTopics(preferences).toMutableList()
        existing.removeAll { it.chatId == chatId && it.topicId == topicId }
        existing.add(
            0,
            TelegramKnownTopic(
                chatId = chatId.trim(),
                topicId = topicId,
                title = title.trim().ifBlank { "Tópico #$topicId" },
                lastUsedEpochMs = System.currentTimeMillis(),
            ),
        )
        preferences.cloudKnownTopicsJson.set(json.encodeToString(existing.take(64)))
    }

    /**
     * Calls official Bot API `createForumTopic` to create a named thread in a forum supergroup
     * and persists it in known topics. Returns `(topicId, topicName)` or failure with reason.
     */
    suspend fun createForumTopicViaBotApi(
        client: OkHttpClient,
        botToken: String,
        chatId: Long,
        name: String,
        preferences: TelegramPreferences? = null,
    ): Result<TelegramKnownTopic> = withContext(Dispatchers.IO) {
        val cleanToken = botToken.trim()
        val cleanName = name.trim().take(128)
        if (cleanToken.isBlank() || chatId == 0L || cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Token, chatId e nome do tópico são obrigatórios."))
        }
        runCatching {
            val body = FormBody.Builder()
                .add("chat_id", chatId.toString())
                .add("name", cleanName)
                .build()
            val req = Request.Builder()
                .url("https://api.telegram.org/bot$cleanToken/createForumTopic")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body.string()
                val jsonObj = JSONObject(raw)
                if (!resp.isSuccessful || !jsonObj.optBoolean("ok", false)) {
                    val desc = jsonObj.optString("description").ifBlank { "HTTP ${resp.code}" }
                    error("Falha ao criar tópico no fórum: $desc")
                }
                val res = jsonObj.getJSONObject("result")
                val threadId = res.getLong("message_thread_id")
                val topicName = res.optString("name", cleanName)
                val topic = TelegramKnownTopic(
                    chatId = chatId.toString(),
                    topicId = threadId,
                    title = topicName,
                )
                if (preferences != null) {
                    recordKnownTopic(preferences, chatId.toString(), threadId, topicName)
                }
                topic
            }
        }
    }
}
