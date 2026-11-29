package eu.kanade.tachiyomi.ui.browse.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.feed.FeedPreferences
import eu.kanade.domain.feed.FeedSection
import eu.kanade.domain.feed.FeedSectionKind
import eu.kanade.domain.source.interactor.GetEnabledAnimeSources
import eu.kanade.domain.source.interactor.GetEnabledNovelSources
import eu.kanade.domain.source.interactor.GetEnabledSources
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.Source
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.UUID

/**
 * Komikku-style discovery feed. The user explicitly chooses which sources/listings appear, in
 * which order, and can pin saved searches. Configuration lives in [FeedPreferences] as a small
 * JSON document, so add/remove/reorder is atomic and needs no database migration.
 */
class FeedViewModel(
    private val getEnabledSources: GetEnabledSources = Injekt.get(),
    private val getEnabledAnimeSources: GetEnabledAnimeSources = Injekt.get(),
    private val getEnabledNovelSources: GetEnabledNovelSources = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val networkToLocalManga: NetworkToLocalManga = Injekt.get(),
    private val feedPreferences: FeedPreferences = Injekt.get(),
) : ViewModel() {

    data class Row(
        val section: FeedSection,
        val entries: List<Manga>,
    )

    data class AvailableSource(
        val id: Long,
        val name: String,
        val media: String,
        val supportsLatest: Boolean,
    )

    sealed interface State {
        data object Loading : State
        data class Success(
            val rows: List<Row>,
            val isConfigured: Boolean,
        ) : State
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _availableSources = MutableStateFlow<List<AvailableSource>>(emptyList())
    val availableSources: StateFlow<List<AvailableSource>> = _availableSources.asStateFlow()

    private var job: Job? = null
    private var loadedMedia: String? = null

    fun load(media: String, force: Boolean = false) {
        if (!force && loadedMedia == media && job?.isActive == true) return
        loadedMedia = media
        job?.cancel()
        job = viewModelScope.launchIO {
            _state.value = State.Loading

            val configured = feedPreferences.sections()
                .filter { it.media == media }
            if (configured.isEmpty()) {
                _state.value = State.Success(emptyList(), isConfigured = false)
                refreshAvailableSources(media)
                return@launchIO
            }

            val rows = supervisorScope {
                configured
                    .map { section -> async { runCatching { loadSection(section) }.getOrNull() } }
                    .awaitAll()
                    .filterNotNull()
            }
            _state.value = State.Success(rows, isConfigured = true)
            refreshAvailableSources(media)
        }
    }

    private suspend fun refreshAvailableSources(media: String) {
        val sources = runCatching {
            when (media) {
                "Anime" -> getEnabledAnimeSources.subscribe().first()
                "Novel" -> getEnabledNovelSources.subscribe().first()
                else -> getEnabledSources.subscribe().first()
            }
        }.getOrDefault(emptyList())

        _availableSources.value = sources
            .distinctBy { it.id }
            .mapNotNull { source -> source.toAvailable(media) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    private fun Source.toAvailable(media: String): AvailableSource? {
        val extension = sourceManager.get(id) ?: return null
        val supportsLatest = when (extension) {
            is AnimeCatalogueSource -> extension.supportsLatest
            is CatalogueSource -> extension.supportsLatest
            else -> false
        }
        return AvailableSource(id = id, name = name, media = media, supportsLatest = supportsLatest)
    }

    private suspend fun loadSection(section: FeedSection): Row? {
        val extension = sourceManager.get(section.sourceId) ?: return null
        val entries = when (extension) {
            is AnimeCatalogueSource -> loadAnime(extension, section)
            is CatalogueSource -> loadManga(extension, section)
            else -> return null
        }.take(ENTRIES_PER_ROW)

        if (entries.isEmpty()) return null
        val local = networkToLocalManga(entries.map { it.toDomainManga(section.sourceId) })
        return Row(section, local)
    }

    private suspend fun loadAnime(source: AnimeCatalogueSource, section: FeedSection): List<SAnime> =
        when (section.kind) {
            FeedSectionKind.POPULAR -> source.getPopularAnime(1).animes
            FeedSectionKind.LATEST -> source.getLatestUpdates(1).animes
            FeedSectionKind.SEARCH -> source.getSearchAnime(1, section.query, source.getFilterList()).animes
        }

    private suspend fun loadManga(source: CatalogueSource, section: FeedSection): List<SManga> =
        when (section.kind) {
            FeedSectionKind.POPULAR -> source.getPopularManga(1).mangas
            FeedSectionKind.LATEST -> source.getLatestUpdates(1).mangas
            FeedSectionKind.SEARCH -> source.getSearchManga(1, section.query, source.getFilterList()).mangas
        }

    fun addSection(source: AvailableSource, kind: FeedSectionKind, query: String = "") {
        feedPreferences.add(
            FeedSection(
                id = UUID.randomUUID().toString(),
                sourceId = source.id,
                sourceName = source.name,
                media = source.media,
                kind = kind,
                query = query,
            ),
        )
        loadedMedia = null
        load(source.media, force = true)
    }

    fun removeSection(sectionId: String, media: String) {
        feedPreferences.remove(sectionId)
        loadedMedia = null
        load(media, force = true)
    }

    fun moveSection(sectionId: String, delta: Int, media: String) {
        feedPreferences.move(sectionId, delta)
        loadedMedia = null
        load(media, force = true)
    }

    /** Seeds one "Latest" row per enabled source, capped so the first setup stays fast. */
    fun useEnabledSources(media: String) {
        viewModelScope.launchIO {
            if (_availableSources.value.isEmpty()) {
                refreshAvailableSources(media)
            }
            val existing = feedPreferences.sections()
            val additions = _availableSources.value.map { source ->
                FeedSection(
                    id = UUID.randomUUID().toString(),
                    sourceId = source.id,
                    sourceName = source.name,
                    media = media,
                    kind = if (source.supportsLatest) FeedSectionKind.LATEST else FeedSectionKind.POPULAR,
                    query = "",
                )
            }
            if (additions.isNotEmpty()) {
                feedPreferences.save(existing + additions)
            }
            loadedMedia = null
            load(media, force = true)
        }
    }

    fun sectionsFor(media: String): List<FeedSection> = feedPreferences.sections().filter { it.media == media }

    private companion object {
        const val ENTRIES_PER_ROW = 12
    }
}
