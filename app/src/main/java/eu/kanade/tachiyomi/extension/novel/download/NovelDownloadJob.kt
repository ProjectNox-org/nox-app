package eu.kanade.tachiyomi.extension.novel.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import eu.kanade.tachiyomi.util.system.workManager
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetMangaWithChapters
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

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
        }
    }

    companion object {
        const val TAG = "NovelDownloadJob"
        private const val KEY_MANGA_ID = "manga_id"
        private const val KEY_CHAPTER_IDS = "chapter_ids"

        fun enqueue(context: Context, mangaId: Long, chapterIds: List<Long>) {
            if (chapterIds.isEmpty()) return
            val request = OneTimeWorkRequestBuilder<NovelDownloadJob>()
                .setInputData(
                    workDataOf(
                        KEY_MANGA_ID to mangaId,
                        KEY_CHAPTER_IDS to chapterIds.toLongArray(),
                    ),
                )
                .addTag(TAG)
                .build()
            context.workManager.enqueue(request)
        }
    }
}
