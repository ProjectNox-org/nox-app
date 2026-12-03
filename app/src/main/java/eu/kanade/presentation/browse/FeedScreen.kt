package eu.kanade.presentation.browse

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.browse.components.SourceIcon
import eu.kanade.presentation.manga.components.MangaCover
import eu.kanade.tachiyomi.ui.browse.feed.FeedViewModel
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen

@Composable
fun FeedScreen(
    state: FeedViewModel.State,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenSource: (Long) -> Unit,
    onOpenManga: (Manga) -> Unit,
) {
    when (state) {
        FeedViewModel.State.Loading -> LoadingScreen(Modifier.padding(contentPadding))
        is FeedViewModel.State.Success -> {
            val duplicateNames = remember(state.rows) {
                state.rows.groupingBy { it.sourceName }.eachCount().filterValues { it > 1 }.keys
            }
            PullRefresh(
                refreshing = state.isRefreshing,
                enabled = true,
                onRefresh = onRefresh,
                indicatorPadding = contentPadding,
            ) {
                if (state.rows.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(contentPadding),
                    ) {
                        if (state.failedSources > 0) {
                            FeedFailureBanner(
                                failedSources = state.failedSources,
                                onRetry = onRefresh,
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            EmptyScreen(
                                stringRes = MR.strings.feed_empty,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (state.hasMore) {
                            FeedLoadMoreFooter(
                                state = state,
                                onLoadMore = onLoadMore,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                    ) {
                        if (state.failedSources > 0) {
                            item(key = "feed_failure_banner", contentType = "feed_banner") {
                                FeedFailureBanner(
                                    failedSources = state.failedSources,
                                    onRetry = onRefresh,
                                )
                            }
                        }
                        items(state.rows, key = { it.rowKey }, contentType = { "feed_row" }) { row ->
                            val headerTitle = if (row.sourceName in duplicateNames && row.sourceLang.isNotBlank()) {
                                "${row.sourceName} (${row.sourceLang.uppercase()})"
                            } else {
                                row.sourceName
                            }
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onOpenSource(row.sourceId) }
                                        .padding(horizontal = MaterialTheme.padding.medium, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    SourceIcon(
                                        source = row.source,
                                        modifier = Modifier.size(28.dp),
                                    )
                                    Text(
                                        text = headerTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = stringResource(MR.strings.feed_entries, row.entries.size),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = MaterialTheme.padding.medium),
                                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                                ) {
                                    items(
                                        row.entries,
                                        key = { "${row.rowKey}_${it.id}" },
                                        contentType = { "feed_card" },
                                    ) { manga ->
                                        FeedCard(manga = manga, onClick = { onOpenManga(manga) })
                                    }
                                }
                            }
                        }
                        if (state.hasMore || state.isLoadingMore) {
                            item(key = "feed_load_more", contentType = "feed_footer") {
                                FeedLoadMoreFooter(
                                    state = state,
                                    onLoadMore = onLoadMore,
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
private fun FeedFailureBanner(
    failedSources: Int,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(MR.strings.feed_failed_sources, failedSources),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRetry) {
                Text(stringResource(MR.strings.action_retry))
            }
        }
    }
}

@Composable
private fun FeedLoadMoreFooter(
    state: FeedViewModel.State.Success,
    onLoadMore: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = MaterialTheme.padding.medium),
        contentAlignment = Alignment.Center,
    ) {
        OutlinedButton(
            onClick = onLoadMore,
            enabled = !state.isLoadingMore,
        ) {
            if (state.isLoadingMore) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                stringResource(
                    MR.strings.feed_load_more,
                    state.loadedSourcesCount,
                    state.totalSourcesCount,
                ),
            )
        }
    }
}

@Composable
private fun FeedCard(manga: Manga, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(112.dp)
            .clickable(onClick = onClick),
    ) {
        MangaCover.Book(
            data = manga,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = manga.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
