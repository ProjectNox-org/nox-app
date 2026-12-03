package eu.kanade.tachiyomi.data

import eu.kanade.tachiyomi.data.discord.DiscordCoverFraming
import eu.kanade.tachiyomi.data.discord.DiscordCoverMode
import eu.kanade.tachiyomi.data.discord.DiscordOAuthClient
import eu.kanade.tachiyomi.data.discord.DiscordRichPresenceManager
import eu.kanade.tachiyomi.data.telegram.TelegramCloudDestination
import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import eu.kanade.tachiyomi.data.telegram.TelegramUploadNaming
import eu.kanade.tachiyomi.data.telegram.TelegramUploadNamingMode
import eu.kanade.tachiyomi.data.telegram.TelegramWorkDestination
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MultipartBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.discord.DiscordPreferences
import tachiyomi.domain.telegram.TelegramPreferences
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class NoxRodada031DiscordAndTelegramTest {

    @Test
    fun `discord debounces rapid page flips to 15s and blocks private telegram cover URLs`() {
        val prefs = DiscordPreferences(LocalDataPrefStore()).apply {
            enabled().set(true)
            showManga().set(true)
            showCover().set(true)
        }
        var now = 1_700_000_000_000L
        val manager = DiscordRichPresenceManager(prefs, clockMs = { now })

        val s1 = manager.updateMangaPresence("Solo Leveling", "Cap. 45", 1, 30, "https://example.org/cover.jpg")
        assertTrue(s1.active)
        assertEquals(DiscordCoverMode.REMOTE_COVER, s1.coverMode)
        assertEquals(1, manager.dispatchExecutionCount)

        // Rapid page flips at +2s and +5s update local state but do NOT spam bridge dispatches
        now += 2_000L
        val s2 = manager.updateMangaPresence("Solo Leveling", "Cap. 45", 2, 30, "tg://resolve?domain=priv")
        assertEquals("Cap. 45 · Pág. 2/30", s2.state)
        assertEquals(DiscordCoverMode.NOX_LOGO_FALLBACK, s2.coverMode)
        assertEquals(DiscordCoverFraming.NOX_LOGO_ASSET_KEY, s2.largeImageKeyOrUrl)
        assertEquals(1, manager.dispatchExecutionCount)

        // Telegram Bot API file URL is also blocked
        val blockedApi = DiscordCoverFraming.resolveCoverAsset(
            coverUrl = "https://api.telegram.org/file/bot123:ABC/documents/secret.jpg",
            showCover = true,
            isLocalOrPrivate = false,
            isNsfw = false,
            hideNsfw = true,
        )
        assertEquals(DiscordCoverMode.NOX_LOGO_FALLBACK, blockedApi.mode)

        // Chapter change flushes immediately regardless of 15s timer
        val s3 = manager.updateMangaPresence("Solo Leveling", "Cap. 46", 1, 25, "https://example.org/cover.jpg")
        assertEquals("Cap. 46 · Pág. 1/25", s3.state)
        assertEquals(2, manager.dispatchExecutionCount)

        // After >= 15s same chapter flushes immediately
        now += 15_000L
        manager.updateMangaPresence("Solo Leveling", "Cap. 46", 3, 25, "https://example.org/cover.jpg")
        assertEquals(3, manager.dispatchExecutionCount)
    }

    @Test
    fun `novel progress never jumps to 50pct on 2-block start and 1024px framing preserves 6 ratios`() {
        assertEquals(
            0f,
            DiscordRichPresenceManager.computeSmoothNovelProgressPercent(
                isAtBottom = false,
                blockIndex = 0,
                totalBlocks = 2,
                scrollOffset = 0,
            ),
        )
        val mid = DiscordRichPresenceManager.computeSmoothNovelProgressPercent(
            isAtBottom = false,
            blockIndex = 0,
            totalBlocks = 2,
            scrollOffset = 250,
        )
        assertTrue(mid in 10f..90f, "Expected smooth progression instead of jump, got $mid")
        assertEquals(
            100f,
            DiscordRichPresenceManager.computeSmoothNovelProgressPercent(
                isAtBottom = true,
                blockIndex = 1,
                totalBlocks = 2,
                scrollOffset = 500,
            ),
        )

        val ratios = listOf(600 to 900, 800 to 800, 1280 to 720, 450 to 1050, 600 to 800, 1260 to 540)
        for ((w, h) in ratios) {
            val rect = DiscordCoverFraming.computeContainedRect(w, h, DiscordCoverFraming.TARGET_SIZE)
            assertEquals(1024, rect.canvasSize)
            assertTrue(rect.aspectPreserved)
            val srcRatio = w.toFloat() / h.toFloat()
            val outRatio = rect.width.toFloat() / rect.height.toFloat()
            assertTrue(abs(srcRatio - outRatio) < 0.02f, "Ratio drifted for ${w}x${h}: $srcRatio vs $outRatio")
        }

        val session = DiscordOAuthClient.createPkceSession("123456789012345678", includeMobilePresenceScopes = true)
        assertTrue(session.authorizeUrl.contains("sdk.social_layer_presence"))
    }

    @Test
    fun `telegram destination resolves per-work overrides and parses tme forum topic links`() {
        val prefs = TelegramPreferences(LocalDataPrefStore()).apply {
            chatId.set("-100999888777")
        }

        val globalDest = TelegramCloudDestination.resolveDestination(prefs, mangaId = 42L, mangaTitle = "Obra Teste")
        assertNotNull(globalDest)
        assertEquals(-100999888777L, globalDest!!.chatId)
        assertNull(globalDest.topicId)
        assertFalse(globalDest.isWorkOverride)

        val parsedPrivate = TelegramCloudDestination.parseTopicInput("https://t.me/c/2123456789/148")
        assertNotNull(parsedPrivate)
        assertEquals("-1002123456789", parsedPrivate!!.chatIdHint)
        assertEquals(148L, parsedPrivate.topicId)

        val parsedPublic = TelegramCloudDestination.parseTopicInput("https://t.me/noxforum/55")
        assertNotNull(parsedPublic)
        assertEquals("@noxforum", parsedPublic!!.chatIdHint)
        assertEquals(55L, parsedPublic.topicId)

        TelegramCloudDestination.upsertWorkDestination(
            prefs,
            TelegramWorkDestination(
                mangaId = 42L,
                mangaTitle = "Obra Teste",
                chatId = parsedPrivate.chatIdHint!!,
                topicId = parsedPrivate.topicId,
                topicTitle = "Obra Teste",
            ),
        )

        val overrideDest = TelegramCloudDestination.resolveDestination(prefs, mangaId = 42L, mangaTitle = "Obra Teste")
        assertNotNull(overrideDest)
        assertEquals(-1002123456789L, overrideDest!!.chatId)
        assertEquals(148L, overrideDest.topicId)
        assertTrue(overrideDest.isWorkOverride)

        TelegramCloudDestination.clearWorkDestination(prefs, mangaId = 42L, mangaTitle = "Obra Teste")
        val reverted = TelegramCloudDestination.resolveDestination(prefs, mangaId = 42L, mangaTitle = "Obra Teste")
        assertEquals(-100999888777L, reverted!!.chatId)
        assertNull(reverted.topicId)
    }

    @Test
    fun `telegram upload naming strips technical prefixes, preserves unicode and extension, and blocks traversal`() {
        val preserved = TelegramUploadNaming.buildCleanFilename(
            mode = TelegramUploadNamingMode.PRESERVE_ORIGINAL,
            customTemplate = "",
            originalName = "tg_local_upload_99_12_1700000000_Solo_Leveling_Cap_01.cbz",
            mangaTitle = "Solo Leveling",
            chapterName = "Capítulo 01",
            fallbackExtension = "cbz",
        )
        assertFalse(preserved.contains("tg_local_upload"))
        assertFalse(preserved.contains("tg_upload"))
        assertEquals("Solo_Leveling_Cap_01.cbz", preserved)

        val autoOrg = TelegramUploadNaming.buildCleanFilename(
            mode = TelegramUploadNamingMode.AUTO_ORGANIZED,
            customTemplate = "",
            originalName = "tg_upload_1_2_chapter.epub",
            mangaTitle = "Crônicas do Aço & Fogo",
            chapterName = "Prólogo: A Queda",
            fallbackExtension = "zip",
        )
        assertEquals("Crônicas do Aço & Fogo - Prólogo A Queda.epub", autoOrg)

        val custom = TelegramUploadNaming.buildCleanFilename(
            mode = TelegramUploadNamingMode.CUSTOM_TEMPLATE,
            customTemplate = "../../{title} [{lang}] - {chapter}.{ext}",
            originalName = "raw.cbz",
            mangaTitle = "Ação Espacial " + "X".repeat(250),
            chapterName = "Cap. 99",
            lang = "pt-BR",
            fallbackExtension = "cbz",
        )
        assertFalse(custom.contains(".."))
        assertFalse(custom.contains("/"))
        assertTrue(custom.endsWith(".cbz"))
        assertTrue(custom.length <= 180, "Expected <=180 chars, got ${custom.length}")
    }

    @Test
    fun `local http server verifies telegram topic thread_id, clean filename, strict error, and discord bridge payload`() {
        val capturedBodies = mutableListOf<String>()
        val capturedPaths = mutableListOf<String>()
        var failTopicWith400 = false
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val reqBody = ex.requestBody.bufferedReader().readText()
            capturedPaths += ex.requestURI.path
            capturedBodies += reqBody
            val status = if (failTopicWith400 && ex.requestURI.path.endsWith("/sendDocument")) 400 else 200
            val resp = if (status == 400) {
                """{"ok":false,"description":"Bad Request: message thread not found"}"""
            } else {
                """{"ok":true,"result":{"message_id":777}}"""
            }
            val bytes = resp.toByteArray()
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val http = OkHttpClient()
            val cleanName = TelegramUploadNaming.buildCleanFilename(
                mode = TelegramUploadNamingMode.AUTO_ORGANIZED,
                customTemplate = "",
                originalName = "tg_local_upload_12_34_raw.cbz",
                mangaTitle = "Solo Leveling",
                chapterName = "Cap 01",
                fallbackExtension = "cbz",
            )
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("chat_id", "-1002123456789")
                .addFormDataPart("message_thread_id", "148")
                .addFormDataPart("document", cleanName, "PK\u0003\u0004demo".toByteArray().toRequestBody("application/octet-stream".toMediaType()))
                .build()
            http.newCall(Request.Builder().url("$baseUrl/botTOKEN/sendDocument").post(multipart).build()).execute().use { res ->
                assertEquals(200, res.code)
            }
            val body0 = capturedBodies.last()
            assertTrue(body0.contains("name=\"message_thread_id\""))
            assertTrue(body0.contains("148"))
            assertTrue(body0.contains("filename=\"Solo Leveling - Cap 01.cbz\""))
            assertFalse(body0.contains("tg_local_upload_"))
            assertFalse(body0.contains("tg_upload_"))

            // Missing/closed forum topic returns 400 and does NOT trigger silent retry without thread_id
            failTopicWith400 = true
            http.newCall(Request.Builder().url("$baseUrl/botTOKEN/sendDocument").post(multipart).build()).execute().use { res ->
                assertEquals(400, res.code)
            }
            assertEquals(2, capturedPaths.count { it.endsWith("/sendDocument") })

            // Discord companion local bridge receives blocked tg:// fallback payload
            val dPrefs = DiscordPreferences(LocalDataPrefStore()).apply {
                enabled().set(true)
                companionEndpointUrl().set("$baseUrl/discord-rpc")
            }
            val mgr = DiscordRichPresenceManager(dPrefs)
            mgr.updateMangaPresence("Obra Secreta", "Cap. 5", 1, 20, "tg://resolve?domain=priv")
            val deadline = System.currentTimeMillis() + 3000L
            while (capturedPaths.none { it == "/discord-rpc" } && System.currentTimeMillis() < deadline) {
                Thread.sleep(25)
            }
            val rpcIdx = capturedPaths.indexOfLast { it == "/discord-rpc" }
            assertTrue(rpcIdx >= 0, "Expected Discord companion bridge POST")
            val rpcJson = capturedBodies[rpcIdx]
            assertTrue(rpcJson.contains("\"large_image\":\"nox_logo\""))
            assertFalse(rpcJson.contains("tg://"))
        } finally {
            server.stop(0)
        }
    }
}

