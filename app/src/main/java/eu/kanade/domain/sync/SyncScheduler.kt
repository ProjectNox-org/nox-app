package eu.kanade.domain.sync

/**
 * Trigger for the automatic sync. Implemented in the data layer, called from the read-status
 * interactor so every path that marks a chapter as read (reader, library, updates, bulk) schedules
 * one sync.
 */
interface SyncScheduler {
    fun onChapterRead()
}
