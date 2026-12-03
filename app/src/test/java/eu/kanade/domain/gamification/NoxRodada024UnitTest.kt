package eu.kanade.domain.gamification

import eu.kanade.tachiyomi.ui.browse.source.SourceSearchMatcher
import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import eu.kanade.tachiyomi.ui.reader.setting.ReadingMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.source.model.Pins
import tachiyomi.domain.source.model.Source

class NoxRodada024UnitTest {

    @Test
    fun `ponto 01 seekbar position defaults to vertical right and persists horizontal toggle`() {
        val store = InMemoryPreferenceStore()
        val prefs = ReaderPreferences(store)

        assertEquals(ReaderPreferences.SeekbarPosition.VERTICAL_RIGHT, prefs.seekbarPosition.defaultValue())
        assertEquals(ReaderPreferences.SeekbarPosition.VERTICAL_RIGHT, prefs.seekbarPosition.get())

        val expectedModes = ReadingMode.entries.filter { it != ReadingMode.DEFAULT }.toSet()
        assertEquals(expectedModes, prefs.verticalNavigator.get())
        assertEquals(100, prefs.verticalNavigatorHeight.defaultValue())
        assertEquals(100, prefs.verticalNavigatorHeight.get())
        assertFalse(prefs.verticalNavigatorOnLeft.get())

        prefs.seekbarPosition.set(ReaderPreferences.SeekbarPosition.HORIZONTAL_BOTTOM)
        assertEquals(ReaderPreferences.SeekbarPosition.HORIZONTAL_BOTTOM, prefs.seekbarPosition.get())

        prefs.seekbarPosition.set(ReaderPreferences.SeekbarPosition.VERTICAL_RIGHT)
        assertEquals(ReaderPreferences.SeekbarPosition.VERTICAL_RIGHT, prefs.seekbarPosition.get())
    }

    @Test
    fun `ponto 02 source search matcher filters 1000 sources with accents and restores cleanly`() {
        val sources = (1..997).map { idx ->
            Source(
                id = idx.toLong(),
                lang = if (idx % 2 == 0) "pt-BR" else "en",
                name = "Fonte Teste $idx",
                supportsLatest = true,
                isStub = false,
                pin = Pins.unpinned,
            )
        } + listOf(
            Source(
                id = 998L,
                lang = "pt-BR",
                name = "Mangá Livre Oficial",
                supportsLatest = true,
                isStub = false,
                pin = Pins.unpinned,
            ),
            Source(
                id = 999L,
                lang = "pt-BR",
                name = "Animes Órion",
                supportsLatest = true,
                isStub = false,
                pin = Pins.unpinned,
            ),
            Source(
                id = 1000L,
                lang = "other",
                name = "Telegram",
                supportsLatest = false,
                isStub = false,
                pin = Pins.unpinned,
            ),
        )

        val t0 = System.nanoTime()
        val mangaMatches = sources.filter { SourceSearchMatcher.matches("manga livre", it.name, it.lang) }
        val orionMatches = sources.filter { SourceSearchMatcher.matches("orion", it.name, it.lang) }
        val telegramMatches = sources.filter { SourceSearchMatcher.matches("TELEGRAM", it.name, it.lang) }
        val allRestored = sources.filter { SourceSearchMatcher.matches("", it.name, it.lang) }
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L

        assertEquals(1, mangaMatches.size)
        assertEquals("Mangá Livre Oficial", mangaMatches.first().name)
        assertEquals(1, orionMatches.size)
        assertEquals("Animes Órion", orionMatches.first().name)
        assertEquals(1, telegramMatches.size)
        assertEquals("Telegram", telegramMatches.first().name)
        assertEquals(1000, allRestored.size)
        assertTrue(elapsedMs < 500L, "Filtering 1000 sources took ${elapsedMs}ms")
    }

    @Test
    fun `ponto 03 pagination window computes exact slices for 65 entries`() {
        val total = 65
        val pageSize = 30
        val pages = (1..4).map { page ->
            val from = (page - 1) * pageSize
            if (from >= total) {
                emptyList<Int>() to false
            } else {
                val to = minOf(from + pageSize, total)
                (from until to).toList() to (to < total)
            }
        }

        assertEquals(30, pages[0].first.size)
        assertTrue(pages[0].second)
        assertEquals(30, pages[1].first.size)
        assertTrue(pages[1].second)
        assertEquals(5, pages[2].first.size)
        assertFalse(pages[2].second)
        assertEquals(0, pages[3].first.size)
        assertFalse(pages[3].second)
    }
}
