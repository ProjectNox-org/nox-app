package eu.kanade.tachiyomi.data.discord

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.discord.DiscordPreferences
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap

class NoxRodada033DiscordTest {

    @Test
    fun `pkce s256 session resolves application id and completes loopback oauth exchange and profile`() = runBlocking {
        assertEquals("987654321098765432", DiscordOAuthClient.resolveApplicationId("", "987654321098765432"))
        assertEquals("111222333444555666", DiscordOAuthClient.resolveApplicationId("111222333444555666", "987654321098765432"))
        assertEquals("", DiscordOAuthClient.resolveApplicationId("invalid", ""))

        val session = DiscordOAuthClient.createPkceSession("111222333444555666")
        assertTrue(session.authorizeUrl.contains("code_challenge_method=S256"))
        assertTrue(session.authorizeUrl.contains("client_id=111222333444555666"))
        assertFalse(session.authorizeUrl.contains("client_secret"))
        assertEquals(DiscordOAuthClient.computeS256Challenge(session.codeVerifier), session.codeChallenge)

        val server = com.sun.net.httpserver.HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var observedVerifier = ""
        server.createContext("/oauth2/token") { ex ->
            val body = ex.requestBody.bufferedReader().readText()
            observedVerifier = Regex("""code_verifier=([^&]+)""").find(body)?.groupValues?.get(1).orEmpty()
            val json = """{"access_token":"tok_pkce_ok_123","token_type":"Bearer","expires_in":604800}"""
            val bytes = json.toByteArray()
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/users/@me") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization")
            val json = if (auth == "Bearer tok_pkce_ok_123") {
                """{"id":"555666777","username":"nox_reader","global_name":"Nox Reader","avatar":"abc999"}"""
            } else {
                """{"message":"Unauthorized"}"""
            }
            val status = if (auth == "Bearer tok_pkce_ok_123") 200 else 401
            val bytes = json.toByteArray()
            ex.sendResponseHeaders(status, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val http = OkHttpClient()
            val token = DiscordOAuthClient.exchangeCodeForToken(
                applicationId = "111222333444555666",
                code = "auth_code_xyz",
                codeVerifier = session.codeVerifier,
                tokenUrl = "$baseUrl/oauth2/token",
                httpClient = http,
            )
            assertEquals("tok_pkce_ok_123", token)
            assertEquals(session.codeVerifier, observedVerifier)

            val encryptedOrPass = DiscordOAuthClient.encryptToken(token!!)
            assertEquals(token, DiscordOAuthClient.decryptToken(encryptedOrPass))

            val user = DiscordOAuthClient.fetchCurrentUser(
                accessToken = encryptedOrPass,
                userMeUrl = "$baseUrl/users/@me",
                httpClient = http,
            )
            assertNotNull(user)
            assertEquals("nox_reader", user!!.username)
            assertEquals("https://cdn.discordapp.com/avatars/555666777/abc999.png?size=256", user.avatarUrl)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `global app navigation presence respects gates, 2_5s debounce, timestamps, and background clear`() {
        val prefs = DiscordPreferences(Discord033PrefStore()).apply {
            enabled().set(true)
            showAppNavigation().set(true)
            showTimestamp().set(true)
            hideInIncognito().set(true)
        }
        var now = 1_700_000_000_000L
        val manager = DiscordRichPresenceManager(prefs, clockMs = { now })

        val lib = manager.updateAppNavigationPresence(DiscordAppScreen.LIBRARY)
        assertTrue(lib.active)
        assertEquals(DiscordMediaType.NAVIGATION, lib.mediaType)
        assertEquals(DiscordAppScreen.LIBRARY.displayName, lib.state)
        assertNotNull(lib.startTimestampMs)
        assertEquals(1, manager.dispatchExecutionCount)

        // Rapid switch within 2.5s updates UI preview without spamming dispatch count
        now += 1_000L
        val browse = manager.updateAppNavigationPresence(DiscordAppScreen.BROWSE)
        assertEquals(DiscordAppScreen.BROWSE.displayName, browse.state)
        assertEquals(1, manager.dispatchExecutionCount)

        // After >= 2.5s elapsed, dispatches cleanly
        now += 2_600L
        val settings = manager.updateAppNavigationPresence(DiscordAppScreen.SETTINGS)
        assertEquals(DiscordAppScreen.SETTINGS.displayName, settings.state)
        assertEquals(2, manager.dispatchExecutionCount)

        // Incognito hides navigation presence immediately
        val incog = manager.updateAppNavigationPresence(DiscordAppScreen.MORE, isIncognito = true)
        assertFalse(incog.active)
        assertEquals("incognito_hidden", incog.suppressedReason)

        // Turning showTimestamp off nulls timestamps
        prefs.showTimestamp().set(false)
        now += 3_000L
        val noTs = manager.updateAppNavigationPresence(DiscordAppScreen.UPDATES)
        assertTrue(noTs.active)
        assertNull(noTs.startTimestampMs)

        // Background clearPresence disables active snapshot
        manager.clearPresence()
        assertFalse(manager.state.value.active)
        assertEquals("cleared", manager.state.value.suppressedReason)

        // Disabling global nav suppresses navigation presence while keeping reading RPC functional
        prefs.showAppNavigation().set(false)
        val navDisabled = manager.updateAppNavigationPresence(DiscordAppScreen.LIBRARY)
        assertFalse(navDisabled.active)
        assertEquals("media_type_disabled", navDisabled.suppressedReason)
    }

    @Test
    fun `callback code extractor validates state match and scheme`() {
        val valid = "nox-discord://oauth/callback?code=abc123&state=st99"
        val wrongState = "nox-discord://oauth/callback?code=abc123&state=bad"
        val wrongScheme = "https://oauth/callback?code=abc123&state=st99"
        assertEquals("abc123", DiscordOAuthClient.extractCallbackCode(valid, "st99"))
        assertNull(DiscordOAuthClient.extractCallbackCode(wrongState, "st99"))
        assertNull(DiscordOAuthClient.extractCallbackCode(wrongScheme, "st99"))
    }
}

private class Discord033PrefStore : PreferenceStore {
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
