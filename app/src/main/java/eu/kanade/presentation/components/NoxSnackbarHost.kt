package eu.kanade.presentation.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.layout.LocalHomeBottomBarPadding

/**
 * Theme-aware SnackbarHost that respects [LocalHomeBottomBarPadding] so internal snackbars
 * always appear cleanly above the floating bottom navigation pill across all tabs and layouts.
 */
@Composable
fun NoxSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    applyHomeBottomBarPadding: Boolean = true,
) {
    val bottomPadding = if (applyHomeBottomBarPadding) LocalHomeBottomBarPadding.current else 0.dp
    SnackbarHost(
        hostState = hostState,
        modifier = modifier.padding(bottom = bottomPadding),
    ) { data ->
        Snackbar(
            snackbarData = data,
            shape = RoundedCornerShape(14.dp),
            containerColor = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            actionColor = MaterialTheme.colorScheme.inversePrimary,
            actionContentColor = MaterialTheme.colorScheme.inversePrimary,
            dismissActionContentColor = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}
