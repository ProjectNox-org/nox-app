package eu.kanade.tachiyomi.ui.browse.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.source.interactor.GetEnabledAnimeSources
import eu.kanade.domain.source.interactor.GetEnabledSources
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.extension.novel.NovelExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.browse.source.SourceSearchMatcher
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.model.Pin
import tachiyomi.domain.source.model.Source
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Paginated, source-scalable Komikku-style feed.
 * Removes the hard 12-source cutoff while protecting against fan-out overload across 500–1000+ sources
 * via bounded batching (`BATCH_SIZE = 16`), bounded concurrency (`MAX_CONCURRENCY = 4`),
 * per-source timeouts, and incremental "Load more sources" pagination.
 */
class FeedViewModel(
    private val getEnabledSources: GetEnabledSources = Injekt.get(),
    private val getEnabledAnimeSources: GetEnabledAnimeSources = Injekt.get(),
    private val novelExtensionManager: NovelExtensionManager = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val networkToLocalManga: NetworkToLocalManga = Injekt.get(),
) : ViewModel() {

    data class Row(
        val source: Source,
        val entries: List<Manga>,
    ) {
        constructor(
            sourceId: Long,
            sourceName: String,
            sourceLang: String,
            entries: List<Manga>,
        ) : this(
            source = Source(
                id = sourceId,
                lang = sourceLang,
                name = sourceName,
                supportsLatest = true,
                isStub = false,
            ),
            entries = entries,
        )

        val sourceId: Long get() = source.id
        val sourceName: String get() = source.name
        val sourceLang: String get() = source.lang
        val rowKey: String get() = "${source.id}_${source.lang}"
    }

    sealed interface State {
        data object Loading : State
        data class Success(
            val rows: List<Row>,
            val isRefreshing: Boolean = false,
            val isLoadingMore: Boolean = false,
            val hasMore: Boolean = false,
            val loadedSourcesCount: Int = 0,
            val totalSourcesCount: Int = 0,
            val failedSources: Int = 0,
            val searchQuery: String? = null,
        ) : State
    }

    private data class CachedFeed(
        val allSources: List<SourceCandidate>,
        val rows: List<Row>,
        val nextOffset: Int,
        val failedSources: Int,
    )

    private sealed interface SourceCandidate {
        data class Standard(val source: Source) : SourceCandidate
        data class Novel(val catalogue: CatalogueSource) : SourceCandidate
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _searchQuery = MutableStateFlow<String?>(null)
    val searchQuery: StateFlow<String?> = _searchQuery.asStateFlow()

    private var job: Job? = null
    private var lastKey: Pair<String, Boolean>? = null
    private val cache = mutableMapOf<Pair<String, Boolean>, CachedFeed>()

    fun search(query: String?) {
        _searchQuery.value = query
        val key = lastKey ?: return
        val cached = cache[key] ?: return
        emitSuccess(cached, isRefreshing = false, isLoadingMore = false)
    }

    fun load(media: String, popular: Boolean = false, forceRefresh: Boolean = false) {
        val key = media to popular
        if (!forceRefresh && lastKey == key && _state.value is State.Success) return
        if (!forceRefresh) {
            cache[key]?.let { cached ->
                lastKey = key
                emitSuccess(cached, isRefreshing = false, isLoadingMore = false)
                return
            }
        }

        lastKey = key
        job?.cancel()
        job = viewModelScope.launchIO {
            val previous = cache[key]
            if (forceRefresh && previous != null && previous.rows.isNotEmpty()) {
                emitSuccess(previous, isRefreshing = true, isLoadingMore = false)
            } else {
                _state.value = State.Loading
            }

            val allCandidates: List<SourceCandidate> = if (media == "Novel") {
                novelExtensionManager.installedExtensions.value
                    .flatMap { it.sources }
                    .distinctBy { it.id }
                    .map { SourceCandidate.Novel(it) }
            } else {
                val sources = runCatching {
                    when (media) {
                        "Anime" -> getEnabledAnimeSources.subscribe().first()
                        else -> getEnabledSources.subscribe().first()
                    }
                }.getOrDefault(emptyList())
                    .distinctBy { it.id }
                    .sortedWith(
                        compareByDescending<Source> { it.isUsedLast }
                            .thenByDescending { Pin.Actual in it.pin }
                            .thenBy { it.name.lowercase() },
                    )
                sources.map { SourceCandidate.Standard(it) }
            }

            val firstSlice = allCandidates.take(BATCH_SIZE)
            val (firstRows, failed) = fetchBatch(firstSlice, popular)
            val initialFeed = CachedFeed(
                allSources = allCandidates,
                rows = firstRows.distinctBy { it.rowKey },
                nextOffset = firstSlice.size,
                failedSources = failed,
            )
            cache[key] = initialFeed
            emitSuccess(initialFeed, isRefreshing = false, isLoadingMore = false)
        }
    }

    fun loadMore() {
        val key = lastKey ?: return
        val cached = cache[key] ?: return
        if (cached.nextOffset >= cached.allSources.size) return

        job?.cancel()
        job = viewModelScope.launchIO {
            emitSuccess(cached, isRefreshing = false, isLoadingMore = true)
            val nextSlice = cached.allSources.drop(cached.nextOffset).take(BATCH_SIZE)
            val (moreRows, moreFailed) = fetchBatch(nextSlice, key.second)
            val merged = (cached.rows + moreRows).distinctBy { it.rowKey }
            val updated = cached.copy(
                rows = merged,
                nextOffset = cached.nextOffset + nextSlice.size,
                failedSources = cached.failedSources + moreFailed,
            )
            cache[key] = updated
            emitSuccess(updated, isRefreshing = false, isLoadingMore = false)
        }
    }

    private suspend fun fetchBatch(
        candidates: List<SourceCandidate>,
        popular: Boolean,
    ): Pair<List<Row>, Int> {
        val semaphore = Semaphore(MAX_CONCURRENCY)
        var failed = 0
        val rows = supervisorScope {
            candidates.map { candidate ->
                async {
                    semaphore.withPermit {
                        val res = withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
                            runCatching {
                                when (candidate) {
                                    is SourceCandidate.Standard -> loadRow(candidate.source, popular)
                                    is SourceCandidate.Novel -> loadNovelRow(candidate.catalogue, popular)
                                }
                            }.getOrNull()
                        }
                        if (res == null) failed++
                        res
                    }
                }
            }.awaitAll().filterNotNull()
        }
        return rows to failed
    }

    private fun emitSuccess(
        cached: CachedFeed,
        isRefreshing: Boolean,
        isLoadingMore: Boolean,
    ) {
        val query = _searchQuery.value
        val filteredRows = if (query.isNullOrBlank()) {
            cached.rows
        } else {
            cached.rows.filter { row ->
                SourceSearchMatcher.matches(query, row.sourceName, row.sourceLang) ||
                    row.entries.any { SourceSearchMatcher.matches(query, it.title) }
            }
        }
        _state.value = State.Success(
            rows = filteredRows,
            isRefreshing = isRefreshing,
            isLoadingMore = isLoadingMore,
            hasMore = cached.nextOffset < cached.allSources.size,
            loadedSourcesCount = cached.nextOffset,
            totalSourcesCount = cached.allSources.size,
            failedSources = cached.failedSources,
            searchQuery = query,
        )
    }

    private suspend fun loadRow(source: Source, popular: Boolean): Row? {
        val extension = sourceManager.get(source.id) ?: return null
        val items = when (extension) {
            is AnimeCatalogueSource -> if (popular) {
                extension.getPopularAnime(1).animes
            } else {
                extension.getLatestUpdates(1).animes
            }
            is CatalogueSource -> if (popular) {
                extension.getPopularManga(1).mangas
            } else {
                extension.getLatestUpdates(1).mangas
            }
            else -> return null
        }.take(ENTRIES_PER_ROW)
        if (items.isEmpty()) return null

        val local = networkToLocalManga(items.map { it.toDomainManga(source.id) })
            .distinctBy { it.id }
        return Row(
            source = source,
            entries = local,
        )
    }

    private suspend fun loadNovelRow(source: CatalogueSource, popular: Boolean): Row? {
        val items = if (popular) {
            source.getPopularManga(1).mangas
        } else {
            source.getLatestUpdates(1).mangas
        }.take(ENTRIES_PER_ROW)
        if (items.isEmpty()) return null

        val local = networkToLocalManga(items.map { it.toDomainManga(source.id) })
            .distinctBy { it.id }
        val domainSource = Source(
            id = source.id,
            lang = source.lang,
            name = source.name,
            supportsLatest = source.supportsLatest,
            isStub = false,
            isNovel = true,
        )
        return Row(
            source = domainSource,
            entries = local,
        )
    }

    fun openManga(manga: Manga): MangaScreen = MangaScreen(manga.id, true)

    private companion object {
        const val BATCH_SIZE = 16
        const val ENTRIES_PER_ROW = 12
        const val MAX_CONCURRENCY = 4
        const val SOURCE_TIMEOUT_MS = 10_000L
    }
}
