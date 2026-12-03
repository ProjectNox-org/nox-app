package eu.kanade.presentation.updates

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FlipToBack
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SelectAll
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastAny
import eu.kanade.core.util.insertSeparators
import eu.kanade.domain.ui.UiPreferences
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.components.MediaFilterChips
import eu.kanade.presentation.layout.LocalOpenYokaiOverflow
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.MangaBottomActionMenu
import eu.kanade.presentation.theme.background.LocalNoxBackgroundActive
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
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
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
    val sourceManager = remember { Injekt.get<SourceManager>() }
    val uiPreferences = remember { Injekt.get<UiPreferences>() }
    val groupUpdatesByTitle by uiPreferences.groupUpdatesByTitle.collectAsState()
    var expandedGroupKeys by rememberSaveable { mutableStateOf(setOf<String>()) }

    val preparedDayGroups = remember(state.items, selectedMediaFilter, groupUpdatesByTitle) {
        val filtered = if (selectedMediaFilter == "ALL") {
            state.items
        } else {
            state.items.filter { item ->
                val fastBucket = sourceManager.getFastSourceBucket(item.update.sourceId)
                val mediaType = when (fastBucket) {
                    "Anime" -> "ANIME"
                    "Novel" -> "NOVEL"
                    "Manga" -> "MANGA"
                    else -> {
                        val source = sourceManager.get(item.update.sourceId)
                        when {
                            source is AnimeSource || source?.javaClass?.name?.contains(
                                "anime",
                                ignoreCase = true,
                            ) == true -> "ANIME"
                            source is eu.kanade.tachiyomi.novelsource.NovelSource ||
                                source is eu.kanade.tachiyomi.source.INovelSource ||
                                source?.javaClass?.name?.contains("novel", ignoreCase = true) == true -> "NOVEL"
                            else -> "MANGA"
                        }
                    }
                }
                mediaType == selectedMediaFilter
            }
        }

        val itemsByDate = filtered.groupBy { it.update.dateFetch.toLocalDate() }
        itemsByDate.map { (date, dateItems) ->
            val itemsByManga = dateItems.groupBy { it.update.mangaId }
                .map { (mangaId, rawMangaItems) ->
                    "${date}_$mangaId" to sortSameDayMangaChapters(rawMangaItems)
                }
            Triple(date, "${date}_header", itemsByManga)
        }
    }

    val filteredUiModels = remember(preparedDayGroups, groupUpdatesByTitle, expandedGroupKeys) {
        val result = ArrayList<UpdatesUiModel>(preparedDayGroups.size * 4)
        for ((date, _, mangaGroups) in preparedDayGroups) {
            result.add(UpdatesUiModel.Header(date))
            for ((groupKey, mangaItems) in mangaGroups) {
                if (!groupUpdatesByTitle) {
                    for (chapterItem in mangaItems) {
                        result.add(UpdatesUiModel.Item(chapterItem))
                    }
                } else if (mangaItems.size == 1) {
                    result.add(UpdatesUiModel.Item(mangaItems.first(), isGroupedChild = false))
                } else {
                    val isExpanded = expandedGroupKeys.contains(groupKey)
                    result.add(
                        UpdatesUiModel.GroupHeader(
                            date = date,
                            groupKey = groupKey,
                            firstItem = mangaItems.first(),
                            items = mangaItems,
                            isExpanded = isExpanded,
                        ),
                    )
                    if (isExpanded) {
                        for (chapterItem in mangaItems) {
                            result.add(
                                UpdatesUiModel.Item(
                                    item = chapterItem,
                                    isGroupedChild = true,
                                ),
                            )
                        }
                    }
                }
            }
        }
        result
    }

    Scaffold(
        containerColor = if (LocalNoxBackgroundActive.current) {
            androidx.compose.ui.graphics.Color.Transparent
        } else {
            MaterialTheme.colorScheme.background
        },
        topBar = { scrollBehavior ->
            UpdatesAppBar(
                onCalendarClicked = { onCalendarClicked() },
                onUpdateLibrary = { onUpdateLibrary() },
                onFilterClicked = { onFilterClicked() },
                hasFilters = hasActiveFilters,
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
        snackbarHost = {
            eu.kanade.presentation.components.NoxSnackbarHost(
                hostState = snackbarHostState,
                applyHomeBottomBarPadding = !state.selectionMode,
            )
        },
    ) { contentPadding ->
        val layoutDirection = LocalLayoutDirection.current
        val listContentPadding = PaddingValues(
            bottom = contentPadding.calculateBottomPadding(),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = contentPadding.calculateTopPadding(),
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                ),
        ) {
            if (state.selected.isEmpty()) {
                MediaFilterChips(
                    selectedMedia = selectedMediaFilter,
                    onSelectMedia = { selectedMediaFilter = it },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when {
                    state.isLoading -> LoadingScreen()
                    state.items.isEmpty() -> EmptyScreen(
                        stringRes = MR.strings.information_no_recent,
                    )
                    filteredUiModels.isEmpty() -> EmptyScreen(
                        stringRes = MR.strings.no_results_found,
                    )
                    else -> {
                        val scope = rememberCoroutineScope()
                        var isRefreshing by remember { mutableStateOf(false) }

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
                            indicatorPadding = listContentPadding,
                        ) {
                            FastScrollLazyColumn(
                                contentPadding = listContentPadding,
                            ) {
                                updatesLastUpdatedItem(lastUpdated)

                                updatesUiItems(
                                    uiModels = filteredUiModels,
                                    selectionMode = state.selectionMode,
                                    onUpdateSelected = onUpdateSelected,
                                    onClickCover = onClickCover,
                                    onClickUpdate = onOpenChapter,
                                    onDownloadChapter = onDownloadChapter,
                                    onToggleRead = { item ->
                                        onMultiMarkAsReadClicked(listOf(item), !item.update.read)
                                    },
                                    onToggleGroupRead = { groupItems ->
                                        val markRead = groupItems.any { !it.update.read }
                                        onMultiMarkAsReadClicked(groupItems, markRead)
                                    },
                                    onToggleExpand = { groupKey ->
                                        expandedGroupKeys = if (expandedGroupKeys.contains(groupKey)) {
                                            expandedGroupKeys - groupKey
                                        } else {
                                            expandedGroupKeys + groupKey
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdatesAppBar(
    onCalendarClicked: () -> Unit,
    onUpdateLibrary: () -> Unit,
    onFilterClicked: () -> Unit,
    hasFilters: Boolean,
    // For action mode
    actionModeCounter: Int,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onCancelActionMode: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
) {
    val bgActive = LocalNoxBackgroundActive.current
    val openYokaiOverflow = LocalOpenYokaiOverflow.current
    AppBar(
        modifier = modifier,
        title = stringResource(MR.strings.label_recent_updates),
        backgroundColor = if (bgActive && actionModeCounter == 0) androidx.compose.ui.graphics.Color.Transparent else null,
        actions = {
            val actionList = buildList {
                add(
                    AppBar.Action(
                        title = stringResource(MR.strings.action_filter),
                        icon = Icons.Outlined.FilterList,
                        iconTint = if (hasFilters) MaterialTheme.colorScheme.active else LocalContentColor.current,
                        onClick = onFilterClicked,
                    ),
                )
                add(
                    AppBar.Action(
                        title = stringResource(MR.strings.action_view_upcoming),
                        icon = Icons.Outlined.CalendarMonth,
                        onClick = onCalendarClicked,
                    ),
                )
                add(
                    AppBar.Action(
                        title = stringResource(MR.strings.action_update_library),
                        icon = Icons.Outlined.Refresh,
                        onClick = onUpdateLibrary,
                    ),
                )
                if (openYokaiOverflow != null) {
                    add(
                        AppBar.Action(
                            title = stringResource(MR.strings.label_more),
                            icon = Icons.Outlined.MoreVert,
                            onClick = openYokaiOverflow,
                        ),
                    )
                }
            }
            AppBarActions(actionList)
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
    data class GroupHeader(
        val date: LocalDate,
        val groupKey: String,
        val firstItem: UpdatesItem,
        val items: List<UpdatesItem>,
        val isExpanded: Boolean,
    ) : UpdatesUiModel
    data class Item(
        val item: UpdatesItem,
        val isGroupedChild: Boolean = false,
    ) : UpdatesUiModel
}

private val CHAPTER_NUMBER_REGEX = Regex("\\d+(?:\\.\\d+)?")

private fun sortSameDayMangaChapters(items: List<UpdatesItem>): List<UpdatesItem> {
    if (items.size <= 1) return items
    return items.sortedWith(
        Comparator { a, b ->
            val numA = CHAPTER_NUMBER_REGEX.find(a.update.chapterName)?.value?.toDoubleOrNull()
            val numB = CHAPTER_NUMBER_REGEX.find(b.update.chapterName)?.value?.toDoubleOrNull()
            when {
                numA != null && numB != null && numA != numB -> numA.compareTo(numB)
                numA != null && numB == null -> -1
                numA == null && numB != null -> 1
                else -> {
                    val nameCmp = a.update.chapterName.compareTo(b.update.chapterName, ignoreCase = true)
                    if (nameCmp != 0) nameCmp else a.update.chapterId.compareTo(b.update.chapterId)
                }
            }
        },
    )
}
