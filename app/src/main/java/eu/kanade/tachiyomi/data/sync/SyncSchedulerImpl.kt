package eu.kanade.tachiyomi.data.sync

import android.content.Context
import eu.kanade.domain.sync.SyncPreferences
import eu.kanade.domain.sync.SyncScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Debounced trigger for the read-status sync. A bulk "mark all as read" can touch dozens of
 * chapters in a row; waiting a little collapses them into a single sync.
 */
class SyncSchedulerImpl(
    private val context: Context,
    private val syncPreferences: SyncPreferences,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : SyncScheduler {

    private var pending: Job? = null

    override fun onChapterRead() {
        if (!syncPreferences.isEnabled() || !syncPreferences.syncOnChapterRead().get()) return

        pending?.cancel()
        pending = scope.launch {
            delay(DEBOUNCE_MS)
            // SyncManager serializes concurrent runs (app start, manual button, this trigger), so
            // a running sync is never clobbered by a second one.
            SyncManager(context).syncData()
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 15_000L
    }
}
