package eu.kanade.domain.source.interactor

import eu.kanade.domain.source.service.SourcePreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import tachiyomi.domain.source.model.Pin
import tachiyomi.domain.source.model.Pins
import tachiyomi.domain.source.model.Source
import tachiyomi.domain.source.repository.SourceRepository
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class GetEnabledAnimeSources(
    private val repository: SourceRepository = Injekt.get(),
    private val preferences: SourcePreferences = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
) {

    fun subscribe(): Flow<List<Source>> {
        return combine(
            preferences.pinnedSources.changes(),
            preferences.disabledSources.changes(),
            preferences.lastUsedSource.changes(),
            repository.getSources(),
        ) { pinnedSourceIds, disabledSources, lastUsedSource, sources ->
            formatEnabledAnimeSources(
                sources = sources,
                pinnedSourceIds = pinnedSourceIds,
                disabledSources = disabledSources,
                lastUsedSource = lastUsedSource,
            )
        }
            .distinctUntilChanged()
    }

    fun snapshot(): List<Source> {
        val domainSources = sourceManager.getAll().map { src ->
            val clazz = src.javaClass
            val isAnime = src is eu.kanade.tachiyomi.animesource.AnimeSource ||
                clazz.name.contains("anime", ignoreCase = true)
            Source(
                id = src.id,
                lang = src.lang,
                name = src.name,
                supportsLatest = false,
                isStub = false,
                isNovel = false,
                isAnime = isAnime,
            )
        }
        return formatEnabledAnimeSources(
            sources = domainSources,
            pinnedSourceIds = preferences.pinnedSources.get(),
            disabledSources = preferences.disabledSources.get(),
            lastUsedSource = preferences.lastUsedSource.get(),
        )
    }

    private fun formatEnabledAnimeSources(
        sources: List<Source>,
        pinnedSourceIds: Set<String>,
        disabledSources: Set<String>,
        lastUsedSource: Long,
    ): List<Source> {
        return sources
            .filter { it.isAnime }
            .filterNot { it.id.toString() in disabledSources }
            .distinctBy { it.id }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            .flatMap {
                val flag = if ("${it.id}" in pinnedSourceIds) Pins.pinned else Pins.unpinned
                val source = it.copy(pin = flag)
                val toFlatten = mutableListOf(source)
                if (source.id == lastUsedSource) {
                    toFlatten.add(source.copy(isUsedLast = true, pin = source.pin - Pin.Actual))
                }
                toFlatten
            }
    }
}
