package eu.kanade.translation

import android.content.Context
import eu.kanade.translation.model.CURRENT_TRANSLATION_GEOMETRY_VERSION
import eu.kanade.translation.model.PageTranslation
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists OCR + balloon-analysis results before network text translation starts so transient
 * translator errors (e.g., Google HTTP 429) resume directly at text translation without repeating OCR.
 */
internal object OcrChapterCheckpointStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class CheckpointPayload(
        val chapterId: Long,
        val ocrEngineName: String,
        val fromLangName: String,
        val pageCount: Int,
        val geometryVersion: Int = CURRENT_TRANSLATION_GEOMETRY_VERSION,
        val pages: Map<String, PageTranslation>,
        val savedAtMs: Long = System.currentTimeMillis(),
        val ocrCompleted: Boolean = true,
        val translationCompleted: Boolean = false,
        val analyzedPageKeys: Set<String> = emptySet(),
    )

    fun checkpointDir(baseDir: File): File = File(baseDir, "nox_ocr_checkpoints")

    fun checkpointFile(baseDir: File, chapterId: Long): File =
        File(checkpointDir(baseDir), "ocr_ckpt_$chapterId.json")

    fun save(
        context: Context,
        chapterId: Long,
        ocrEngineName: String,
        fromLangName: String,
        pageCount: Int,
        pages: Map<String, PageTranslation>,
    ) = saveCheckpoint(
        context = context,
        chapterId = chapterId,
        ocrEngineName = ocrEngineName,
        fromLangName = fromLangName,
        pageCount = pageCount,
        pages = pages,
        ocrCompleted = true,
        translationCompleted = false,
        analyzedPageKeys = pages.keys.toSet(),
    )

    fun saveCheckpoint(
        context: Context,
        chapterId: Long,
        ocrEngineName: String,
        fromLangName: String,
        pageCount: Int,
        pages: Map<String, PageTranslation>,
        ocrCompleted: Boolean,
        translationCompleted: Boolean = false,
        analyzedPageKeys: Set<String> = pages.keys.toSet(),
    ) = saveToDir(
        baseDir = context.filesDir,
        chapterId = chapterId,
        ocrEngineName = ocrEngineName,
        fromLangName = fromLangName,
        pageCount = pageCount,
        pages = pages,
        ocrCompleted = ocrCompleted,
        translationCompleted = translationCompleted,
        analyzedPageKeys = analyzedPageKeys,
    )

    internal fun saveToDir(
        baseDir: File,
        chapterId: Long,
        ocrEngineName: String,
        fromLangName: String,
        pageCount: Int,
        pages: Map<String, PageTranslation>,
        ocrCompleted: Boolean = true,
        translationCompleted: Boolean = false,
        analyzedPageKeys: Set<String> = pages.keys.toSet(),
    ) {
        if (pages.isEmpty() && analyzedPageKeys.isEmpty()) return
        runCatching {
            val dir = checkpointDir(baseDir).apply { mkdirs() }
            val target = File(dir, "ocr_ckpt_$chapterId.json")
            val tmp = File(dir, "ocr_ckpt_$chapterId.tmp")
            val payload = CheckpointPayload(
                chapterId = chapterId,
                ocrEngineName = ocrEngineName,
                fromLangName = fromLangName,
                pageCount = pageCount,
                pages = pages,
                ocrCompleted = ocrCompleted,
                translationCompleted = translationCompleted,
                analyzedPageKeys = analyzedPageKeys,
            )
            tmp.writeText(json.encodeToString(payload))
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
    }

    fun loadIfValid(
        context: Context,
        chapterId: Long,
        ocrEngineName: String,
        fromLangName: String,
        pageCount: Int,
    ): Map<String, PageTranslation>? = loadPartialIfValid(
        context = context,
        chapterId = chapterId,
        ocrEngineName = ocrEngineName,
        fromLangName = fromLangName,
        pageCount = pageCount,
    )?.takeIf { it.ocrCompleted && it.pages.isNotEmpty() }?.pages

    fun loadPartialIfValid(
        context: Context,
        chapterId: Long,
        ocrEngineName: String,
        fromLangName: String,
        pageCount: Int,
    ): CheckpointPayload? {
        return loadPayloadFromDirIfValid(
            baseDir = context.filesDir,
            chapterId = chapterId,
            ocrEngineName = ocrEngineName,
            fromLangName = fromLangName,
            pageCount = pageCount,
        ) ?: loadPayloadFromDirIfValid(
            baseDir = context.cacheDir,
            chapterId = chapterId,
            ocrEngineName = ocrEngineName,
            fromLangName = fromLangName,
            pageCount = pageCount,
        )
    }

    internal fun loadFromDirIfValid(
        baseDir: File,
        chapterId: Long,
        ocrEngineName: String,
        fromLangName: String,
        pageCount: Int,
    ): Map<String, PageTranslation>? = loadPayloadFromDirIfValid(
        baseDir = baseDir,
        chapterId = chapterId,
        ocrEngineName = ocrEngineName,
        fromLangName = fromLangName,
        pageCount = pageCount,
    )?.takeIf { it.ocrCompleted && it.pages.isNotEmpty() }?.pages

    internal fun loadPayloadFromDirIfValid(
        baseDir: File,
        chapterId: Long,
        ocrEngineName: String,
        fromLangName: String,
        pageCount: Int,
    ): CheckpointPayload? {
        val file = checkpointFile(baseDir, chapterId)
        if (!file.exists()) return null
        return runCatching {
            val payload = json.decodeFromString<CheckpointPayload>(file.readText())
            if (payload.chapterId != chapterId ||
                payload.ocrEngineName != ocrEngineName ||
                payload.fromLangName != fromLangName ||
                payload.pageCount != pageCount ||
                payload.geometryVersion != CURRENT_TRANSLATION_GEOMETRY_VERSION ||
                (payload.pages.isEmpty() && payload.analyzedPageKeys.isEmpty())
            ) {
                null
            } else {
                payload
            }
        }.getOrNull()
    }

    fun clear(context: Context, chapterId: Long) {
        clearFromDir(context.filesDir, chapterId)
        clearFromDir(context.cacheDir, chapterId)
    }

    internal fun clearFromDir(baseDir: File, chapterId: Long) {
        runCatching { checkpointFile(baseDir, chapterId).delete() }
    }

    fun pruneStale(
        context: Context,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        listOf(context.filesDir, context.cacheDir).forEach { base ->
            runCatching {
                val dir = checkpointDir(base)
                if (!dir.isDirectory) return@forEach
                dir.listFiles()?.forEach { f ->
                    if (f.isFile && nowMs - f.lastModified() > maxAgeMs) {
                        f.delete()
                    }
                }
            }
        }
    }

    private const val DEFAULT_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L
}
