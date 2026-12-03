package eu.kanade.tachiyomi.extension.novel.download

import android.content.Context
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.kanade.tachiyomi.data.download.DownloadPauseState
import eu.kanade.tachiyomi.util.system.workManager
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetMangaWithChapters
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.concurrent.TimeUnit

/**
 * Persists novel chapter downloads in WorkManager. The previous process-local coroutine queue was
 * lost on process death and could not be paused; WorkManager keeps the request across restarts and
 * lets the system retry transient failures.
 */
class NovelDownloadJob(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    private val getMangaWithChapters: GetMangaWithChapters = Injekt.get()

    override suspend fun doWork(): Result {
        val mangaId = inputData.getLong(KEY_MANGA_ID, -1L)
        val chapterIds = inputData.getLongArray(KEY_CHAPTER_IDS)?.toSet().orEmpty()
        if (mangaId <= 0L || chapterIds.isEmpty()) return Result.failure()

        // Keep the request queued while the shared pause state is set instead of dropping it.
        if (DownloadPauseState.isPaused(applicationContext)) return Result.retry()

        return try {
            val manga = getMangaWithChapters.awaitManga(mangaId) ?: return Result.failure()
            val chapters = getMangaWithChapters.awaitChapters(mangaId, applyScanlatorFilter = false)
                .filter { it.id in chapterIds }
            var allOk = true
            chapters.forEach { chapter ->
                val ok = NovelDownloadManager.downloadChapterDirect(manga, chapter)
                if (!ok) allOk = false
            }
            if (allOk) Result.success() else Result.failure()
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Novel download job failed for manga $mangaId" }
            Result.failure()
        } finally {
            // While paused the work is cancelled on purpose: keep the name so resume() can requeue it.
            if (!DownloadPauseState.isPaused(applicationContext)) {
                inputData.getString(KEY_WORK_NAME)?.let { forgetPendingWork(applicationContext, it) }
            }
        }
    }

    companion object {
        const val TAG = "NovelDownloadJob"
        private const val KEY_MANGA_ID = "manga_id"
        private const val KEY_CHAPTER_IDS = "chapter_ids"
        private const val KEY_WORK_NAME = "work_name"

        private const val PREFERENCES_NAME = "novel_download_works"
        private const val KEY_PENDING_WORKS = "pending_works"

        /**
         * Stable unique name of the work that downloads one novel chapter.
         */
        fun workName(mangaId: Long, chapterId: Long): String = "novel_${mangaId}_$chapterId"

        fun enqueue(context: Context, mangaId: Long, chapterIds: List<Long>) {
            if (chapterIds.isEmpty()) return

            val workManager = context.workManager
            chapterIds.distinct().forEach { chapterId ->
                val name = workName(mangaId, chapterId)
                // The unique name survives process restarts, so the state check also covers races.
                if (isWorkPending(workManager, name)) return@forEach

                val request = OneTimeWorkRequestBuilder<NovelDownloadJob>()
                    .setInputData(
                        workDataOf(
                            KEY_MANGA_ID to mangaId,
                            KEY_CHAPTER_IDS to longArrayOf(chapterId),
                            KEY_WORK_NAME to name,
                        ),
                    )
                    .addTag(TAG)
                    .build()
                workManager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request)
                addPendingWork(context, name)
            }
        }

        /**
         * Cancels the work of a single chapter, wherever it was enqueued from.
         */
        fun cancel(context: Context, chapterId: Long) {
            val workManager = context.workManager
            pendingWorkNames(context)
                .filter { it.endsWith("_$chapterId") }
                .forEach { name ->
                    workManager.cancelUniqueWork(name)
                    forgetPendingWork(context, name)
                }
        }

        /**
         * Cancels every queued chapter download while keeping the pending list, so [resumePending]
         * can requeue it later.
         */
        fun cancelAll(context: Context) {
            context.workManager.cancelAllWorkByTag(TAG)
        }

        /**
         * Re-enqueues the chapters whose work was cancelled by a pause.
         */
        fun resumePending(context: Context) {
            pendingWorkNames(context).forEach { name ->
                val parts = name.split('_')
                val mangaId = parts.getOrNull(1)?.toLongOrNull() ?: return@forEach
                val chapterId = parts.getOrNull(2)?.toLongOrNull() ?: return@forEach
                enqueue(context, mangaId, listOf(chapterId))
            }
        }

        private fun isWorkPending(workManager: WorkManager, name: String): Boolean {
            return runCatching {
                workManager.getWorkInfosForUniqueWork(name).get(5, TimeUnit.SECONDS).any { info ->
                    info.state == WorkInfo.State.ENQUEUED ||
                        info.state == WorkInfo.State.RUNNING ||
                        info.state == WorkInfo.State.BLOCKED
                }
            }.getOrDefault(false)
        }

        private fun pendingPreferences(context: Context) =
            context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

        private fun pendingWorkNames(context: Context): Set<String> {
            return pendingPreferences(context)
                .getStringSet(KEY_PENDING_WORKS, emptySet())
                .orEmpty()
                .toSet()
        }

        private fun addPendingWork(context: Context, name: String) {
            pendingPreferences(context).edit {
                putStringSet(KEY_PENDING_WORKS, HashSet(pendingWorkNames(context) + name))
            }
        }

        private fun forgetPendingWork(context: Context, name: String) {
            pendingPreferences(context).edit {
                putStringSet(KEY_PENDING_WORKS, HashSet(pendingWorkNames(context) - name))
            }
        }
    }
}
