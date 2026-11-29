package eu.kanade.domain.sync

import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.util.UUID

/**
 * Preferences for the cross-device library sync.
 *
 * Only the WebDAV backend ships today; the numeric provider value mirrors Komikku (0 = off,
 * 3 = WebDAV) so Google Drive and SyncYomi can be added without migrating the stored value.
 */
class SyncPreferences(
    private val preferenceStore: PreferenceStore,
) {

    fun syncService() = preferenceStore.getInt("pref_sync_service", SYNC_NONE)

    fun webDavUrl() = preferenceStore.getString("pref_sync_webdav_url", "")
    fun webDavFolder() = preferenceStore.getString("pref_sync_webdav_folder", "")
    fun webDavUsername() = preferenceStore.getString("pref_sync_webdav_username", "")
    fun webDavPassword() = preferenceStore.getString("pref_sync_webdav_password", "")

    fun lastSyncTimestamp() = preferenceStore.getLong(Preference.appStateKey("pref_sync_last_timestamp"), 0L)
    fun lastSyncEtag() = preferenceStore.getString(Preference.appStateKey("pref_sync_webdav_etag"), "")

    fun syncOnAppStart() = preferenceStore.getBoolean("pref_sync_on_app_start", false)
    fun syncOnChapterRead() = preferenceStore.getBoolean("pref_sync_on_chapter_read", true)

    fun isEnabled(): Boolean = syncService().get() != SYNC_NONE

    /** Stable per-install identifier so two devices can be told apart in the merge. */
    fun uniqueDeviceID(): String {
        val pref = preferenceStore.getString(Preference.appStateKey("pref_sync_device_id"), "")
        return pref.get().ifBlank {
            UUID.randomUUID().toString().also(pref::set)
        }
    }

    companion object {
        const val SYNC_NONE = 0
        const val SYNC_WEBDAV = 3
    }
}
