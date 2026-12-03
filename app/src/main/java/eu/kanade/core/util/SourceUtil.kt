package eu.kanade.core.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Composable
fun ifSourcesLoaded(): Boolean {
    return remember { Injekt.get<SourceManager>().isInitialized }.collectAsState().value
}

@Composable
fun ifSourceReady(sourceId: Long): Boolean {
    val sourceManager = remember { Injekt.get<SourceManager>() }
    if (sourceManager.get(sourceId) != null) return true
    return remember { sourceManager.isInitialized }.collectAsState().value
}
