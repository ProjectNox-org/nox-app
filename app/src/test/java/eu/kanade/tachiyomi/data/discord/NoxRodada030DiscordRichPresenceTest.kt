package eu.kanade.tachiyomi.data.discord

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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class NoxRodada030DiscordRichPresenceTest {

    private fun mutablePrefs(): DiscordPreferences = DiscordPreferences(MutableDiscordTestStore())

    @Test
    fun `discord rich presence is disabled by default with empty application id`() {
        val prefs = mutablePrefs()
        assertFalse(prefs.enabled().get())
        assertEquals("", prefs.applicationId().get())

        val manager = DiscordRichPresenceManager(prefs)
        val snap = manager.updateMangaPresence(
            title = "Chainsaw Man",
            chapterName = "Cap. 180",
            currentPage = 3,
            totalPages = 19,
            coverUrl = "https://example.org/csm.jpg",
        )
        assertFalse(snap.active)
        assertEquals("disabled", snap.suppressedReason)
    }

    @Test
    fun `anime pause freezes timestamp and novel computes real reading percentage`() {
        val prefs = mutablePrefs().apply {
            enabled().set(true)
            showAnime().set(true)
            showNovel().set(true)
            freezeTimerOnPause().set(true)
        }
        var now = 1_700_000_000_000L
        val manager = DiscordRichPresenceManager(prefs, clockMs = { now })

        val playing = manager.updateAnimePresence(
            title = "Sousou no Frieren",
            episodeLabel = "Ep. 28",
            positionMs = 600_000L,
            durationMs = 1_440_000L,
            isPaused = false,
            coverUrl = "https://example.org/frieren.jpg",
        )
        assertTrue(playing.active)
        assertFalse(playing.isPaused)
        assertNotNull(playing.startTimestampMs)
        assertNotNull(playing.endTimestampMs)

        val paused = manager.updateAnimePresence(
            title = "Sousou no Frieren",
            episodeLabel = "Ep. 28",
            positionMs = 600_000L,
            durationMs = 1_440_000L,
            isPaused = true,
            coverUrl = "https://example.org/frieren.jpg",
        )
        assertTrue(paused.active)
        assertTrue(paused.isPaused)
        assertNull(paused.startTimestampMs, "Paused anime timestamp must be frozen/cleared")
        assertNull(paused.endTimestampMs, "Paused anime end timestamp must be frozen/cleared")
        assertTrue(paused.state.startsWith("Pausado"))

        val novel = manager.updateNovelPresence(
            title = "Lord of the Mysteries",
            chapterName = "Cap. 120",
            progressPercent = 47.8f,
            coverUrl = "https://example.org/lotm.jpg",
        )
        assertTrue(novel.active)
        assertEquals(DiscordMediaType.NOVEL, novel.mediaType)
        assertTrue(novel.state.contains("47.8%"))
    }

    @Test
    fun `privacy gates mask nsfw incognito and local covers using nox fallback`() {
        val prefs = mutablePrefs().apply {
            enabled().set(true)
            hideNsfw().set(true)
            hideInIncognito().set(true)
        }
        val manager = DiscordRichPresenceManager(prefs)

        val incognito = manager.updateMangaPresence(
            title = "Secret Manga",
            chapterName = "Cap. 1",
            currentPage = 1,
            totalPages = 10,
            coverUrl = "https://example.org/a.jpg",
            isIncognito = true,
        )
        assertFalse(incognito.active)
        assertEquals("incognito_hidden", incognito.suppressedReason)

        val nsfw = manager.updateMangaPresence(
            title = "Adult Series",
            chapterName = "Cap. 1",
            currentPage = 1,
            totalPages = 10,
            coverUrl = "https://example.org/nsfw.jpg",
            isNsfw = true,
        )
        assertFalse(nsfw.active)
        assertEquals("nsfw_hidden", nsfw.suppressedReason)

        val local = manager.updateMangaPresence(
            title = "Local CBZ",
            chapterName = "Cap. 2",
            currentPage = 5,
            totalPages = 30,
            coverUrl = "content://local/cover.jpg",
            isLocalOrPrivate = true,
        )
        assertTrue(local.active)
        assertEquals(DiscordCoverMode.NOX_LOGO_FALLBACK, local.coverMode)
        assertEquals(DiscordCoverFraming.NOX_LOGO_ASSET_KEY, local.largeImageKeyOrUrl)
    }

    @Test
    fun `cover framing preserves aspect ratio without cropping and pkce generates s256 challenge`() {
        val rect = DiscordCoverFraming.computeContainedRect(srcWidth = 800, srcHeight = 1200, targetSize = 512)
        assertTrue(rect.aspectPreserved)
        val inputRatio = 800f / 1200f
        val outputRatio = rect.width.toFloat() / rect.height.toFloat()
        assertTrue(abs(inputRatio - outputRatio) < 0.02f, "Aspect ratio drifted: $inputRatio vs $outputRatio")

        assertFalse(DiscordOAuthClient.isValidApplicationId("12345"))
        assertTrue(DiscordOAuthClient.isValidApplicationId("123456789012345678"))
        val session = DiscordOAuthClient.createPkceSession("123456789012345678")
        assertTrue(session.authorizeUrl.contains("code_challenge_method=S256"))
        assertTrue(session.authorizeUrl.contains("client_id=123456789012345678"))
        assertEquals(DiscordOAuthClient.computeS256Challenge(session.codeVerifier), session.codeChallenge)
    }
}

private class MutableDiscordTestStore : PreferenceStore {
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
