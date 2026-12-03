package eu.kanade.domain.manga

import tachiyomi.domain.manga.interactor.GetLibraryManga

/**
 * Lightweight "taste profile" inspired by Reikai: weights the tags the user actually reads,
 * bookmarks or tracks, so the related row can prioritise the genres they engage with.
 */
class TasteProfile(
    private val getLibraryManga: GetLibraryManga,
) {

    suspend fun tagWeights(): Map<String, Int> {
        val weights = HashMap<String, Int>()
        runCatching { getLibraryManga.await() }.getOrDefault(emptyList()).forEach { item ->
            val engagement = when {
                item.hasBookmarks -> 4
                item.hasStarted -> 3
                item.manga.favorite -> 1
                else -> 0
            }
            if (engagement == 0) return@forEach
            item.manga.genre.orEmpty()
                .map { it.trim().lowercase() }
                .filter { it.isNotEmpty() }
                .forEach { tag -> weights[tag] = (weights[tag] ?: 0) + engagement }
        }
        return weights
    }

    fun score(genres: List<String>?, weights: Map<String, Int>): Int =
        genres.orEmpty().sumOf { weights[it.trim().lowercase()] ?: 0 }
}
