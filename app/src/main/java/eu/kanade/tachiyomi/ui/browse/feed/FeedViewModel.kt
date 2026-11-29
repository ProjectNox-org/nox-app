package eu.kanade.tachiyomi.ui.browse.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.source.interactor.GetEnabledAnimeSources
import eu.kanade.domain.source.interactor.GetEnabledSources
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.ui.manga.MangaScreen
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

/**
 * Komikku-style feed: one row per enabled source with its latest entries. Items are inserted into
 * the local database (like the browse screen does) so tapping one opens the normal details screen.
 */
class FeedViewModel(
    private val getEnabledSources: GetEnabledSources = Injekt.get(),
    private val getEnabledAnimeSources: GetEnabledAnimeSources = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val networkToLocalManga: NetworkToLocalManga = Injekt.get(),
) : ViewModel() {

    data class Row(val sourceName: String, val entries: List<Manga>)

    sealed interface State {
        data object Loading : State
        data class Success(val rows: List<Row>) : State
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null

    fun load(media: String, popular: Boolean = false) {
        if (job?.isActive == true) return
        job = viewModelScope.launchIO {
            _state.value = State.Loading

            // Novel feed needs a dedicated paging source; keep the tab useful for manga/anime.
            if (media == "Novel") {
                _state.value = State.Success(emptyList())
                return@launchIO
            }

            val sources = runCatching {
                when (media) {
                    "Anime" -> getEnabledAnimeSources.subscribe().first()
                    else -> getEnabledSources.subscribe().first()
                }
            }.getOrDefault(emptyList())

            val rows = supervisorScope {
                sources.take(MAX_SOURCES)
                    .map { source -> async { runCatching { loadRow(source, popular) }.getOrNull() } }
                    .awaitAll()
                    .filterNotNull()
            }
            _state.value = State.Success(rows)
        }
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
        return Row(source.name, local)
    }

    fun openManga(manga: Manga): MangaScreen = MangaScreen(manga.id, true)

    private companion object {
        const val MAX_SOURCES = 12
        const val ENTRIES_PER_ROW = 12
    }
}
