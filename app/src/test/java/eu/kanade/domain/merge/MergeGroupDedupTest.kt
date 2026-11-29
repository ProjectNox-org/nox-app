package eu.kanade.domain.merge

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MergeGroupDedupTest {

    private data class Item(val id: Long)

    @Test
    fun `standalone entries are never dropped`() {
        val items = listOf(Item(1), Item(2), Item(3), Item(4))

        val result = items.dedupeByMergeGroup(mapOf(1L to 10L, 2L to 10L)) { it.id }

        assertEquals(listOf(1L, 3L, 4L), result.map { it.id })
    }

    @Test
    fun `one entry is kept per group`() {
        val items = listOf(Item(1), Item(2), Item(3), Item(4), Item(5))

        val result = items.dedupeByMergeGroup(mapOf(1L to 10L, 2L to 10L, 3L to 20L, 4L to 20L)) { it.id }

        assertEquals(listOf(1L, 3L, 5L), result.map { it.id })
    }

    @Test
    fun `empty membership keeps the original list`() {
        val items = listOf(Item(1), Item(2))

        assertEquals(items, items.dedupeByMergeGroup(emptyMap()) { it.id })
    }
}