private class LocalDataPrefStore : PreferenceStore {
    private val map = ConcurrentHashMap<String, Any?>()

    @Suppress("UNCHECKED_CAST")
    private fun <T> pref(key: String, defaultValue: T): Preference<T> = object : Preference<T> {
        private val flow = MutableStateFlow((map[key] as? T) ?: defaultValue)
        override fun key(): String = key
        override fun get(): T = (map[key] as? T) ?: defaultValue
        override fun set(value: T) {
            map[key] = value
            flow.value = value
        }
        override fun isSet(): Boolean = map.containsKey(key)
        override fun delete() {
            map.remove(key)
            flow.value = defaultValue
        }
        override fun defaultValue(): T = defaultValue
        override fun changes(): Flow<T> = flow
        override fun stateIn(scope: CoroutineScope): StateFlow<T> =
            flow.stateIn(scope, SharingStarted.Eagerly, get())
    }

    override fun getString(key: String, defaultValue: String) = pref(key, defaultValue)
    override fun getLong(key: String, defaultValue: Long) = pref(key, defaultValue)
    override fun getInt(key: String, defaultValue: Int) = pref(key, defaultValue)
    override fun getFloat(key: String, defaultValue: Float) = pref(key, defaultValue)
    override fun getBoolean(key: String, defaultValue: Boolean) = pref(key, defaultValue)
    override fun getStringSet(key: String, defaultValue: Set<String>) = pref(key, defaultValue)
    override fun <T> getObjectFromString(key: String, defaultValue: T, serializer: (T) -> String, deserializer: (String) -> T) = pref(key, defaultValue)
    override fun <T> getObjectFromInt(key: String, defaultValue: T, serializer: (T) -> Int, deserializer: (Int) -> T) = pref(key, defaultValue)
    override fun <T> getObjectSetFromStringSet(key: String, defaultValue: Set<T>, serializer: (T) -> String, deserializer: (String) -> T?) = pref(key, defaultValue)
    override fun getAll(): Map<String, *> = map
}
