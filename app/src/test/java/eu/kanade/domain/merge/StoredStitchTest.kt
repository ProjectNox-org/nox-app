package eu.kanade.domain.merge

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.merge.ChapterUnit

class StoredStitchTest {

    private data class Ch(val id: Long)

    @Test
    fun `chapters outside the stored stitch are appended`() {
        val chapters = listOf(Ch(1), Ch(2), Ch(3))
        val stitch = listOf(ChapterUnit(chapterId = 1, unit = 0, copyOrder = 0))

        val result = renderStoredStitch(chapters, stitch) { it.id }

        assertEquals(listOf(1L, 2L, 3L), result.map { it.id })
    }

    @Test
    fun `stitched order is preserved`() {
        val chapters = listOf(Ch(1), Ch(2))
        val stitch = listOf(
            ChapterUnit(chapterId = 2, unit = 0, copyOrder = 0),
            ChapterUnit(chapterId = 1, unit = 1, copyOrder = 0),
        )

        val result = renderStoredStitch(chapters, stitch) { it.id }

        assertEquals(listOf(2L, 1L), result.map { it.id })
    }

    @Test
    fun `empty stitch keeps original order`() {
        val chapters = listOf(Ch(1), Ch(2))

        assertEquals(chapters, renderStoredStitch(chapters, emptyList()) { it.id })
    }
}
