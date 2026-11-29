package eu.kanade.presentation.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.domain.feed.FeedSection
import eu.kanade.domain.feed.FeedSectionKind
import eu.kanade.tachiyomi.ui.browse.feed.FeedViewModel
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun FeedScreen(
    state: FeedViewModel.State,
    contentPadding: PaddingValues,
    onOpenManga: (Manga) -> Unit,
    onOpenSection: (FeedSection) -> Unit,
    onConfigure: () -> Unit,
    onUseEnabledSources: () -> Unit,
) {
    when (state) {
        FeedViewModel.State.Loading -> FeedSkeleton(contentPadding)
        is FeedViewModel.State.Success -> {
            when {
                !state.isConfigured -> FeedEmptyState(
                    contentPadding = contentPadding,
                    onConfigure = onConfigure,
                    onUseEnabledSources = onUseEnabledSources,
                )
                state.rows.isEmpty() -> FeedEmptyState(
                    contentPadding = contentPadding,
                    onConfigure = onConfigure,
                    onUseEnabledSources = onUseEnabledSources,
                    message = stringResource(MR.strings.feed_empty),
                )
                else -> LazyColumn(
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                ) {
                    state.rows.forEach { row ->
                        item(key = row.section.id) {
                            FeedSectionRow(
                                row = row,
                                onOpenManga = onOpenManga,
                                onOpenSection = { onOpenSection(row.section) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeedSectionRow(
    row: FeedViewModel.Row,
    onOpenManga: (Manga) -> Unit,
    onOpenSection: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenSection)
                .padding(horizontal = MaterialTheme.padding.medium),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.section.sourceName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = row.section.label(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(MR.strings.action_see_more),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = MaterialTheme.padding.medium),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            items(row.entries, key = { it.id }) { manga ->
                FeedCard(manga = manga, onClick = { onOpenManga(manga) })
            }
        }
    }
}

private fun FeedSection.label(): String = when (kind) {
    FeedSectionKind.POPULAR -> "Populares"
    FeedSectionKind.LATEST -> "Recentes"
    FeedSectionKind.SEARCH -> "Busca: $query"
}

@Composable
private fun FeedCard(manga: Manga, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(112.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp),
    ) {
        AsyncImage(
            model = manga.thumbnailUrl,
            contentDescription = manga.title,
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .clip(MaterialTheme.shapes.medium),
            contentScale = ContentScale.Crop,
        )
        Text(
            text = manga.title,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

@Composable
private fun FeedEmptyState(
    contentPadding: PaddingValues,
    onConfigure: () -> Unit,
    onUseEnabledSources: () -> Unit,
    message: String? = null,
) {
    val resolvedMessage = message ?: stringResource(MR.strings.feed_customize_hint)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(contentPadding)
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        Icon(
            imageVector = Icons.Outlined.Tune,
            contentDescription = null,
            modifier = Modifier.height(48.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = resolvedMessage,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        FilledTonalButton(onClick = onConfigure) {
            Text(text = stringResource(MR.strings.feed_configure))
        }
        OutlinedButton(onClick = onUseEnabledSources) {
            Text(text = stringResource(MR.strings.feed_use_sources))
        }
    }
}

@Composable
private fun FeedSkeleton(contentPadding: PaddingValues) {
    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        items(3) {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                Box(
                    modifier = Modifier
                        .padding(horizontal = MaterialTheme.padding.medium)
                        .height(20.dp)
                        .fillMaxWidth(0.4f)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = MaterialTheme.padding.medium),
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                ) {
                    items(4) {
                        Box(
                            modifier = Modifier
                                .width(112.dp)
                                .height(160.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                    }
                }
            }
        }
    }
}
