package eu.kanade.tachiyomi.extension.novel.translation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
enum class NovelBatchQueueStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

@Serializable
data class NovelBatchQueueItem(
    val chapterId: Long,
    val mangaId: Long,
    val chapterName: String,
    val seriesTitle: String,
    val targetLang: String,
    val engineName: String,
    val status: NovelBatchQueueStatus = NovelBatchQueueStatus.PENDING,
    val progressPercent: Int = 0,
    val errorMessage: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

/**
 * Persistent durable batch translation queue with progress tracking, cancellation, and restart survival.
 */
class NovelTranslationBatchQueue(
    private val stateFile: File,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val lock = Any()
    private val _items = MutableStateFlow(loadFromDisk())
    val items: StateFlow<List<NovelBatchQueueItem>> = _items.asStateFlow()

    private fun loadFromDisk(): List<NovelBatchQueueItem> {
        if (!stateFile.exists()) return emptyList()
        return runCatching {
            val loaded = json.decodeFromString<List<NovelBatchQueueItem>>(stateFile.readText())
            // Recover any previously running entry back to PENDING on fresh process startup
            loaded.map { item ->
                if (item.status == NovelBatchQueueStatus.RUNNING) {
                    item.copy(status = NovelBatchQueueStatus.PENDING)
                } else {
                    item
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<NovelBatchQueueItem>) {
        runCatching {
            stateFile.parentFile?.mkdirs()
            stateFile.writeText(json.encodeToString(list))
        }
    }

    fun enqueue(item: NovelBatchQueueItem) {
        synchronized(lock) {
            _items.update { current ->
                val filtered = current.filterNot {
                    it.chapterId == item.chapterId &&
                        it.targetLang == item.targetLang &&
                        it.engineName == item.engineName &&
                        it.status != NovelBatchQueueStatus.COMPLETED
                }
                val next = filtered + item.copy(status = NovelBatchQueueStatus.PENDING, updatedAtMs = clock())
                persist(next)
                next
            }
        }
    }

    fun updateProgress(chapterId: Long, progressPercent: Int) {
        synchronized(lock) {
            _items.update { current ->
                val next = current.map {
                    if (it.chapterId == chapterId && it.status == NovelBatchQueueStatus.RUNNING) {
                        it.copy(progressPercent = progressPercent.coerceIn(0, 99), updatedAtMs = clock())
                    } else {
                        it
                    }
                }
                persist(next)
                next
            }
        }
    }

    fun markStatus(chapterId: Long, status: NovelBatchQueueStatus, progressPercent: Int? = null, errorMessage: String? = null) {
        synchronized(lock) {
            _items.update { current ->
                val next = current.map {
                    if (it.chapterId == chapterId) {
                        it.copy(
                            status = status,
                            progressPercent = progressPercent ?: if (status == NovelBatchQueueStatus.COMPLETED) 100 else it.progressPercent,
                            errorMessage = errorMessage,
                            updatedAtMs = clock(),
                        )
                    } else {
                        it
                    }
                }
                persist(next)
                next
            }
        }
    }

    fun cancel(chapterId: Long) {
        synchronized(lock) {
            _items.update { current ->
                val next = current.map {
                    if (it.chapterId == chapterId &&
                        (it.status == NovelBatchQueueStatus.PENDING || it.status == NovelBatchQueueStatus.RUNNING)
                    ) {
                        it.copy(status = NovelBatchQueueStatus.CANCELLED, updatedAtMs = clock())
                    } else {
                        it
                    }
                }
                persist(next)
                next
            }
        }
    }

    fun cancelAll() {
        synchronized(lock) {
            _items.update { current ->
                val next = current.map {
                    if (it.status == NovelBatchQueueStatus.PENDING || it.status == NovelBatchQueueStatus.RUNNING) {
                        it.copy(status = NovelBatchQueueStatus.CANCELLED, updatedAtMs = clock())
                    } else {
                        it
                    }
                }
                persist(next)
                next
            }
        }
    }

    fun clearCompleted() {
        synchronized(lock) {
            _items.update { current ->
                val next = current.filterNot {
                    it.status == NovelBatchQueueStatus.COMPLETED || it.status == NovelBatchQueueStatus.CANCELLED
                }
                persist(next)
                next
            }
        }
    }

    fun nextPending(): NovelBatchQueueItem? {
        return _items.value.firstOrNull { it.status == NovelBatchQueueStatus.PENDING }
    }

    suspend fun drainPending(
        worker: suspend (NovelBatchQueueItem, onProgress: (Int) -> Unit) -> Unit,
    ) {
        while (true) {
            val next = nextPending() ?: break
            markStatus(next.chapterId, NovelBatchQueueStatus.RUNNING, progressPercent = 0, errorMessage = null)
            try {
                worker(next) { pct -> updateProgress(next.chapterId, pct) }
                val latest = _items.value.firstOrNull { it.chapterId == next.chapterId }
                if (latest?.status != NovelBatchQueueStatus.CANCELLED) {
                    markStatus(next.chapterId, NovelBatchQueueStatus.COMPLETED, progressPercent = 100, errorMessage = null)
                }
            } catch (e: CancellationException) {
                markStatus(next.chapterId, NovelBatchQueueStatus.CANCELLED, errorMessage = null)
                throw e
            } catch (e: Exception) {
                markStatus(
                    next.chapterId,
                    NovelBatchQueueStatus.FAILED,
                    errorMessage = e.message ?: "Translation failed",
                )
            }
        }
    }
}
