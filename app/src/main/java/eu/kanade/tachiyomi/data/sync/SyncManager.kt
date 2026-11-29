package eu.kanade.tachiyomi.data.sync

import android.content.Context
import android.net.Uri
import eu.kanade.domain.sync.SyncPreferences
import eu.kanade.tachiyomi.data.backup.BackupDecoder
import eu.kanade.tachiyomi.data.backup.BackupNotifier
import eu.kanade.tachiyomi.data.backup.create.BackupCreator
import eu.kanade.tachiyomi.data.backup.create.BackupOptions
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.restore.BackupRestorer
import eu.kanade.tachiyomi.data.backup.restore.RestoreOptions
import eu.kanade.tachiyomi.data.sync.service.SyncService
import eu.kanade.tachiyomi.data.sync.service.WebDavSyncService
import kotlinx.serialization.protobuf.ProtoBuf
import logcat.LogPriority
import okio.buffer
import okio.gzip
import okio.sink
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File

/**
 * Runs one library sync: build the local backup, hand it to the configured backend (which merges it
 * with the remote copy and returns the result), then restore the merged backup locally.
 *
 * Only the library data is exchanged. App/source settings stay local so two devices with different
 * screen sizes or themes do not fight each other; extension stores travel because they are shared
 * configuration.
 */
class SyncManager(
    private val context: Context,
    private val syncPreferences: SyncPreferences = Injekt.get(),
    private val protoBuf: ProtoBuf = Injekt.get(),
) {

    suspend fun syncData(): Result<Unit> = withIOContext {
        runCatching {
            val service = createService() ?: error("Sync is disabled")
            val local = createLocalBackup()
            val merged = service.doSync(local)

            if (merged != null && merged !== local && merged.backupManga.isNotEmpty()) {
                val uri = writeToCache(merged)
                BackupRestorer(context, BackupNotifier(context), true).restore(uri, RESTORE_OPTIONS)
            }

            syncPreferences.lastSyncTimestamp().set(System.currentTimeMillis())
        }.onFailure {
            logcat(LogPriority.ERROR, it) { "Library sync failed" }
        }
    }

    private fun createService(): SyncService? = when (syncPreferences.syncService().get()) {
        SyncPreferences.SYNC_WEBDAV -> WebDavSyncService(syncPreferences)
        else -> null
    }

    private suspend fun createLocalBackup(): Backup {
        val file = File(context.cacheDir, "nox_sync_local.proto.gz")
        val uri = Uri.fromFile(file)
        val written = BackupCreator(context, false).backup(uri, BACKUP_OPTIONS)
        return BackupDecoder(context).decode(Uri.parse(written))
    }

    private fun writeToCache(backup: Backup): Uri {
        val file = File(context.cacheDir, "nox_sync_merged.proto.gz")
        val bytes = protoBuf.encodeToByteArray(Backup.serializer(), backup)
        file.outputStream().sink().gzip().buffer().use { it.write(bytes) }
        return Uri.fromFile(file)
    }

    private companion object {
        val BACKUP_OPTIONS = BackupOptions(
            libraryEntries = true,
            categories = true,
            chapters = true,
            tracking = true,
            history = true,
            readEntries = true,
            appSettings = false,
            extensionStores = true,
            sourceSettings = false,
            privateSettings = false,
        )

        val RESTORE_OPTIONS = RestoreOptions(
            libraryEntries = true,
            categories = true,
            appSettings = false,
            extensionStores = true,
            sourceSettings = false,
        )
    }
}
