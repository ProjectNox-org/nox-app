package eu.kanade.translation

import eu.kanade.translation.api.ApiCredentialProfile
import eu.kanade.translation.api.ApiCredentialsStore
import eu.kanade.translation.api.ApiProviderMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.domain.translation.TranslationPreferences
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class NoxRodada030AutoTranslateDownloadTest {

    @Test
    fun `auto translate skips automatically when source language matches target language`() {
        val decisionSame = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "pt-BR",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("en", "ja", "ko", "pt"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_ALWAYS,
            legacyPerMangaEnabled = true,
            onlyWifi = false,
            onlyCharging = false,
            isWifiConnected = true,
            isCharging = true,
        )
        assertFalse(decisionSame.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.SAME_LANGUAGE_SKIPPED, decisionSame.reason)
        assertTrue(AutoTranslateDownloadPolicy.isSameLanguage("zh_CN", "zh-Hans"))
    }

    @Test
    fun `auto translate honors hierarchy per-manga then per-source then global plus wifi and battery constraints`() {
        // Global enabled + allowed language ("en") -> Allowed
        val allowedGlobal = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "en",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("en", "ja", "ko", "zh"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            legacyPerMangaEnabled = false,
            onlyWifi = true,
            onlyCharging = true,
            isWifiConnected = true,
            isCharging = true,
        )
        assertTrue(allowedGlobal.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.ALLOWED_BY_GLOBAL_POLICY, allowedGlobal.reason)

        // Language filtered out ("fr") -> Skipped by global filter
        val langFiltered = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "fr",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("en", "ja"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            legacyPerMangaEnabled = false,
            onlyWifi = false,
            onlyCharging = false,
            isWifiConnected = true,
            isCharging = false,
        )
        assertFalse(langFiltered.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.SOURCE_LANGUAGE_FILTERED, langFiltered.reason)

        // Per-manga ALWAYS overrides source NEVER
        val mangaAlwaysOverrides = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "ja",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = false,
            allowedSourceLanguages = emptySet(),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_NEVER,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_ALWAYS,
            legacyPerMangaEnabled = false,
            onlyWifi = false,
            onlyCharging = false,
            isWifiConnected = false,
            isCharging = false,
        )
        assertTrue(mangaAlwaysOverrides.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.ALLOWED_BY_MANGA_RULE, mangaAlwaysOverrides.reason)

        // Wi-Fi constraint defers job on cellular network
        val blockedWifi = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "en",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("en"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            legacyPerMangaEnabled = false,
            onlyWifi = true,
            onlyCharging = false,
            isWifiConnected = false,
            isCharging = true,
        )
        assertFalse(blockedWifi.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.WAITING_FOR_WIFI, blockedWifi.reason)
    }

    @Test
    fun `api credential store manages primary fallback order and never exposes raw secret`() {
        val prefs = TranslationPreferences(MutableTestPreferenceStore())
        val first = ApiCredentialProfile(
            id = "p1",
            providerId = ApiProviderMetadata.PROVIDER_TRANS_AZURE,
            label = "Azure F0 Primary",
            apiKey = "abcd1234supersecret9876",
            region = "brazilsouth",
            isPrimary = true,
            priority = 0,
        )
        val second = ApiCredentialProfile(
            id = "p2",
            providerId = ApiProviderMetadata.PROVIDER_TRANS_AZURE,
            label = "Azure Backup",
            apiKey = "zyxw9999backupkey1111",
            region = "eastus",
            isPrimary = false,
            priority = 1,
        )
        ApiCredentialsStore.upsert(prefs, first)
        ApiCredentialsStore.upsert(prefs, second)

        val ordered = ApiCredentialsStore.resolveOrderedCredentials(
            preferences = prefs,
            providerId = ApiProviderMetadata.PROVIDER_TRANS_AZURE,
            legacyKey = prefs.azureTranslatorApiKey().get(),
            legacyRegion = prefs.azureTranslatorRegion().get(),
        )
        assertEquals(listOf("p1", "p2"), ordered.map { it.id })

        ApiCredentialsStore.setPrimary(prefs, "p2")
        val reordered = ApiCredentialsStore.forProvider(prefs, ApiProviderMetadata.PROVIDER_TRANS_AZURE)
        assertEquals("p2", reordered.first().id)
        assertEquals("zyxw9999backupkey1111", prefs.azureTranslatorApiKey().get())

        val redacted = ApiCredentialsStore.redactSecret("abcd1234supersecret9876")
        assertFalse(redacted.contains("supersecret"))
        assertTrue(redacted.startsWith("abcd") && redacted.endsWith("9876"))
    }

    @Test
    fun `translation queue store persists atomic checkpoints across restarts`(@TempDir tempDir: File) {
        val queueFile = File(tempDir, "translation_queue.json")
        val store1 = TranslationQueueStore(queueFile)
        store1.upsert(
            PersistedTranslationJob(
                chapterId = 42L,
                mangaId = 7L,
                mangaTitle = "Solo Leveling",
                chapterName = "Cap. 10",
                scanlator = "Nox",
                sourceId = 1L,
                fromLangName = "KOREAN",
                toLangName = "PORTUGUESE",
                origin = "DOWNLOAD_COMPLETION",
                state = PersistedTranslationState.EXTRACTING_OCR,
                totalPages = 20,
            ),
        )
        store1.markPageCompleted(chapterId = 42L, pageIndex = 0, totalPages = 20)
        store1.markPageCompleted(chapterId = 42L, pageIndex = 1, totalPages = 20)
        store1.updateState(42L, PersistedTranslationState.PAUSED)

        // Simulate app restart with a fresh TranslationQueueStore instance reading the same file
        val store2 = TranslationQueueStore(queueFile)
        val resumable = store2.resumableJobs()
        assertEquals(1, resumable.size)
        val restored = resumable.single()
        assertEquals(PersistedTranslationState.PAUSED, restored.state)
        assertEquals(setOf(0, 1), restored.completedPages)
        assertEquals(20, restored.totalPages)
    }
}

private class MutableTestPreferenceStore : PreferenceStore {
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
