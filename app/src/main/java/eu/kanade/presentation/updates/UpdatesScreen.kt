package eu.kanade.presentation.updates

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FlipToBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastAny
import eu.kanade.core.util.insertSeparators
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.MediaFilterChips
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.MangaBottomActionMenu
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.updates.UpdatesItem
import eu.kanade.tachiyomi.ui.updates.UpdatesViewModel
import eu.kanade.tachiyomi.util.lang.toLocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.EmptyScreenAction
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.theme.active
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.time.Duration.Companion.seconds

@Composable
fun UpdateScreen(
    state: UpdatesViewModel.State,
    snackbarHostState: SnackbarHostState,
    lastUpdated: Long,
    onClickCover: (UpdatesItem) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onInvertSelection: () -> Unit,
    onCalendarClicked: () -> Unit,
    onUpdateLibrary: () -> Boolean,
    onDownloadChapter: (List<UpdatesItem>, ChapterDownloadAction) -> Unit,
    onMultiBookmarkClicked: (List<UpdatesItem>, bookmark: Boolean) -> Unit,
    onMultiMarkAsReadClicked: (List<UpdatesItem>, read: Boolean) -> Unit,
    onMultiDeleteClicked: (List<UpdatesItem>) -> Unit,
    onUpdateSelected: (UpdatesItem, Boolean, Boolean) -> Unit,
    onOpenChapter: (UpdatesItem) -> Unit,
    onFilterClicked: () -> Unit,
    hasActiveFilters: Boolean,
) {
    BackHandler(enabled = state.selectionMode) {
        onSelectAll(false)
    }

    var selectedMediaFilter by rememberSaveable { mutableStateOf("ALL") }
    var selectedSourceId by rememberSaveable { mutableStateOf<Long?>(null) }
    val sourceManager = remember { Injekt.get<SourceManager>() }
    val uiPreferences = remember { Injekt.get<UiPreferences>() }
    val groupUpdatesByTitle by uiPreferences.groupUpdatesByTitle.collectAsState()
    var expandedMangaIds by rememberSaveable { mutableStateOf(setOf<Long>()) }

    val filteredUiModels = remember(state.items, selectedMediaFilter, selectedSourceId, groupUpdatesByTitle, expandedMangaIds) {
        val filtered = state.items
            .filter { selectedSourceId == null || it.update.sourceId == selectedSourceId }
            .let { items ->
        if (selectedMediaFilter == "ALL") {
            items
        } else {
            items.filter { item ->
                val source = sourceManager.get(item.update.sourceId)
                val mediaType = when {
                    source is AnimeSource || source?.javaClass?.name?.contains(
                        "anime",
                        ignoreCase = true,
                    ) == true -> "ANIME"
                    source is eu.kanade.tachiyomi.novelsource.NovelSource ||
                        source is eu.kanade.tachiyomi.source.INovelSource ||
                        source?.javaClass?.name?.contains("novel", ignoreCase = true) == true -> "NOVEL"
                    else -> "MANGA"
                }
                mediaType == selectedMediaFilter
            }
        }
        }

        if (!groupUpdatesByTitle) {
            filtered
                .map { UpdatesUiModel.Item(it) }
                .insertSeparators { before, after ->
                    val beforeDate = before?.item?.update?.dateFetch?.toLocalDate()
                    val afterDate = after?.item?.update?.dateFetch?.toLocalDate()
                    when {
                        beforeDate != afterDate && afterDate != null -> UpdatesUiModel.Header(afterDate)
                        else -> null
                    }
                }
        } else {
            val result = mutableListOf<UpdatesUiModel>()
            val itemsByDate = filtered.groupBy { it.update.dateFetch.toLocalDate() }
            for ((date, dateItems) in itemsByDate) {
                result.add(UpdatesUiModel.Header(date))
                val itemsByManga = dateItems.groupBy { it.update.mangaId }
                for ((mangaId, mangaItems) in itemsByManga) {
                    val first = mangaItems.first()
                    val extraCount = mangaItems.size - 1
                    val isExpanded = expandedMangaIds.contains(mangaId)

                    result.add(
                        UpdatesUiModel.Item(
                            item = first,
                            isLeader = extraCount > 0,
                            extraCount = extraCount,
                            isExpanded = isExpanded,
                        ),
                    )

                    if (extraCount > 0 && isExpanded) {
                        for (subsequent in mangaItems.drop(1)) {
                            result.add(
                                UpdatesUiModel.Item(
                                    item = subsequent,
                                    isLeader = false,
                                    extraCount = 0,
                                    isExpanded = true,
                                ),
                            )
                        }
                    }
                }
            }
            result
        }
    }

    Scaffold(
        topBar = { scrollBehavior ->
            val unreadCount = state.items.count { !it.update.read }
            UpdatesAppBar(
                unreadCount = unreadCount,
                onMarkAllRead = {
                    onMultiMarkAsReadClicked(state.items.filter { !it.update.read }, true)
                },
                onCalendarClicked = { onCalendarClicked() },
                onUpdateLibrary = { onUpdateLibrary() },
                onFilterClicked = { onFilterClicked() },
                hasFilters = hasActiveFilters,
                selectedMediaFilter = selectedMediaFilter,
                onSelectMediaFilter = { selectedMediaFilter = it },
                actionModeCounter = state.selected.size,
                onSelectAll = { onSelectAll(true) },
                onInvertSelection = { onInvertSelection() },
                onCancelActionMode = { onSelectAll(false) },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            UpdatesBottomBar(
                selected = state.selected,
                onDownloadChapter = onDownloadChapter,
                onMultiBookmarkClicked = onMultiBookmarkClicked,
                onMultiMarkAsReadClicked = onMultiMarkAsReadClicked,
                onMultiDeleteClicked = onMultiDeleteClicked,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        when {
            state.isLoading -> UpdatesSkeleton(contentPadding)
            state.items.isEmpty() -> EmptyScreen(
                stringRes = MR.strings.information_no_recent,
                modifier = Modifier.padding(contentPadding),
                actions = listOf(
                    EmptyScreenAction(
                        stringRes = MR.strings.action_update_library,
                        icon = Icons.Outlined.Refresh,
                        onClick = { onUpdateLibrary() },
                    ),
                ),
            )
            filteredUiModels.isEmpty() -> EmptyScreen(
                stringRes = MR.strings.no_results_found,
                modifier = Modifier.padding(contentPadding),
            )
            else -> {
                val scope = rememberCoroutineScope()
                var isRefreshing by remember { mutableStateOf(false) }
                val sourceOptions = remember(state.items) {
                    state.items.map { it.update.sourceId }.distinct().map { id ->
                        id to runCatching { sourceManager.getOrStub(id).name }.getOrDefault("Fonte $id")
                    }.sortedBy { it.second.lowercase() }
                }

                Column {
                if (sourceOptions.size > 1) {
                    UpdatesSourceFilter(
                        options = sourceOptions,
                        selectedSourceId = selectedSourceId,
                        onSelect = { selectedSourceId = it },
                    )
                }

                PullRefresh(
                    refreshing = isRefreshing,
                    onRefresh = {
                        val started = onUpdateLibrary()
                        if (!started) return@PullRefresh
                        scope.launch {
                            // Fake refresh status but hide it after a second as it's a long running task
                            isRefreshing = true
                            delay(1.seconds)
                            isRefreshing = false
                        }
                    },
                    enabled = !state.selectionMode,
                    indicatorPadding = contentPadding,
                ) {
                    FastScrollLazyColumn(
                        contentPadding = contentPadding,
                    ) {
                        val itemModels = filteredUiModels.filterIsInstance<UpdatesUiModel.Item>()
                        updatesSummaryItem(
                            lastUpdated = lastUpdated,
                            chapterCount = itemModels.size,
                            seriesCount = itemModels.map { it.item.update.mangaId }.distinct().size,
                            onUpdate = { onUpdateLibrary() },
                        )

                        updatesUiItems(
                            uiModels = filteredUiModels,
                            selectionMode = state.selectionMode,
                            onUpdateSelected = onUpdateSelected,
                            onClickCover = onClickCover,
                            onClickUpdate = onOpenChapter,
                            onDownloadChapter = onDownloadChapter,
                            onToggleExpand = { id ->
                                expandedMangaIds = if (expandedMangaIds.contains(id)) {
                                    expandedMangaIds - id
                                } else {
                                    expandedMangaIds + id
                                }
                            },
                            onMarkRead = { item -> onMultiMarkAsReadClicked(listOf(item), true) },
                        )
                    }
                }
                }
            }
        }
    }
}

@Composable
private fun UpdatesSourceFilter(
    options: List<Pair<Long, String>>,
    selectedSourceId: Long?,
    onSelect: (Long?) -> Unit,
) {
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        FilterChip(
            selected = selectedSourceId == null,
            onClick = { onSelect(null) },
            label = { Text(stringResource(MR.strings.all)) },
        )
        options.forEach { (id, name) ->
            FilterChip(
                selected = selectedSourceId == id,
                onClick = { onSelect(if (selectedSourceId == id) null else id) },
                label = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun UpdatesSkeleton(contentPadding: androidx.compose.foundation.layout.PaddingValues) {
    androidx.compose.foundation.lazy.LazyColumn(contentPadding = contentPadding) {
        items(8) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.padding.medium, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Spacer(Modifier.width(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .width(180.dp)
                            .height(12.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Box(
                        modifier = Modifier
                            .width(120.dp)
                            .height(10.dp)
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdatesAppBar(
    unreadCount: Int = 0,
    onMarkAllRead: (() -> Unit)? = null,
    onCalendarClicked: () -> Unit,
    onUpdateLibrary: () -> Unit,
    onFilterClicked: () -> Unit,
    hasFilters: Boolean,
    selectedMediaFilter: String,
    onSelectMediaFilter: (String) -> Unit,
    // For action mode
    actionModeCounter: Int,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onCancelActionMode: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        AppBar(
            title = stringResource(MR.strings.label_recent_updates),
            actions = {
                AppBarActions(
                    listOfNotNull(
                        if (unreadCount > 0 && onMarkAllRead != null) {
                            AppBar.Action(
                                title = stringResource(MR.strings.action_mark_as_read),
                                icon = Icons.Outlined.DoneAll,
                                onClick = onMarkAllRead,
                            )
                        } else {
                            null
                        },
                        AppBar.Action(
                            title = stringResource(MR.strings.action_filter),
                            icon = Icons.Outlined.FilterList,
                            iconTint = if (hasFilters) MaterialTheme.colorScheme.active else LocalContentColor.current,
                            onClick = onFilterClicked,
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.action_view_upcoming),
                            icon = Icons.Outlined.CalendarMonth,
                            onClick = onCalendarClicked,
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.action_update_library),
                            icon = Icons.Outlined.Refresh,
                            onClick = onUpdateLibrary,
                        ),
                    ),
                )
            },
            actionModeCounter = actionModeCounter,
            onCancelActionMode = onCancelActionMode,
            actionModeActions = {
                AppBarActions(
                    listOf(
                        AppBar.Action(
                            title = stringResource(MR.strings.action_select_all),
                            icon = Icons.Outlined.SelectAll,
                            onClick = onSelectAll,
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.action_select_inverse),
                            icon = Icons.Outlined.FlipToBack,
                            onClick = onInvertSelection,
                        ),
                    ),
                )
            },
            scrollBehavior = scrollBehavior,
        )
        if (actionModeCounter == 0) {
            MediaFilterChips(
                selectedMedia = selectedMediaFilter,
                onSelectMedia = onSelectMediaFilter,
            )
        }
    }
}

@Composable
private fun UpdatesBottomBar(
    selected: List<UpdatesItem>,
    onDownloadChapter: (List<UpdatesItem>, ChapterDownloadAction) -> Unit,
    onMultiBookmarkClicked: (List<UpdatesItem>, bookmark: Boolean) -> Unit,
    onMultiMarkAsReadClicked: (List<UpdatesItem>, read: Boolean) -> Unit,
    onMultiDeleteClicked: (List<UpdatesItem>) -> Unit,
) {
    MangaBottomActionMenu(
        visible = selected.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
        onBookmarkClicked = {
            onMultiBookmarkClicked.invoke(selected, true)
        }.takeIf { selected.fastAny { !it.update.bookmark } },
        onRemoveBookmarkClicked = {
            onMultiBookmarkClicked.invoke(selected, false)
        }.takeIf { selected.fastAll { it.update.bookmark } },
        onMarkAsReadClicked = {
            onMultiMarkAsReadClicked(selected, true)
        }.takeIf { selected.fastAny { !it.update.read } },
        onMarkAsUnreadClicked = {
            onMultiMarkAsReadClicked(selected, false)
        }.takeIf { selected.fastAny { it.update.read || it.update.lastPageRead > 0L } },
        onDownloadClicked = {
            onDownloadChapter(selected, ChapterDownloadAction.START)
        }.takeIf {
            selected.fastAny { it.downloadStateProvider() != Download.State.DOWNLOADED }
        },
        onDeleteClicked = {
            onMultiDeleteClicked(selected)
        }.takeIf { selected.fastAny { it.downloadStateProvider() == Download.State.DOWNLOADED } },
    )
}

sealed interface UpdatesUiModel {
    data class Header(val date: LocalDate) : UpdatesUiModel
    data class Item(
        val item: UpdatesItem,
        val isLeader: Boolean = false,
        val extraCount: Int = 0,
        val isExpanded: Boolean = true,
    ) : UpdatesUiModel
}
