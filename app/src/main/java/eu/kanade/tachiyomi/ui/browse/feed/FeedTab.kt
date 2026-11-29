package eu.kanade.tachiyomi.ui.browse.feed

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.browse.FeedScreen
import eu.kanade.presentation.components.TabContent
import eu.kanade.tachiyomi.ui.manga.MangaScreen
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun feedTab(media: String): TabContent {
    val navigator = LocalNavigator.currentOrThrow
    val viewModel = viewModel<FeedViewModel>()
    val state by viewModel.state.collectAsState()
    var popular by remember { mutableStateOf(false) }

    LaunchedEffect(media, popular) {
        viewModel.load(media, popular)
    }

    return TabContent(
        titleRes = MR.strings.feed,
        content = { contentPadding, _ ->
            Column(modifier = Modifier.padding(contentPadding)) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    SegmentedButton(
                        selected = !popular,
                        onClick = { popular = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) {
                        Text(stringResource(MR.strings.latest))
                    }
                    SegmentedButton(
                        selected = popular,
                        onClick = { popular = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) {
                        Text(stringResource(MR.strings.popular))
                    }
                }
                FeedScreen(
                    state = state,
                    contentPadding = PaddingValues(0.dp),
                    onOpenManga = { navigator.push(MangaScreen(it.id, true)) },
                )
            }
        },
    )
}
