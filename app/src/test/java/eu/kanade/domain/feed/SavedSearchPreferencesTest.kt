package eu.kanade.domain.feed

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore

class SavedSearchPreferencesTest {

    @Test
    fun `searches are scoped by source`() {
        val preferences = SavedSearchPreferences(InMemoryPreferenceStore())
        preferences.add(sourceId = 10, name = "Ação", query = "action")
        preferences.add(sourceId = 20, name = "Romance", query = "romance")

        assertEquals(listOf("action"), preferences.forSource(10).map { it.query })
        assertEquals(2, preferences.all().size)
    }

    @Test
    fun `removing a chip keeps the others`() {
        val preferences = SavedSearchPreferences(InMemoryPreferenceStore())
        val first = preferences.add(sourceId = 10, name = "A", query = "a")
        preferences.add(sourceId = 10, name = "B", query = "b")

        preferences.remove(first.id)

        assertEquals(listOf("b"), preferences.forSource(10).map { it.query })
    }

    @Test
    fun `blank name falls back to the query`() {
        val preferences = SavedSearchPreferences(InMemoryPreferenceStore())

        val entry = preferences.add(sourceId = 10, name = "  ", query = "solo leveling")

        assertEquals("solo leveling", entry.name)
    }
}
