package eu.kanade.tachiyomi.data.sync.service

import eu.kanade.domain.sync.SyncPreferences
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.data.backup.models.BackupChapter
import eu.kanade.tachiyomi.data.backup.models.BackupManga
import kotlinx.serialization.Serializable

@Serializable
data class SyncData(
    val deviceId: String = "",
    val backup: Backup? = null,
)

/**
 * Base for the sync backends. The merge is deliberately local-first: everything that is not a
 * conflict keeps the local value, read/bookmark flags are unioned so no progress is ever lost, and
 * the remaining fields come from whichever entry changed last.
 */
abstract class SyncService(
    protected val syncPreferences: SyncPreferences,
) {
    abstract suspend fun doSync(local: Backup): Backup?

    /** Merges [remote] into [local] and returns the backup to keep on both sides. */
    protected fun mergeSyncData(local: Backup, remote: Backup): Backup {
        return Backup(
            backupManga = mergeMangas(local.backupManga, remote.backupManga),
            backupCategories = mergeCategories(local, remote),
            backupSources = (local.backupSources + remote.backupSources).distinctBy { it.sourceId },
            backupPreferences = (local.backupPreferences + remote.backupPreferences).distinctBy { it.key },
            backupSourcePreferences = (local.backupSourcePreferences + remote.backupSourcePreferences)
                .distinctBy { it.sourceKey },
            backupExtensionStores = (local.backupExtensionStores + remote.backupExtensionStores)
                .distinctBy { it.indexUrl },
            backupPrivateExtensions = (local.backupPrivateExtensions + remote.backupPrivateExtensions)
                .distinctBy { it.name },
            backupNovelPlugins = (local.backupNovelPlugins + remote.backupNovelPlugins)
                .distinctBy { it.id },
            backupMergeGroups = local.backupMergeGroups,
        )
    }

    private fun mergeCategories(local: Backup, remote: Backup) =
        (local.backupCategories + remote.backupCategories).distinctBy { it.order }

    private fun mergeMangas(local: List<BackupManga>, remote: List<BackupManga>): List<BackupManga> {
        val merged = LinkedHashMap<String, BackupManga>()
        local.forEach { merged[it.key()] = it }
        remote.forEach { candidate ->
            val current = merged[candidate.key()]
            merged[candidate.key()] = if (current == null) candidate else mergeManga(current, candidate)
        }
        return merged.values.toList()
    }

    private fun mergeManga(local: BackupManga, remote: BackupManga): BackupManga {
        val newer = if (remote.lastModifiedAt > local.lastModifiedAt) remote else local
        val older = if (newer === remote) local else remote

        // Union the chapter state by URL: a chapter read on either device stays read, and the
        // furthest page read wins. Everything else follows the newer entry.
        val chapters = (newer.chapters + older.chapters)
            .groupBy { it.url }
            .map { (_, copies) ->
                val base = copies.first()
                BackupChapter(
                    url = base.url,
                    name = base.name,
                    scanlator = base.scanlator,
                    read = copies.any { it.read },
                    bookmark = copies.any { it.bookmark },
                    lastPageRead = copies.maxOf { it.lastPageRead },
                    dateFetch = base.dateFetch,
                    dateUpload = base.dateUpload,
                    chapterNumber = base.chapterNumber,
                    sourceOrder = base.sourceOrder,
                    lastModifiedAt = copies.maxOf { it.lastModifiedAt },
                    version = base.version,
                    memo = base.memo,
                )
            }

        return newer.apply {
            this.chapters = chapters
            lastModifiedAt = maxOf(local.lastModifiedAt, remote.lastModifiedAt)
            favoriteModifiedAt = listOfNotNull(local.favoriteModifiedAt, remote.favoriteModifiedAt).maxOrNull()
        }
    }

    private fun BackupManga.key(): String = "$source|$url"
}
