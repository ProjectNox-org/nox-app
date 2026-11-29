package eu.kanade.translation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.translation.data.TranslationProvider
import eu.kanade.translation.detection.AotInpaintClient
import eu.kanade.translation.detection.AotInpaintResult
import eu.kanade.translation.detection.AotPageInpainter
import eu.kanade.translation.detection.DbnetNotification
import eu.kanade.translation.model.CURRENT_TRANSLATION_GEOMETRY_VERSION
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.Translation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.TranslationBlockGrouper
import eu.kanade.translation.model.TranslationLayoutCollisionResolver
import eu.kanade.translation.model.TranslationRecoveryPolicy
import eu.kanade.translation.model.TranslationRegion
import eu.kanade.translation.model.normalizeTranslationText
import eu.kanade.translation.model.withReliableSourceMetrics
import eu.kanade.translation.recognizer.OcrEngineFactory
import eu.kanade.translation.recognizer.OcrEngineManager
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.OcrImage
import eu.kanade.translation.recognizer.OcrTextBlock
import eu.kanade.translation.recognizer.SpeechBubbleAnalyzer
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.recognizer.WebtoonBubbleAnalysisPlanner
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.TextTranslator
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TextTranslators
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import logcat.LogPriority
import mihon.core.archive.archiveReader
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.lang.launchUI
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.i18n.at.ATMR
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.Format
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

internal data class TextTranslatorConfiguration(
    val primaryEngine: Int,
    val fallbackEngine: Int,
    val fromLang: TextRecognizerLanguage,
    val toLang: TextTranslatorLanguage,
    val model: String,
    val apiKey: String,
    val temperature: String,
    val maxOutputTokens: String,
    val deepLApiKey: String,
) {
    companion object {
        fun from(
            preferences: TranslationPreferences,
            fromLang: TextRecognizerLanguage,
            toLang: TextTranslatorLanguage,
        ): TextTranslatorConfiguration {
            val primaryEngine = preferences.translationEngine().get()
            val llmProvider = TextTranslators.entries.getOrNull(primaryEngine)?.llmProvider
            llmProvider?.let(preferences::migrateLegacyLlmSettings)
            return TextTranslatorConfiguration(
                primaryEngine = primaryEngine,
                fallbackEngine = preferences.translationFallbackEngine().get(),
                fromLang = fromLang,
                toLang = toLang,
                model = llmProvider?.let { preferences.llmModel(it).get() }.orEmpty(),
                apiKey = llmProvider?.let { preferences.llmApiKey(it).get() }.orEmpty(),
                temperature = preferences.translationEngineTemperature().get(),
                maxOutputTokens = preferences.translationEngineMaxOutputTokens().get(),
                deepLApiKey = preferences.deepLApiKey().get(),
            )
        }
    }
}

