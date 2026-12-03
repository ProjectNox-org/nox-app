package eu.kanade.presentation.layout

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import eu.kanade.domain.ui.model.AppLayoutStyle

/**
 * Provides the active [AppLayoutStyle] across the home shell, library, and More screens.
 */
val LocalAppLayoutStyle = staticCompositionLocalOf { AppLayoutStyle.NOX }

/**
 * Callback provided when [AppLayoutStyle.YOKAI] is active so top bars can trigger the
 * quick overflow sheet/dialog directly without a bottom More tab.
 */
val LocalOpenYokaiOverflow = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Bottom padding occupied by [eu.kanade.tachiyomi.ui.home.HomeScreen]'s bottom navigation bar
 * (especially the floating pill bar) so internal [SnackbarHost]s never render behind it.
 */
val LocalHomeBottomBarPadding = staticCompositionLocalOf { 0.dp }
