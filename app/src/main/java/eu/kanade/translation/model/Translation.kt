package eu.kanade.translation.model

import androidx.compose.runtime.Immutable
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.translation.TranslationRequestOrigin
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.TextTranslatorLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

enum class TranslationStage {
    IDLE,
    QUEUED,
    RECOGNIZING_TEXT,
    TRANSLATING,
    APPLYING_TRANSLATION,
    FINALIZING,
    WAITING_NETWORK,
    WAITING_TRANSLATOR,
    PAUSED,
    COMPLETED,
    FAILED,
}

@Immutable
data class TranslationProgress(
    val stage: TranslationStage = TranslationStage.IDLE,
    val completedPages: Int = 0,
    val totalPages: Int = 0,
    val progressPercent: Int? = null,
    val resumeAtMs: Long? = null,
    val detailMessage: String? = null,
) {
    val isMeasurable: Boolean
        get() = stage in MEASURABLE_STAGES && totalPages > 0 && progressPercent != null

    companion object {
        private val MEASURABLE_STAGES = setOf(
            TranslationStage.RECOGNIZING_TEXT,
            TranslationStage.TRANSLATING,
            TranslationStage.APPLYING_TRANSLATION,
            TranslationStage.FINALIZING,
        )

        fun computeOverallPercent(
            stage: TranslationStage,
            completedPages: Int,
            totalPages: Int,
            previousPercent: Int? = null,
        ): Int? = when (stage) {
            TranslationStage.IDLE, TranslationStage.QUEUED -> null
            TranslationStage.COMPLETED -> 100
            TranslationStage.RECOGNIZING_TEXT -> {
                if (totalPages <= 0) null
                else ((completedPages.coerceIn(0, totalPages) * 45) / totalPages).coerceIn(0, 45)
            }
            TranslationStage.TRANSLATING -> {
                if (totalPages <= 0) null
                else (45 + (completedPages.coerceIn(0, totalPages) * 40) / totalPages).coerceIn(45, 85)
            }
            TranslationStage.APPLYING_TRANSLATION -> {
                if (totalPages <= 0) null
                else (85 + (completedPages.coerceIn(0, totalPages) * 10) / totalPages).coerceIn(85, 95)
            }
            TranslationStage.FINALIZING -> {
                if (totalPages <= 0) null
                else (95 + (completedPages.coerceIn(0, totalPages) * 4) / totalPages).coerceIn(95, 99)
            }
            TranslationStage.WAITING_NETWORK,
            TranslationStage.WAITING_TRANSLATOR,
            TranslationStage.PAUSED,
            TranslationStage.FAILED,
            -> previousPercent?.coerceIn(0, 99)
        }
    }
}

data class Translation(
    val source: Source,
    val manga: Manga,
    val chapter: Chapter,
    val fromLang: TextRecognizerLanguage = TextRecognizerLanguage.CHINESE,
    val toLang: TextTranslatorLanguage = TextTranslatorLanguage.ENGLISH,
    val origin: TranslationRequestOrigin = TranslationRequestOrigin.USER_ACTION,
) {
    @Transient
    private val _statusFlow = MutableStateFlow(State.NOT_TRANSLATED)

    @Transient
    val statusFlow = _statusFlow.asStateFlow()
    var status: State
        get() = _statusFlow.value
        set(status) {
            _statusFlow.value = status
        }

    @Transient
    private val _progressFlow = MutableStateFlow(TranslationProgress())

    @Transient
    val progressFlow = _progressFlow.asStateFlow()

    var progress: TranslationProgress
        get() = _progressFlow.value
        private set(value) {
            _progressFlow.value = value
        }

    fun updateProgress(
        stage: TranslationStage,
        completedPages: Int = _progressFlow.value.completedPages,
        totalPages: Int = _progressFlow.value.totalPages,
        progressPercent: Int? = TranslationProgress.computeOverallPercent(
            stage = stage,
            completedPages = completedPages,
            totalPages = totalPages,
            previousPercent = _progressFlow.value.progressPercent,
        ),
        resumeAtMs: Long? = null,
        detailMessage: String? = null,
    ) {
        val normalizedTotal = totalPages.coerceAtLeast(0)
        val normalizedCompleted = if (normalizedTotal > 0) {
            completedPages.coerceIn(0, normalizedTotal)
        } else {
            completedPages.coerceAtLeast(0)
        }
        val normalizedPercent = when (stage) {
            TranslationStage.COMPLETED -> 100
            else -> progressPercent?.coerceIn(0, 99)
        }
        _progressFlow.value = TranslationProgress(
            stage = stage,
            completedPages = normalizedCompleted,
            totalPages = normalizedTotal,
            progressPercent = normalizedPercent,
            resumeAtMs = resumeAtMs,
            detailMessage = detailMessage,
        )
    }

    enum class State(val value: Int) {
        NOT_TRANSLATED(0),
        QUEUE(1),
        TRANSLATING(2),
        TRANSLATED(3),
        ERROR(4),
    }

    companion object {
        suspend fun fromChapterId(
            chapterId: Long,
            getChapter: GetChapter = Injekt.get(),
            getManga: GetManga = Injekt.get(),
            sourceManager: SourceManager = Injekt.get(),
        ): Translation? {
            val chapter = getChapter.await(chapterId) ?: return null
            val manga = getManga.await(chapter.mangaId) ?: return null
            val source = sourceManager.get(manga.source)
                ?.takeIf { it !is AnimeSource && it !is INovelSource }
                ?: return null

            return Translation(source, manga, chapter)
        }
    }
}
