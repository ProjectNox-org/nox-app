package eu.kanade.tachiyomi.ui.browse.feed

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.domain.feed.FeedSection
import eu.kanade.domain.feed.FeedSectionKind
import eu.kanade.presentation.browse.FeedScreen
import eu.kanade.presentation.components.TabContent
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import tachiyomi.domain.source.interactor.GetRemoteManga
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun feedTab(media: String): TabContent {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = viewModel<FeedViewModel>()
    val state by viewModel.state.collectAsState()
    val availableSources by viewModel.availableSources.collectAsState()
    var showConfig by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    val sections = remember(state) { viewModel.sectionsFor(media) }

    LaunchedEffect(media) {
        viewModel.load(media)
    }

    return TabContent(
        titleRes = MR.strings.feed,
        content = { contentPadding, _ ->
            Column(modifier = Modifier.padding(contentPadding)) {
                FeedHeader(
                    onConfigure = { showConfig = true },
                    onUseEnabledSources = { viewModel.useEnabledSources(media) },
                )
                FeedScreen(
                    state = state,
                    contentPadding = PaddingValues(0.dp),
                    onOpenManga = { navigator.push(MangaScreen(it.id, true)) },
                    onOpenSection = { section ->
                        navigator.push(BrowseSourceScreen(section.sourceId, section.listingQuery()))
                    },
                    onConfigure = { showConfig = true },
                    onUseEnabledSources = { viewModel.useEnabledSources(media) },
                )
            }
        },
    )

    if (showConfig) {
        FeedConfigSheet(
            sections = sections,
            onDismiss = { showConfig = false },
            onAdd = { showAdd = true },
            onRemove = { sectionId ->
                viewModel.removeSection(sectionId, media)
            },
            onMove = { sectionId, delta ->
                viewModel.moveSection(sectionId, delta, media)
            },
            onUseEnabledSources = {
                viewModel.useEnabledSources(media)
            },
        )
    }

    if (showAdd) {
        AddFeedSectionDialog(
            sources = availableSources,
            onDismiss = { showAdd = false },
            onConfirm = { source, kind, query ->
                viewModel.addSection(source, kind, query)
                showAdd = false
                showConfig = false
            },
        )
    }
}

@Composable
private fun FeedHeader(
    onConfigure: () -> Unit,
    onUseEnabledSources: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(MR.strings.feed_customize_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onConfigure) {
            Icon(imageVector = Icons.Outlined.Tune, contentDescription = stringResource(MR.strings.feed_manage_title))
        }
        TextButton(onClick = onUseEnabledSources) {
            Text(text = stringResource(MR.strings.feed_use_sources))
        }
    }
}

@Composable
private fun FeedConfigSheet(
    sections: List<FeedSection>,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onMove: (String, Int) -> Unit,
    onUseEnabledSources: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            Text(
                text = stringResource(MR.strings.feed_manage_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium, vertical = 12.dp),
            )
            if (sections.isEmpty()) {
                Text(
                    text = stringResource(MR.strings.feed_empty_sections),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
                )
            }
            LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                items(sections, key = { it.id }) { section ->
                    ListItem(
                        headlineContent = { Text(section.sourceName) },
                        supportingContent = { Text(section.label()) },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { onMove(section.id, -1) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowUp,
                                        contentDescription = stringResource(MR.strings.action_move_up),
                                    )
                                }
                                IconButton(onClick = { onMove(section.id, 1) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.KeyboardArrowDown,
                                        contentDescription = stringResource(MR.strings.action_move_down),
                                    )
                                }
                                IconButton(onClick = { onRemove(section.id) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = stringResource(MR.strings.action_delete),
                                    )
                                }
                            }
                        },
                    )
                    HorizontalDivider()
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.padding.medium, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                Button(onClick = onAdd, modifier = Modifier.weight(1f)) {
                    Icon(imageVector = Icons.Outlined.Add, contentDescription = null)
                    Text(text = stringResource(MR.strings.feed_add_section))
                }
                TextButton(onClick = onUseEnabledSources) {
                    Text(text = stringResource(MR.strings.feed_use_sources))
                }
            }
        }
    }
}

@Composable
private fun AddFeedSectionDialog(
    sources: List<FeedViewModel.AvailableSource>,
    onDismiss: () -> Unit,
    onConfirm: (FeedViewModel.AvailableSource, FeedSectionKind, String) -> Unit,
) {
    var selected by remember { mutableStateOf<FeedViewModel.AvailableSource?>(null) }
    var kind by remember { mutableStateOf(FeedSectionKind.LATEST) }
    var query by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(MR.strings.feed_add_section)) },
        text = {
            if (selected == null) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                ) {
                    items(sources, key = { it.id }) { source ->
                        ListItem(
                            headlineContent = { Text(source.name) },
                            supportingContent = { Text(source.media) },
                            modifier = Modifier.clickable { selected = source },
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                    Text(text = selected!!.name, style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        FeedSectionKind.entries.forEachIndexed { index, option ->
                            SegmentedButton(
                                selected = kind == option,
                                onClick = { kind = option },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = FeedSectionKind.entries.size,
                                ),
                            ) {
                                Text(option.label())
                            }
                        }
                    }
                    if (kind == FeedSectionKind.SEARCH) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text(stringResource(MR.strings.feed_saved_search_hint)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val source = selected ?: return@TextButton
                    onConfirm(source, kind, query.trim())
                },
                enabled = selected != null && (kind != FeedSectionKind.SEARCH || query.isNotBlank()),
            ) {
                Text(text = stringResource(MR.strings.action_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

private fun FeedSectionKind.label(): String = when (this) {
    FeedSectionKind.LATEST -> "Recentes"
    FeedSectionKind.POPULAR -> "Populares"
    FeedSectionKind.SEARCH -> "Busca"
}

private fun FeedSection.label(): String = when (kind) {
    FeedSectionKind.LATEST -> "Recentes"
    FeedSectionKind.POPULAR -> "Populares"
    FeedSectionKind.SEARCH -> "Busca: $query"
}

private fun FeedSection.listingQuery(): String = when (kind) {
    FeedSectionKind.LATEST -> GetRemoteManga.QUERY_LATEST
    FeedSectionKind.POPULAR -> GetRemoteManga.QUERY_POPULAR
    FeedSectionKind.SEARCH -> query
}
