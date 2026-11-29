package eu.kanade.domain.feed

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.util.UUID

@Serializable
data class SavedSearch(
    val id: String,
    val sourceId: Long,
    val name: String,
    val query: String,
)

/** Per-source saved search chips shown on the source browse screen. */
class SavedSearchPreferences(
    private val preferenceStore: PreferenceStore,
) {

    val raw: Preference<String> = preferenceStore.getString(KEY, "")

    fun all(): List<SavedSearch> {
        val value = raw.get()
        if (value.isBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<SavedSearch>>(value) }
            .getOrDefault(emptyList())
            .distinctBy { it.id }
    }

    fun forSource(sourceId: Long): List<SavedSearch> = all().filter { it.sourceId == sourceId }

    fun add(sourceId: Long, name: String, query: String): SavedSearch {
        val entry = SavedSearch(
            id = UUID.randomUUID().toString(),
            sourceId = sourceId,
            name = name.trim().ifBlank { query.trim() },
            query = query.trim(),
        )
        raw.set(json.encodeToString(all() + entry))
        return entry
    }

    fun remove(id: String) {
        raw.set(json.encodeToString(all().filterNot { it.id == id }))
    }

    companion object {
        private const val KEY = "pref_saved_searches"

        private val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