class ChapterTranslator(
    private val context: Context,
    private val provider: TranslationProvider,
    private val downloadProvider: DownloadProvider = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val translationPreferences: TranslationPreferences = Injekt.get(),
    private val fileMutex: Mutex = Mutex(),
) {

    private val _queueState = MutableStateFlow<List<Translation>>(emptyList())
    val queueState = _queueState.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var translationJob: Job? = null

    private val notifier = TranslationNotifier(context)
    private val sessionLock = Any()
    private var completedChaptersInSession = 0
    private var totalChaptersInSession = 0

    val isRunning: Boolean
        get() = translationJob?.isActive == true

    @Volatile
    var isPaused: Boolean = false

    private val ocrEngineManager = OcrEngineManager { type, language ->
        eu.kanade.translation.detection.createExperimentalDbnetOcrEngine(
            context,
            OcrEngineFactory.create(context, type, language),
            enabled = { translationPreferences.dbnetExperimental().get() },
        )
    }
    private val aotInpaintClient = AotInpaintClient(context)
    private val activeInpaintJobs = AtomicInteger(0)
    private val translatorMutex = Mutex()
    private var textTranslator: TextTranslator? = null
    private var textTranslatorConfiguration: TextTranslatorConfiguration? = null

    private suspend fun ensureTextTranslator(
        fromLang: TextRecognizerLanguage,
        toLang: TextTranslatorLanguage,
    ): TextTranslator = translatorMutex.withLock {
        val configuration = TextTranslatorConfiguration.from(
            preferences = translationPreferences,
            fromLang = fromLang,
            toLang = toLang,
        )
        if (textTranslator == null || textTranslatorConfiguration != configuration) {
            withContext(Dispatchers.IO) { textTranslator?.close() }
            textTranslator = TextTranslators.fromPref(translationPreferences.translationEngine())
                .build(translationPreferences, fromLang, toLang)
            textTranslatorConfiguration = configuration
        }
        requireNotNull(textTranslator)
    }

    fun start(): Boolean {
        if (isRunning || queueState.value.isEmpty()) return false
        val pending = queueState.value.filter { it.status != Translation.State.TRANSLATED }
        pending.forEach { if (it.status != Translation.State.QUEUE) it.status = Translation.State.QUEUE }
        isPaused = false
        launchTranslatorJob()
        return pending.isNotEmpty()
    }

    fun stop(reason: String? = null) {
        cancelTranslatorJob()
        queueState.value.filter { it.status == Translation.State.TRANSLATING }.forEach {
            it.status =
                Translation.State.ERROR
        }
        if (reason == null || !isPaused) releaseOcrEngineAsync()
        if (reason != null) return
        isPaused = false
    }

    fun pause() {
        cancelTranslatorJob()
        queueState.value.filter { it.status == Translation.State.TRANSLATING }.forEach {
            it.status =
                Translation.State.QUEUE
        }
        isPaused = true
    }

    fun clearQueue() {
        cancelTranslatorJob()
        releaseOcrEngineAsync()
        internalClearQueue()
    }

    private fun launchTranslatorJob() {
        if (isRunning) return
        translationJob = scope.launch {
            val activeTranslationFlow = queueState.transformLatest { queue ->
                while (true) {
                    val activeTranslations = queue.asSequence().filter {
                        it.status.value <=
                            Translation.State.TRANSLATING.value
                    }
                        .groupBy { it.source.id }.toList().take(5).map { (_, translations) -> translations.first() }
                    emit(activeTranslations)
                    if (activeTranslations.isEmpty()) break
                    combine(activeTranslations.map(Translation::statusFlow)) { states ->
                        states.contains(Translation.State.ERROR)
                    }
                        .filter { it }.first()
                }
            }.distinctUntilChanged()
            supervisorScope {
                val translationJobs = mutableMapOf<Translation, Job>()
                activeTranslationFlow.collectLatest { activeTranslations ->
                    translationJobs.filter { it.key !in activeTranslations }.forEach { (download, job) ->
                        job.cancel()
                        translationJobs.remove(download)
                    }
                    activeTranslations.filter { it !in translationJobs }.forEach { translation ->
                        translationJobs[translation] = launchTranslationJob(translation)
                    }
                }
            }
        }
    }

    private fun CoroutineScope.launchTranslationJob(translation: Translation) = launchIO {
        try {
            translateChapter(translation)
            if (translation.status == Translation.State.TRANSLATED) {
                synchronized(sessionLock) { completedChaptersInSession++ }
                removeFromQueue(translation)
            }
            if (areAllTranslationsFinished()) stop()
        } catch (e: Throwable) {
            if (e is CancellationException) throw e
            logcat(LogPriority.ERROR, e)
            stop()
        }
    }

    private fun cancelTranslatorJob() {
        translationJob?.cancel()
        translationJob = null
    }

    fun queueChapter(manga: Manga, chapter: Chapter) {
        val source = sourceManager.get(manga.source)
            ?.takeIf { it !is AnimeSource && it !is INovelSource }
            ?: return
        if (provider.findTranslationFile(chapter.name, chapter.scanlator, manga.title, source) != null) return
        val existing = queueState.value.find { it.chapter.id == chapter.id }
        if (existing != null) {
            if (existing.status == Translation.State.ERROR) {
                removeFromQueue(existing)
            } else {
                return
            }
        }
        val fromLang = TextRecognizerLanguage.fromPref(translationPreferences.translateFromLanguage())
        val toLang = TextTranslatorLanguage.fromPref(translationPreferences.translateToLanguage())
        val ocrType = OcrEngineType.fromPref(translationPreferences.ocrEngine())
        if (!ocrType.supports(fromLang)) {
            launchUI { context.toast(ATMR.strings.error_paddle_ocr_english_only) }
            return
        }
        val engine = TextTranslators.fromPref(translationPreferences.translationEngine())
        if (engine == TextTranslators.MLKIT && !TextTranslatorLanguage.mlkitSupportedLanguages().contains(toLang)) {
            launchUI { context.toast(ATMR.strings.error_mlkit_language_unsupported) }
            return
        }
        addToQueue(Translation(source, manga, chapter, fromLang, toLang))
    }

    private fun resolveChapterPath(translation: Translation): UniFile? {
        downloadProvider.findChapterDir(
            translation.chapter.name,
            translation.chapter.scanlator,
            translation.chapter.url,
            translation.manga.title,
            translation.source,
        )?.let { return it }

        val localSource = translation.source as? LocalSource ?: return null
        val sChapter = SChapter.create().apply {
            url = translation.chapter.url
            name = translation.chapter.name
        }
        return runCatching {
            when (val format = localSource.getFormat(sChapter)) {
                is Format.Directory -> format.file
                is Format.Archive -> format.file
                is Format.Epub -> null
            }
        }.getOrNull()
    }

    private suspend fun translateChapter(translation: Translation) {
        val pipelineStart = System.nanoTime()
        val selectedOcrType = OcrEngineType.fromPref(translationPreferences.ocrEngine())
        var processedPages = 0
        var accumulatedOcrTimeMs = 0L
        translation.status = Translation.State.TRANSLATING
        try {
            val chapterNumber = synchronized(sessionLock) { completedChaptersInSession + 1 }
            notifier.onPreparing(translation.manga, translation.chapter.name, chapterNumber, currentSessionTotal())
            val translator = ensureTextTranslator(translation.fromLang, translation.toLang)
            val strictOcrGrouping = selectedOcrType == OcrEngineType.PADDLE_OCR
            val translationMangaDir = provider.getMangaDir(translation.manga.title, translation.source)
            val saveFile = provider.getTranslationFileName(translation.chapter.name, translation.chapter.scanlator)
            val chapterPath = resolveChapterPath(translation)
                ?: error("O capítulo original não foi encontrado para tradução.")

            val pages = mutableMapOf<String, PageTranslation>()
            val chapterPages = getChapterPages(chapterPath)
            val totalPageCount = chapterPages.pages.size
            var inpaintedBlocksTotal = 0
            var accumulatedInpaintTimeMs = 0L

            chapterPages.use {
                val tmpName = "tmp-${translation.chapter.id}"
                translationMangaDir.findFile(tmpName)?.delete()
                val tmpFile = translationMangaDir.createFile(tmpName)!!
                try {
                    withContext(Dispatchers.IO) {
                        chapterPages.pages.forEachIndexed { index, (fileName, streamFn) ->
                            coroutineContext.ensureActive()
                            streamFn().use { tmpFile.openOutputStream().use { out -> it.copyTo(out) } }
                            val result = ocrEngineManager.withEngine(
                                selectedOcrType,
                                translation.fromLang,
                            ) { recognizer ->
                                recognizer.recognize(OcrImage(tmpFile.uri) { checkNotNull(tmpFile.openInputStream()) })
                            }
                            processedPages++
                            accumulatedOcrTimeMs += result.metrics?.ocrTimeMs ?: 0L
                            val blocks = result.blocks.map { block ->
                                block.copy(text = normalizeTranslationText(block.text))
                            }.filter { it.text.length > 1 && !TranslationRecoveryPolicy.isWatermarkOrCredit(it.text) }
                            val pageTranslation = analyzeAndConvertPage(
                                tmpFile = tmpFile,
                                blocks = blocks,
                                width = result.width,
                                height = result.height,
                                includeSoundEffects = translationPreferences.translateSoundEffects().get(),
                                strictOcrGrouping = strictOcrGrouping,
                            )
                            if (pageTranslation.blocks.isNotEmpty()) pages[fileName] = pageTranslation
                            notifier.onPageProgress(
                                translation.manga,
                                translation.chapter.name,
                                index + 1,
                                totalPageCount,
                                chapterNumber,
                                currentSessionTotal(),
                            )
                        }
                    }
                } finally {
                    tmpFile.delete()
                }

                val automaticPages = pages.mapValuesTo(mutableMapOf()) { (_, page) ->
                    PageTranslation(
                        page.blocks.filter(::isTranslatableBlock).toMutableList(),
                        page.imgWidth,
                        page.imgHeight,
                    )
                }
                withContext(Dispatchers.IO) {
                    notifier.onTextTranslation(
                        translation.manga,
                        translation.chapter.name,
                        totalPageCount,
                        chapterNumber,
                        currentSessionTotal(),
                    )

                    // Pipeline Overlapping: Dispatch network translation asynchronously
                    val translationDeferred = async(Dispatchers.IO) {
                        translator.translate(
                            automaticPages,
                            ComicTranslationContext(
                                mangaTitle = translation.manga.title,
                                chapterName = translation.chapter.name,
                                onProgress = { completedPages, translatedTotalPages, completedBatches, totalBatches ->
                                    notifier.onTextTranslationBatchProgress(
                                        manga = translation.manga,
                                        chapterName = translation.chapter.name,
                                        completedPages = completedPages,
                                        totalPages = translatedTotalPages,
                                        completedBatches = completedBatches,
                                        totalBatches = totalBatches,
                                        chapterNumber = chapterNumber,
                                        chapterTotal = currentSessionTotal(),
                                    )
                                },
                            ),
                        )
                    }

                    // While waiting for network LLM response, pre-extract and index manual candidates concurrently
                    val manualCandidatesByPage = pages.mapValues { (_, page) ->
                        page.blocks.filterNot(::isTranslatableBlock)
                    }

                    // Await LLM translation network result
                    translationDeferred.await()

                    // Multi-core parallel post-translation grouping across pages
                    supervisorScope {
                        automaticPages.values.map { page ->
                            async(Dispatchers.Default) {
                                page.blocks = TranslationBlockGrouper.group(page.blocks, strict = strictOcrGrouping)
                            }
                        }.awaitAll()
                    }

                    pages.forEach { (pageKey, page) ->
                        val manualCandidates = manualCandidatesByPage[pageKey].orEmpty()
                            .filterNot { TranslationRecoveryPolicy.isWatermarkOrCredit(it.text) }
                        val translatedBlocks = automaticPages[pageKey]?.blocks.orEmpty()
                            .filterNot {
                                it.translation.isBlank() ||
                                    it.translation.contains("RTMTH", ignoreCase = true) ||
                                    TranslationRecoveryPolicy.isWatermarkOrCredit(it.text) ||
                                    TranslationRecoveryPolicy.isWatermarkOrCredit(it.translation)
                            }
                        page.blocks = (translatedBlocks + manualCandidates)
                            .sortedWith(compareBy<TranslationBlock> { it.y }.thenBy { it.x }).toMutableList()
                        TranslationLayoutCollisionResolver.resolveInPlace(page.blocks, page.imgWidth, page.imgHeight)
                    }

                    if (translationPreferences.inpainterAot().get() && AotInpaintClient.isDeviceSupported()) {
                        val inpaintStart = System.nanoTime()
                        activeInpaintJobs.incrementAndGet()
                        inpaintedBlocksTotal = try {
                            applyAotInpaintingToPages(
                                translation = translation,
                                chapterPages = chapterPages,
                                pages = pages,
                                chapterNumber = chapterNumber,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Throwable) {
                            logcat(LogPriority.WARN, error) {
                                "AOT-GAN post-processing failed; keeping translated chapter without neural patches"
                            }
                            0
                        } finally {
                            if (activeInpaintJobs.decrementAndGet() <= 0) {
                                activeInpaintJobs.set(0)
                                runCatching { aotInpaintClient.close() }
                            }
                        }
                        accumulatedInpaintTimeMs = elapsedMs(inpaintStart)
                    }
                }
            }
            fileMutex.withLock {
                saveTranslatedPages(translationMangaDir, saveFile, pages)
            }
            translation.status = Translation.State.TRANSLATED
            logcat(LogPriority.INFO) {
                "OCR chapter engine=$selectedOcrType pages=$processedPages ocrMs=$accumulatedOcrTimeMs " +
                    "inpaintBlocks=$inpaintedBlocksTotal inpaintMs=$accumulatedInpaintTimeMs " +
                    "totalMs=${elapsedMs(pipelineStart)} failures=0"
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            translation.status = Translation.State.ERROR
            notifier.onError(translation.manga, translation.chapter.name, error)
            logcat(LogPriority.ERROR, error) {
                "OCR chapter failure engine=$selectedOcrType pages=$processedPages ocrMs=$accumulatedOcrTimeMs " +
                    "totalMs=${elapsedMs(pipelineStart)} failures=1 error=${error::class.simpleName}"
            }
        }
    }

    private fun saveTranslatedPages(
        translationMangaDir: UniFile,
        saveFile: String,
        pages: Map<String, PageTranslation>,
    ) {
        val existing = translationMangaDir.findFile(saveFile)
        val targetFile = existing
            ?: translationMangaDir.createFile(saveFile)
            ?: error("Não foi possível criar o arquivo de tradução.")

        val streamOpened = runCatching {
            val output = context.contentResolver.openOutputStream(targetFile.uri, "wt")
                ?: targetFile.openOutputStream()
            output.buffered().use { buffered ->
                Json.encodeToStream(pages, buffered)
                buffered.flush()
            }
        }
        if (streamOpened.isSuccess) return

        existing?.delete()
        val recreated = translationMangaDir.createFile(saveFile)
            ?: throw (
                streamOpened.exceptionOrNull()
                    ?: IllegalStateException("Não foi possível salvar o arquivo de tradução.")
                )
        recreated.openOutputStream().buffered().use { buffered ->
            Json.encodeToStream(pages, buffered)
            buffered.flush()
        }
    }

    private suspend fun applyAotInpaintingToPages(
        translation: Translation,
        chapterPages: ChapterPages,
        pages: Map<String, PageTranslation>,
        chapterNumber: Int,
    ): Int {
        val targetEntries = chapterPages.pages.filter { (fileName, _) ->
            pages[fileName]?.blocks?.any(AotPageInpainter::needsAotInpaint) == true
        }
        if (targetEntries.isEmpty()) return 0

        try {
            coroutineContext.ensureActive()
            aotInpaintClient.ensureModelsAvailable(
                onDownloadRequired = {
                    DbnetNotification.post {
                        context.applicationContext.toast(
                            "AOT-GAN: baixando modelo de remoção de texto por IA (~11 MB)...",
                        )
                    }
                },
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            logcat(LogPriority.WARN, error) { "AOT-GAN model unavailable; falling back to standard cleanup" }
            DbnetNotification.post {
                context.applicationContext.toast(
                    "AOT-GAN indisponível no momento; mantendo limpeza rápida de cor.",
                )
            }
            return 0
        }

        val scratchDir = File(context.cacheDir, "aot-inpaint").apply { mkdirs() }
        var inpaintedTotal = 0
        var consecutiveFailures = 0

        for ((idx, entry) in targetEntries.withIndex()) {
            coroutineContext.ensureActive()
            val (fileName, streamFn) = entry
            val pageTranslation = pages[fileName] ?: continue
            notifier.onInpaintingProgress(
                manga = translation.manga,
                chapterName = translation.chapter.name,
                page = idx + 1,
                totalPages = targetEntries.size,
                chapterNumber = chapterNumber,
                chapterTotal = currentSessionTotal(),
            )
            val tempImg = File.createTempFile("aot-page-", ".img", scratchDir)
            try {
                streamFn().use { input ->
                    tempImg.outputStream().use { out ->
                        input.copyTo(out)
                    }
                }
                when (val res = aotInpaintClient.inpaintPage(tempImg, pageTranslation)) {
                    is AotInpaintResult.Success -> {
                        inpaintedTotal += res.inpaintedBlocks
                        consecutiveFailures = 0
                    }
                    is AotInpaintResult.Failure -> {
                        consecutiveFailures++
                        logcat(LogPriority.WARN) { "AOT-GAN page failure ($fileName): ${res.reason}" }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                consecutiveFailures++
                logcat(LogPriority.WARN, error) { "AOT-GAN page error ($fileName)" }
            } finally {
                tempImg.delete()
            }
            if (consecutiveFailures >= 3) {
                logcat(LogPriority.WARN) { "Aborting remaining AOT-GAN pages after 3 consecutive failures" }
                break
            }
        }
        return inpaintedTotal
    }

    private fun analyzeAndConvertPage(
        tmpFile: UniFile,
        blocks: List<OcrTextBlock>,
        width: Int,
        height: Int,
        includeSoundEffects: Boolean,
        strictOcrGrouping: Boolean,
    ): PageTranslation {
        if (blocks.isNotEmpty() && WebtoonBubbleAnalysisPlanner.shouldUseTiledAnalysis(width, height)) {
            val tiledTranslation = tryTiledPageAnalysis(
                tmpFile = tmpFile,
                blocks = blocks,
                width = width,
                height = height,
                includeSoundEffects = includeSoundEffects,
                strictOcrGrouping = strictOcrGrouping,
            )
            if (tiledTranslation != null) return tiledTranslation
        }

        val rawRegions = blocks.map { block -> TranslationRegion(block.x, block.y, block.width, block.height) }
        val analysisBitmap = decodeAnalysisBitmap(tmpFile, width, height)
        return try {
            val analyzer = analysisBitmap?.let { SpeechBubbleAnalyzer(it, width, height, rawRegions) }
            convertToPageTranslation(
                blocks = blocks,
                width = width,
                height = height,
                includeSoundEffects = includeSoundEffects,
                strictOcrGrouping = strictOcrGrouping,
                analyzeBlocks = analyzer?.let { a -> { targetBlocks -> analyzeTranslationBlocks(targetBlocks, a) } },
            )
        } finally {
            analysisBitmap?.recycle()
        }
    }

    private fun tryTiledPageAnalysis(
        tmpFile: UniFile,
        blocks: List<OcrTextBlock>,
        width: Int,
        height: Int,
        includeSoundEffects: Boolean,
        strictOcrGrouping: Boolean,
    ): PageTranslation? {
        val slices = WebtoonBubbleAnalysisPlanner.planSlices(width, height)
        if (slices.isEmpty()) return null
        val rawRegions = blocks.map { block -> TranslationRegion(block.x, block.y, block.width, block.height) }
        val decoder = runCatching {
            tmpFile.openInputStream().use { input ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BitmapRegionDecoder.newInstance(input)
                } else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(input, false)
                }
            }
        }.getOrNull() ?: return null

        val decodeOpts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        try {
            return convertToPageTranslation(
                blocks = blocks,
                width = width,
                height = height,
                includeSoundEffects = includeSoundEffects,
                strictOcrGrouping = strictOcrGrouping,
                analyzeBlocks = { targetBlocks ->
                    val blockRegions = targetBlocks.map { TranslationRegion(it.x, it.y, it.width, it.height) }
                    val assignments = WebtoonBubbleAnalysisPlanner.assignIndicesToSlices(slices, blockRegions)
                    for ((sliceIndex, indices) in assignments) {
                        val slice = slices[sliceIndex]
                        val sliceBitmap = runCatching {
                            decoder.decodeRegion(Rect(0, slice.top, width, slice.bottom), decodeOpts)
                        }.getOrNull() ?: continue
                        try {
                            val localRawRegions = WebtoonBubbleAnalysisPlanner.toSliceLocalRegions(rawRegions, slice)
                            val analyzer = SpeechBubbleAnalyzer(sliceBitmap, width, slice.height, localRawRegions)
                            for (blockIdx in indices) {
                                val block = targetBlocks[blockIdx]
                                val localBlock = WebtoonBubbleAnalysisPlanner.toSliceLocalBlock(block, slice)
                                val analysis = WebtoonBubbleAnalysisPlanner.shiftAnalysisToPage(
                                    analysis = analyzer.analyze(localBlock),
                                    slice = slice,
                                    pageWidth = width,
                                    pageHeight = height,
                                )
                                applyBubbleAnalysis(block, analysis)
                            }
                        } finally {
                            sliceBitmap.recycle()
                        }
                    }
                },
            )
        } finally {
            decoder.recycle()
        }
    }

    private fun convertToPageTranslation(
        blocks: List<OcrTextBlock>,
        width: Int,
        height: Int,
        includeSoundEffects: Boolean,
        strictOcrGrouping: Boolean,
        analyzeBlocks: ((List<TranslationBlock>) -> Unit)?,
    ): PageTranslation {
        val translation = PageTranslation(imgWidth = width.toFloat(), imgHeight = height.toFloat())
        for (block in blocks) {
            translation.blocks.add(
                TranslationBlock(
                    text = block.text, width = block.width, height = block.height,
                    symWidth = block.symbolWidth, symHeight = block.symbolHeight, angle = block.angle,
                    x = block.x, y = block.y,
                    dbnetCleanupMask = block.dbnetCleanupMask,
                ).withReliableSourceMetrics(),
            )
        }
        if (analyzeBlocks == null) {
            if (!includeSoundEffects) {
                translation.blocks.removeAll { block ->
                    isLikelySoundEffect(block, width, height)
                }
            }
            translation.blocks.removeAll { block -> TranslationRecoveryPolicy.isWatermarkOrCredit(block.text) }
            return translation
        }
        analyzeBlocks(translation.blocks)
        translation.blocks = TranslationBlockGrouper.group(translation.blocks, strict = strictOcrGrouping)
        analyzeBlocks(translation.blocks)
        if (!includeSoundEffects) translation.blocks.removeAll { block -> isLikelySoundEffect(block, width, height) }
        translation.blocks.removeAll { block -> TranslationRecoveryPolicy.isWatermarkOrCredit(block.text) }
        return translation
    }

    private fun analyzeTranslationBlocks(blocks: List<TranslationBlock>, analyzer: SpeechBubbleAnalyzer) {
        blocks.forEach { block ->
            applyBubbleAnalysis(block, analyzer.analyze(block))
        }
    }

    private fun applyBubbleAnalysis(
        block: TranslationBlock,
        analysis: eu.kanade.translation.recognizer.SpeechBubbleAnalysis,
    ) {
        block.cleanupRegion = analysis.cleanupRegion
        block.layoutRegion = analysis.layoutRegion
        block.backgroundColor = analysis.backgroundColor
        block.foregroundColor = analysis.foregroundColor
        block.balloonDetected = analysis.balloonDetected
        block.geometryVersion = CURRENT_TRANSLATION_GEOMETRY_VERSION
    }

    private fun isTranslatableBlock(block: TranslationBlock): Boolean {
        return TranslationRecoveryPolicy.isTranslatable(block)
    }

    private fun decodeAnalysisBitmap(file: UniFile, width: Int, height: Int): Bitmap? = runCatching {
        var sampleSize = 1
        while (true) {
            val sampledPixels = (width / sampleSize).toLong() * (height / sampleSize).toLong()
            val nextSampleSize = sampleSize * 2
            if (sampledPixels <= MAX_ANALYSIS_PIXELS || width / nextSampleSize < MIN_ANALYSIS_WIDTH) break
            sampleSize = nextSampleSize
        }
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inSampleSize =
                sampleSize
        }
        file.openInputStream().use { BitmapFactory.decodeStream(it, null, options) }
    }.getOrNull()

    private fun isLikelySoundEffect(block: TranslationBlock, pageWidth: Int, pageHeight: Int): Boolean {
        if (block.balloonDetected) return false
        val compactText = block.text.filterNot(Char::isWhitespace)
        if (compactText.length !in 1..12) return false
        val words = block.text.split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
        if (words.size >= 2 || block.text.any { it in "?!.,\"'…" }) return false
        val glyphWidthRatio = block.symWidth / pageWidth.coerceAtLeast(1)
        val glyphHeightRatio = block.symHeight / pageHeight.coerceAtLeast(1)
        return glyphWidthRatio >= 0.045f || glyphHeightRatio >= 0.045f
    }

    private fun getChapterPages(chapterPath: UniFile): ChapterPages {
        if (chapterPath.isFile) {
            val reader = chapterPath.archiveReader(context)
            try {
                val pages = reader.useEntries { entries ->
                    entries.filter { it.isFile && ImageUtil.isImage(it.name) { reader.getInputStream(it.name)!! } }
                        .sortedWith { f1, f2 -> f1.name.compareToCaseInsensitiveNaturalOrder(f2.name) }
                        .map { entry -> Pair(entry.name) { reader.getInputStream(entry.name)!! } }.toList()
                }
                return ChapterPages(pages, reader)
            } catch (error: Throwable) {
                reader.close()
                throw error
            }
        } else {
            val pages = chapterPath.listFiles()!!.filter { ImageUtil.isImage(it.name) }
                .map { entry -> Pair(entry.name!!) { entry.openInputStream() } }.toList()
            return ChapterPages(pages)
        }
    }

    private class ChapterPages(
        val pages: List<Pair<String, () -> InputStream>>,
        private val closeable: Closeable? = null,
    ) : Closeable {
        override fun close() {
            closeable?.close()
        }
    }

    private fun areAllTranslationsFinished(): Boolean = queueState.value.none {
        it.status.value <=
            Translation.State.TRANSLATING.value
    }

    private fun addToQueue(translation: Translation) {
        synchronized(sessionLock) {
            if (_queueState.value.isEmpty() &&
                !isRunning
            ) {
                completedChaptersInSession = 0
                totalChaptersInSession = 0
            }
            totalChaptersInSession++
        }
        translation.status = Translation.State.QUEUE
        _queueState.update { it + translation }
    }

    private fun removeFromQueue(translation: Translation) {
        _queueState.update {
            if (translation.status == Translation.State.TRANSLATING || translation.status == Translation.State.QUEUE) {
                translation.status = Translation.State.NOT_TRANSLATED
            }
            it - translation
        }
    }

    private inline fun removeFromQueueIf(predicate: (Translation) -> Boolean) {
        _queueState.update { queue ->
            val translations = queue.filter { predicate(it) }
            translations.forEach { translation ->
                if (translation.status == Translation.State.TRANSLATING ||
                    translation.status == Translation.State.QUEUE
                ) {
                    translation.status = Translation.State.NOT_TRANSLATED
                }
            }
            queue - translations
        }
    }

    fun removeFromQueue(chapter: Chapter) {
        removeFromQueueIf { it.chapter.id == chapter.id }
    }
    fun removeFromQueue(manga: Manga) {
        removeFromQueueIf { it.manga.id == manga.id }
    }

    private fun internalClearQueue() {
        _queueState.update {
            it.forEach { translation ->
                if (translation.status == Translation.State.TRANSLATING ||
                    translation.status == Translation.State.QUEUE
                ) {
                    translation.status = Translation.State.NOT_TRANSLATED
                }
            }
            emptyList()
        }
        synchronized(sessionLock) {
            completedChaptersInSession = 0
            totalChaptersInSession = 0
        }
        notifier.dismissProgress()
    }

    fun onWorkerFinished() {
        synchronized(sessionLock) {
            completedChaptersInSession = 0
            totalChaptersInSession = _queueState.value.count { it.status == Translation.State.ERROR }
        }
        if (!isPaused) releaseOcrEngineAsync()
        notifier.dismissProgress()
    }

    private fun releaseOcrEngineAsync() {
        scope.launch {
            try {
                ocrEngineManager.release()
            } catch (error: Throwable) {
                logcat(LogPriority.ERROR, error)
            }
            if (activeInpaintJobs.get() == 0) {
                try {
                    aotInpaintClient.close()
                } catch (error: Throwable) {
                    logcat(LogPriority.ERROR, error)
                }
            }
        }
    }

    private fun currentSessionTotal(): Int = synchronized(sessionLock) {
        totalChaptersInSession.coerceAtLeast(completedChaptersInSession + 1)
    }

    private fun elapsedMs(startNanos: Long): Long = (System.nanoTime() - startNanos) / NANOS_PER_MILLISECOND

    private companion object {
        const val NANOS_PER_MILLISECOND = 1_000_000L
        const val MAX_ANALYSIS_PIXELS = 6_000_000L
        const val MIN_ANALYSIS_WIDTH = 128
    }
}
