package eu.kanade.translation.benchmark

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Typeface
import android.net.Uri
import android.os.Debug
import android.util.Base64
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import kotlinx.coroutines.tasks.await
import eu.kanade.tachiyomi.data.discord.DiscordCoverBackdropStyle
import eu.kanade.tachiyomi.data.discord.DiscordCoverFraming
import eu.kanade.tachiyomi.data.discord.DiscordCoverMode
import eu.kanade.translation.detection.OpenCvPageInpainter
import eu.kanade.translation.memory.TranslationGlossary
import eu.kanade.translation.memory.TranslationMemory
import eu.kanade.translation.memory.TranslationMemoryEntryType
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.TranslationBlockGrouper
import eu.kanade.translation.model.TranslationRegion
import eu.kanade.translation.model.defaultCleanupRegion
import eu.kanade.translation.model.defaultLayoutRegion
import eu.kanade.translation.model.resolvedCleanupPatches
import eu.kanade.translation.model.sourceRegion
import eu.kanade.translation.model.withReliableSourceMetrics
import eu.kanade.translation.presentation.BalloonTextShaper
import eu.kanade.translation.recognizer.MlKitOcrEngine
import eu.kanade.translation.recognizer.OcrEngine
import eu.kanade.translation.recognizer.OcrEngineManager
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.OcrImage
import eu.kanade.translation.recognizer.OcrPage
import eu.kanade.translation.recognizer.OcrTextBlock
import eu.kanade.translation.recognizer.PaddleOcrEngine
import eu.kanade.translation.recognizer.PanelBarrierDetector
import eu.kanade.translation.recognizer.SmartOcrEngine
import eu.kanade.translation.recognizer.SpeechBubbleAnalyzer
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.recognizer.online.OcrSpaceEngine
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TextTranslators
import eu.kanade.translation.translator.postEditMachineTranslation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import logcat.LogPriority
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * On-device OCR, layout/inpainting, translation, and cover framing benchmark runner.
 * Evaluates splits (`dev`, `val`, `test_final`, `authentic_ccby`) and separates pure
 * recognition accuracy (`recognitionCer`) from native vs unified reading-order accuracy,
 * grouped union IoU, post-grouper IoU, and pixel-level glyph containment.
 */
object OcrCorpusBenchmarkRunner {

    private const val DEFAULT_CORPUS_DIR_V4 = "/sdcard/Documents/ocr-corpus-v4"
    private const val DEFAULT_CORPUS_DIR_V3 = "/sdcard/Documents/ocr-corpus-v3"
    private const val DEFAULT_TRANS_BENCH = "/sdcard/Documents/translation-benchmark-ptbr.json"
    private const val DEFAULT_OUT_DIR = "/sdcard/Documents/ocr-benchmark-results"

    private data class GtBlock(
        val id: String,
        val text: String,
        val expectedPtBr: String,
        val type: String,
        val vertical: Boolean,
        val readingOrder: Int,
        val textBox: FloatArray,
        val balloon: FloatArray,
        val panelId: String? = null,
    )

    private data class PageEval(
        val recognitionCer: Double,
        val exclusiveRecognitionCer: Double,
        val normalizedPunctCer: Double,
        val dialogueExclusiveCer: Double?,
        val sfxExclusiveCer: Double?,
        val labelExclusiveCer: Double?,
        val pageCerNativeOrder: Double,
        val pageCerUnifiedOrder: Double,
        val wer: Double?,
        val recognitionWer: Double?,
        val precision: Double,
        val recall: Double,
        val f1: Double,
        val avgIoU: Double,
        val groupedUnionIoU: Double,
        val postGrouperIoU: Double,
        val balloonGroupingAccuracy: Double,
        val exact1to1Rate: Double,
        val overMergeRate: Double,
        val underMergeRate: Double,
        val crossPanelMergeCount: Int,
        val hallucinationFpCount: Int,
        val hallucinationFpRate: Double,
        val crossScriptFpCount: Int,
        val crossScriptFpRate: Double,
        val orderMatchNative: Double,
        val orderMatchUnified: Double,
    )

    private data class PageRecord(
        val split: String,
        val language: String,
        val category: String,
        val wallMs: Long,
        val eval: PageEval,
        val vertical: Boolean,
    )

    private fun mapLang(code: String): TextRecognizerLanguage = when {
        code.startsWith("ja") -> TextRecognizerLanguage.JAPANESE
        code.startsWith("ko") -> TextRecognizerLanguage.KOREAN
        code.startsWith("zh") -> TextRecognizerLanguage.CHINESE
        else -> TextRecognizerLanguage.ENGLISH
    }

    private fun supportsWer(langCode: String): Boolean =
        langCode == "en" || langCode == "es" || langCode == "pt-BR" || langCode == "ko"

    private fun resolveCorpusDir(context: Context, corpusDirPath: String?): File {
        val extRoot = context.getExternalFilesDir(null)
        return when {
            !corpusDirPath.isNullOrBlank() -> File(corpusDirPath)
            extRoot != null && File(extRoot, "ocr-corpus-v4/manifest.json").exists() -> File(extRoot, "ocr-corpus-v4")
            File(DEFAULT_CORPUS_DIR_V4, "manifest.json").exists() -> File(DEFAULT_CORPUS_DIR_V4)
            extRoot != null && File(extRoot, "ocr-corpus-v3/manifest.json").exists() -> File(extRoot, "ocr-corpus-v3")
            else -> File(DEFAULT_CORPUS_DIR_V3)
        }
    }

    private fun resolveOutDir(context: Context, outDirPath: String?): File {
        val extRoot = context.getExternalFilesDir(null)
        return when {
            !outDirPath.isNullOrBlank() -> File(outDirPath)
            extRoot != null -> File(extRoot, "ocr-benchmark-results")
            else -> File(DEFAULT_OUT_DIR)
        }.apply { mkdirs() }
    }

    suspend fun runCorpus(
        context: Context,
        corpusDirPath: String? = null,
        outDirPath: String? = null,
    ): File = withContext(Dispatchers.IO) {
        val corpusDir = resolveCorpusDir(context, corpusDirPath)
        val manifestFile = File(corpusDir, "manifest.json")
        require(manifestFile.exists()) { "Corpus manifest not found at ${manifestFile.absolutePath}" }

        val outDir = resolveOutDir(context, outDirPath)
        val overlayDir = File(outDir, "overlays").apply { mkdirs() }
        val manifest = JSONObject(manifestFile.readText())
        val pagesJson = manifest.getJSONArray("pages")
        val corpusVersion = manifest.optInt("version", 3)
        val datasetType = manifest.optString("datasetType", "synthetic")
        val isAuthentic = datasetType.startsWith("authentic")
        val benchFileName = if (isAuthentic) "ocr_benchmark_authentic.json" else "ocr_benchmark.json"
        val layoutAuditFileName = if (isAuthentic) "layout_inpaint_audit_authentic.json" else "layout_inpaint_audit.json"
        val overlayPrefix = if (isAuthentic) "auth_" else ""

        val engineTypes = listOf(OcrEngineType.ML_KIT, OcrEngineType.PADDLE_OCR, OcrEngineType.AUTO_SMART)
        val engineResults = JSONArray()

        for (engineType in engineTypes) {
            val perPage = JSONArray()
            Runtime.getRuntime().gc()
            val records = mutableListOf<PageRecord>()
            val pssSamplesKb = mutableListOf<Int>()
            var initTotalMs = 0L
            val memInfoBefore = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
            val pssBeforeKb = memInfoBefore.totalPss
            pssSamplesKb += pssBeforeKb

            // Match production OcrEngineManager LRU cap = 1 active engine instance at a time
            val activeEngines = mutableMapOf<TextRecognizerLanguage, OcrEngine>()
            var coldInitCount = 0
            try {
                for (i in 0 until pagesJson.length()) {
                    val pObj = pagesJson.getJSONObject(i)
                    val relFile = pObj.getString("file")
                    val split = pObj.getString("split")
                    val category = pObj.getString("category")
                    val langCode = pObj.getString("language")
                    val langEnum = mapLang(langCode)
                    val imgFile = File(corpusDir, relFile)
                    if (!imgFile.exists()) continue

                    val gtBlocksJson = pObj.getJSONArray("blocks")
                    val gtBlocks = (0 until gtBlocksJson.length()).map { bIdx ->
                        val bObj = gtBlocksJson.getJSONObject(bIdx)
                        val tb = bObj.getJSONArray("textBox")
                        val bl = bObj.getJSONArray("balloon")
                        GtBlock(
                            id = bObj.getString("id"),
                            text = bObj.getString("text"),
                            expectedPtBr = bObj.optString("expectedPtBr", ""),
                            type = bObj.getString("type"),
                            vertical = bObj.optBoolean("vertical", false),
                            readingOrder = bObj.getInt("readingOrder"),
                            textBox = floatArrayOf(
                                tb.getDouble(0).toFloat(),
                                tb.getDouble(1).toFloat(),
                                tb.getDouble(2).toFloat(),
                                tb.getDouble(3).toFloat(),
                            ),
                            balloon = floatArrayOf(
                                bl.getDouble(0).toFloat(),
                                bl.getDouble(1).toFloat(),
                                bl.getDouble(2).toFloat(),
                                bl.getDouble(3).toFloat(),
                            ),
                            panelId = bObj.optString("panelId", "").ifBlank { null },
                        )
                    }.sortedBy { it.readingOrder }

                    val ignoreRegionsJson = pObj.optJSONArray("ignoreRegions")
                    val ignoreRegions = if (ignoreRegionsJson != null) {
                        (0 until ignoreRegionsJson.length()).mapNotNull { rIdx ->
                            val rArr = ignoreRegionsJson.optJSONArray(rIdx) ?: return@mapNotNull null
                            if (rArr.length() < 4) return@mapNotNull null
                            floatArrayOf(
                                rArr.getDouble(0).toFloat(),
                                rArr.getDouble(1).toFloat(),
                                rArr.getDouble(2).toFloat(),
                                rArr.getDouble(3).toFloat(),
                            )
                        }
                    } else {
                        emptyList()
                    }

                    val engine = activeEngines[langEnum] ?: run {
                        if (activeEngines.size >= 1) {
                            val oldestKey = activeEngines.keys.first()
                            activeEngines.remove(oldestKey)?.let { old -> runCatching { old.release() } }
                        }
                        val created = when (engineType) {
                            OcrEngineType.PADDLE_OCR -> PaddleOcrEngine(context, langEnum)
                            OcrEngineType.AUTO_SMART -> SmartOcrEngine(context, langEnum)
                            else -> MlKitOcrEngine(context, langEnum)
                        }
                        coldInitCount++
                        activeEngines[langEnum] = created
                        created
                    }

                    val t0 = System.nanoTime()
                    val ocrResult: Result<OcrPage> = runCatching {
                        engine.recognize(
                            OcrImage(Uri.fromFile(imgFile)) {
                                imgFile.inputStream()
                            },
                        )
                    }
                    val wallMs = (System.nanoTime() - t0) / 1_000_000L

                    val pageOut = JSONObject()
                        .put("file", relFile)
                        .put("split", split)
                        .put("category", category)
                        .put("language", langCode)
                        .put("wallMs", wallMs)

                    ocrResult.onSuccess { ocrPage ->
                        val m = ocrPage.metrics
                        initTotalMs += m?.initializationTimeMs ?: 0L
                        val ocrMs = m?.ocrTimeMs ?: wallMs

                        val evalBitmap = runCatching { BitmapFactory.decodeFile(imgFile.absolutePath) }.getOrNull()
                        val eval = try {
                            evaluatePage(
                                langCode = langCode,
                                gtBlocks = gtBlocks,
                                predBlocks = ocrPage.blocks,
                                strictGrouper = engineType != OcrEngineType.ML_KIT,
                                bitmap = evalBitmap,
                                ignoreRegions = ignoreRegions,
                            )
                        } finally {
                            evalBitmap?.recycle()
                        }
                        records += PageRecord(
                            split = split,
                            language = langCode,
                            category = category,
                            wallMs = wallMs,
                            eval = eval,
                            vertical = gtBlocks.any { it.vertical },
                        )

                        pageOut
                            .put("status", "OK")
                            .put("initMs", m?.initializationTimeMs ?: 0L)
                            .put("ocrMs", ocrMs)
                            .put("detMs", m?.detectionTimeMs ?: JSONObject.NULL)
                            .put("recMs", m?.recognitionTimeMs ?: JSONObject.NULL)
                            .put("detectedBlocks", ocrPage.blocks.size)
                            .put("recognitionCer", eval.recognitionCer)
                            .put("exclusiveRecognitionCer", eval.exclusiveRecognitionCer)
                            .put("normalizedPunctCer", eval.normalizedPunctCer)
                            .put("dialogueExclusiveCer", eval.dialogueExclusiveCer ?: JSONObject.NULL)
                            .put("sfxExclusiveCer", eval.sfxExclusiveCer ?: JSONObject.NULL)
                            .put("labelExclusiveCer", eval.labelExclusiveCer ?: JSONObject.NULL)
                            .put("cer", eval.pageCerUnifiedOrder)
                            .put("pageCerNativeOrder", eval.pageCerNativeOrder)
                            .put("pageCerUnifiedOrder", eval.pageCerUnifiedOrder)
                            .put("wer", eval.wer ?: JSONObject.NULL)
                            .put("recognitionWer", eval.recognitionWer ?: JSONObject.NULL)
                            .put("precision", eval.precision)
                            .put("recall", eval.recall)
                            .put("f1", eval.f1)
                            .put("avgIoU", eval.avgIoU)
                            .put("groupedUnionIoU", eval.groupedUnionIoU)
                            .put("postGrouperIoU", eval.postGrouperIoU)
                            .put("balloonGroupingAccuracy", eval.balloonGroupingAccuracy)
                            .put("exact1to1Rate", eval.exact1to1Rate)
                            .put("overMergeRate", eval.overMergeRate)
                            .put("underMergeRate", eval.underMergeRate)
                            .put("crossPanelMergeCount", eval.crossPanelMergeCount)
                            .put("hallucinationFpCount", eval.hallucinationFpCount)
                            .put("hallucinationFpRate", eval.hallucinationFpRate)
                            .put("crossScriptFpCount", eval.crossScriptFpCount)
                            .put("crossScriptFpRate", eval.crossScriptFpRate)
                            .put("orderMatchNative", eval.orderMatchNative)
                            .put("orderMatchUnified", eval.orderMatchUnified)
                            .put("recognizedText", ocrPage.blocks.joinToString(" | ") { it.text })

                        if (shouldSaveOverlay(split, category, i, relFile)) {
                            renderDetectionOverlay(
                                srcFile = imgFile,
                                outFile = File(overlayDir, "${overlayPrefix}${engineType.name}_${imgFile.nameWithoutExtension}.png"),
                                gtBlocks = gtBlocks,
                                predBlocks = ocrPage.blocks,
                            )
                        }
                    }.onFailure { err ->
                        pageOut.put("status", "ERROR").put("error", "${err::class.simpleName}: ${err.message}")
                        logcat(LogPriority.ERROR, err) { "[NoxOcrBench] Failed $engineType on $relFile" }
                    }
                    perPage.put(pageOut)

                    if (i % 10 == 0) {
                        val snap = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
                        pssSamplesKb += snap.totalPss
                    }
                }
            } finally {
                activeEngines.values.forEach { runCatching { it.release() } }
            }

            val memInfoAfter = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
            val pssAfterKb = memInfoAfter.totalPss
            pssSamplesKb += pssAfterKb
            val pssAvgKb = if (pssSamplesKb.isNotEmpty()) pssSamplesKb.average() else pssAfterKb.toDouble()
            val pssPeakKb = pssSamplesKb.maxOrNull() ?: pssAfterKb

            val overallSummary = aggregateRecords(records)
            val coldInitPerLangMs = initTotalMs.toDouble() / coldInitCount.coerceAtLeast(1)
            val latencyAvgAll = overallSummary.optDouble("latencyAvgMs", 0.0)
            val chapter20pMs = coldInitPerLangMs + 20.0 * latencyAvgAll

            val bySplit = JSONObject()
            records.groupBy { it.split }.forEach { (k, v) -> bySplit.put(k, aggregateRecords(v)) }
            val byLanguage = JSONObject()
            records.groupBy { it.language }.forEach { (k, v) -> byLanguage.put(k, aggregateRecords(v)) }
            val byCategory = JSONObject()
            records.groupBy { it.category }.forEach { (k, v) -> byCategory.put(k, aggregateRecords(v)) }

            val summary = JSONObject()
                .put("engine", engineType.name)
                .put("corpusVersion", corpusVersion)
                .put("datasetType", datasetType)
                .put("pagesEvaluated", records.size)
                .put("avgRecognitionCer", overallSummary.getDouble("avgRecognitionCer"))
                .put("avgExclusiveRecognitionCer", overallSummary.getDouble("avgExclusiveRecognitionCer"))
                .put("avgNormalizedPunctCer", overallSummary.getDouble("avgNormalizedPunctCer"))
                .put("avgDialogueExclusiveCer", overallSummary.opt("avgDialogueExclusiveCer") ?: JSONObject.NULL)
                .put("avgSfxExclusiveCer", overallSummary.opt("avgSfxExclusiveCer") ?: JSONObject.NULL)
                .put("avgLabelExclusiveCer", overallSummary.opt("avgLabelExclusiveCer") ?: JSONObject.NULL)
                .put("avgCerNativeOrder", overallSummary.getDouble("avgCerNativeOrder"))
                .put("avgCer", overallSummary.getDouble("avgCerUnifiedOrder"))
                .put("avgCerUnifiedOrder", overallSummary.getDouble("avgCerUnifiedOrder"))
                .put("avgWer", overallSummary.opt("avgWer") ?: JSONObject.NULL)
                .put("avgF1", overallSummary.getDouble("avgF1"))
                .put("avgIoU", overallSummary.getDouble("avgIoU"))
                .put("avgGroupedUnionIoU", overallSummary.getDouble("avgGroupedUnionIoU"))
                .put("avgPostGrouperIoU", overallSummary.getDouble("avgPostGrouperIoU"))
                .put("avgBalloonGroupingAccuracy", overallSummary.getDouble("avgBalloonGroupingAccuracy"))
                .put("avgExact1to1Rate", overallSummary.getDouble("avgExact1to1Rate"))
                .put("avgOverMergeRate", overallSummary.getDouble("avgOverMergeRate"))
                .put("avgUnderMergeRate", overallSummary.getDouble("avgUnderMergeRate"))
                .put("totalCrossPanelMergeCount", overallSummary.getInt("totalCrossPanelMergeCount"))
                .put("totalHallucinationFpCount", overallSummary.getInt("totalHallucinationFpCount"))
                .put("avgHallucinationFpRate", overallSummary.getDouble("avgHallucinationFpRate"))
                .put("totalCrossScriptFpCount", overallSummary.getInt("totalCrossScriptFpCount"))
                .put("avgCrossScriptFpRate", overallSummary.getDouble("avgCrossScriptFpRate"))
                .put("avgOrderMatchNative", overallSummary.getDouble("avgOrderMatchNative"))
                .put("avgOrderMatchUnified", overallSummary.getDouble("avgOrderMatchUnified"))
                .put("avgVerticalCer", overallSummary.opt("avgVerticalCer") ?: JSONObject.NULL)
                .put("initTotalMs", initTotalMs)
                .put("coldInitPerLangMs", coldInitPerLangMs)
                .put("chapter20pMs", chapter20pMs)
                .put("latencyAvgMs", latencyAvgAll)
                .put("latencyP50Ms", overallSummary.getLong("latencyP50Ms"))
                .put("latencyP95Ms", overallSummary.getLong("latencyP95Ms"))
                .put("latencyP99Ms", overallSummary.getLong("latencyP99Ms"))
                .put("pssBeforeKb", pssBeforeKb)
                .put("pssAvgKb", pssAvgKb)
                .put("pssPeakKb", pssPeakKb)
                .put("pssAfterKb", pssAfterKb)
                .put("pssDeltaKb", pssAfterKb - pssBeforeKb)
                .put("bySplit", bySplit)
                .put("byLanguage", byLanguage)
                .put("byCategory", byCategory)
                .put("pages", perPage)
            engineResults.put(summary)
        }

        val finalReport = JSONObject()
            .put("timestamp", System.currentTimeMillis())
            .put("corpusDir", corpusDir.absolutePath)
            .put("corpusVersion", corpusVersion)
            .put("datasetType", datasetType)
            .put("totalManifestPages", pagesJson.length())
            .put("abi", android.os.Build.SUPPORTED_ABIS.joinToString(","))
            .put("deviceModel", android.os.Build.MODEL)
            .put("sdkInt", android.os.Build.VERSION.SDK_INT)
            .put("results", engineResults)

        val outFile = File(outDir, benchFileName)
        outFile.writeText(finalReport.toString(2))

        runCatching {
            val layoutDir = File(outDir, "layout").apply { mkdirs() }
            val auditJson = renderLayoutBeforeAfter(context, corpusDir, manifest, layoutDir, datasetType)
            File(outDir, layoutAuditFileName).writeText(auditJson.toString(2))
        }.onFailure { err ->
            logcat(LogPriority.WARN, err) { "[NoxOcrBench] Layout before/after audit failed" }
        }

        logcat(LogPriority.INFO) { "[NoxOcrBench] DONE wrote ${outFile.absolutePath}" }
        outFile
    }

    suspend fun runTranslationBenchmark(
        context: Context,
        benchJsonPath: String? = null,
        outDirPath: String? = null,
        strictOfflineOnly: Boolean = false,
    ): File? = withContext(Dispatchers.IO) {
        val extRoot = context.getExternalFilesDir(null)
        val benchFile = when {
            !benchJsonPath.isNullOrBlank() -> File(benchJsonPath)
            extRoot != null && File(extRoot, "translation-benchmark-ptbr.json").exists() ->
                File(extRoot, "translation-benchmark-ptbr.json")
            File(DEFAULT_TRANS_BENCH).exists() -> File(DEFAULT_TRANS_BENCH)
            else -> return@withContext null
        }
        if (!benchFile.exists()) return@withContext null

        val outDir = resolveOutDir(context, outDirPath)
        val raw = JSONObject(benchFile.readText())
        val items = raw.getJSONArray("items")
        val glossaryJson = raw.optJSONObject("glossary")
        val pref = Injekt.get<TranslationPreferences>()

        val savedEngine = pref.translationEngine().get()
        val savedFallback = pref.translationFallbackEngine().get()
        val savedStrict = pref.translationStrictOfflineMode().get()
        val savedTo = pref.translateToLanguage().get()
        val benchCtx = ComicTranslationContext(mangaTitle = "__nox_bench_ptbr__", chapterName = "b1")

        try {
            if (glossaryJson != null) {
                TranslationMemory.clear(benchCtx)
                glossaryJson.keys().forEach { src ->
                    val tgt = glossaryJson.getString(src)
                    TranslationMemory.remember(
                        context = benchCtx,
                        source = src,
                        target = tgt,
                        type = TranslationMemoryEntryType.NAME,
                        isProtected = true,
                    )
                }
            }

            // Verify strict offline blocks online engines & online fallbacks
            pref.translationStrictOfflineMode().set(true)
            pref.translationFallbackEngine().set(0)
            pref.translateToLanguage().set(TextTranslatorLanguage.PORTUGUESE.name)
            val strictBlockedGoogle = runCatching {
                TextTranslators.GOOGLE.build(pref, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE)
            }.isFailure

            // During online benchmark pass, ensure ML Kit offline translation packs (EN/JA/KO/ZH -> PT) are cached locally first
            if (!strictOfflineOnly) {
                val modelMgr = RemoteModelManager.getInstance()
                val dlCond = DownloadConditions.Builder().build()
                listOf(
                    TranslateLanguage.PORTUGUESE,
                    TranslateLanguage.ENGLISH,
                    TranslateLanguage.JAPANESE,
                    TranslateLanguage.KOREAN,
                    TranslateLanguage.CHINESE,
                ).forEach { tag ->
                    runCatching {
                        modelMgr.download(TranslateRemoteModel.Builder(tag).build(), dlCond).await()
                    }.onFailure { err ->
                        logcat(LogPriority.WARN, err) { "[NoxTransBench] Pre-download MLKit model $tag failed" }
                    }
                }
            }

            val enginesToEval = buildList {
                add(TextTranslators.MLKIT to true)
                if (!strictOfflineOnly) add(TextTranslators.GOOGLE to false)
            }

            val engineResults = JSONArray()
            for ((engineEnum, enforceOffline) in enginesToEval) {
                // Scope context per engine so TranslationCache never serves another engine's prior translations
                val engineBenchCtx = ComicTranslationContext(
                    mangaTitle = "__nox_bench_ptbr_${engineEnum.name}__",
                    chapterName = "b1",
                )
                if (glossaryJson != null) {
                    TranslationMemory.clear(engineBenchCtx)
                    glossaryJson.keys().forEach { src ->
                        TranslationMemory.remember(
                            context = engineBenchCtx,
                            source = src,
                            target = glossaryJson.getString(src),
                            type = TranslationMemoryEntryType.NAME,
                            isProtected = true,
                        )
                    }
                }
                pref.translationStrictOfflineMode().set(enforceOffline)
                pref.translationEngine().set(engineEnum.ordinal)

                val itemOutputs = JSONArray()
                val chrfs = mutableListOf<Double>()
                val lats = mutableListOf<Long>()
                var glossaryChecks = 0
                var glossaryHits = 0
                var ptEuLeaks = 0
                var failures = 0

                for (idx in 0 until items.length()) {
                    val item = items.getJSONObject(idx)
                    val id = item.getString("id")
                    val lang = item.getString("lang")
                    val category = item.getString("category")
                    val source = item.getString("source")
                    val ref = item.getString("ref")
                    val srcLangEnum = mapLang(lang)

                    val page = PageTranslation(
                        blocks = mutableListOf(
                            TranslationBlock(
                                text = source,
                                width = 200f,
                                height = 60f,
                                x = 10f,
                                y = 10f,
                                symHeight = 20f,
                                symWidth = 14f,
                                angle = 0f,
                            ),
                        ),
                        imgWidth = 800f,
                        imgHeight = 1200f,
                    )

                    val t0 = System.nanoTime()
                    val callRes = runCatching {
                        val translator = engineEnum.build(pref, srcLangEnum, TextTranslatorLanguage.PORTUGUESE)
                        translator.use {
                            it.translate(mutableMapOf("p0" to page), engineBenchCtx)
                        }
                    }
                    val wallMs = (System.nanoTime() - t0) / 1_000_000L

                    val outObj = JSONObject()
                        .put("id", id)
                        .put("lang", lang)
                        .put("category", category)
                        .put("source", source)
                        .put("ref", ref)
                        .put("wallMs", wallMs)

                    if (callRes.isSuccess) {
                        val rawTr = page.blocks.firstOrNull()?.translation.orEmpty()
                        val tr = postEditMachineTranslation(source, rawTr, TextTranslatorLanguage.PORTUGUESE)
                        val score = charNgramFScore(ref, tr, n = 4)
                        val hasPtEuLeak = hasPtEuLeakage(tr)
                        if (hasPtEuLeak) ptEuLeaks++
                        if (category == "glossary_name") {
                            glossaryChecks++
                            val expectedTerm = when {
                                source.contains("Shadow Monarch", ignoreCase = true) -> "Monarca das Sombras"
                                source.contains("五条悟") -> "Gojo Satoru"
                                source.contains("성진우") -> "Sung Jin-Woo"
                                else -> ""
                            }
                            if (expectedTerm.isNotEmpty() && tr.contains(expectedTerm, ignoreCase = true)) {
                                glossaryHits++
                            }
                        }
                        chrfs += score
                        lats += wallMs
                        outObj.put("status", "OK")
                            .put("translated", tr)
                            .put("chrf4", score)
                            .put("ptEuLeak", hasPtEuLeak)
                    } else {
                        failures++
                        val err = callRes.exceptionOrNull()
                        outObj.put("status", "ERROR")
                            .put("error", "${err?.javaClass?.simpleName}: ${err?.message}")
                    }
                    itemOutputs.put(outObj)
                }

                val sortedLats = lats.sorted()
                engineResults.put(
                    JSONObject()
                        .put("engine", engineEnum.name)
                        .put("strictOffline", enforceOffline)
                        .put("evaluatedCount", chrfs.size)
                        .put("failedCount", failures)
                        .put("avgChrf4", if (chrfs.isNotEmpty()) chrfs.average() else 0.0)
                        .put("glossaryHitRate", if (glossaryChecks > 0) glossaryHits.toDouble() / glossaryChecks else 1.0)
                        .put("ptEuLeakCount", ptEuLeaks)
                        .put("latencyAvgMs", if (lats.isNotEmpty()) lats.average() else 0.0)
                        .put("latencyP50Ms", sortedLats.getOrElse(sortedLats.size / 2) { 0L })
                        .put("latencyP95Ms", sortedLats.getOrElse(((sortedLats.size - 1) * 0.95).toInt()) { 0L })
                        .put("items", itemOutputs),
                )
            }

            val finalTransReport = JSONObject()
                .put("timestamp", System.currentTimeMillis())
                .put("strictOfflineBlockedGoogle", strictBlockedGoogle)
                .put("strictOfflineOnlyMode", strictOfflineOnly)
                .put("results", engineResults)
            val outFile = File(outDir, "translation_benchmark.json")
            outFile.writeText(finalTransReport.toString(2))
            logcat(LogPriority.INFO) { "[NoxTransBench] DONE wrote ${outFile.absolutePath}" }
            return@withContext outFile
        } finally {
            TranslationMemory.clear(benchCtx)
            pref.translationEngine().set(savedEngine)
            pref.translationFallbackEngine().set(savedFallback)
            pref.translationStrictOfflineMode().set(savedStrict)
            pref.translateToLanguage().set(savedTo)
        }
    }

    fun exportDiscordCoverSamples(outDirPath: String? = null, context: Context? = null): File {
        val outDir = if (!outDirPath.isNullOrBlank()) File(outDirPath) else if (context != null) resolveOutDir(context, null) else File(DEFAULT_OUT_DIR)
        val coverDir = File(outDir, "discord_covers").apply { mkdirs() }
        val aspectSpecs = listOf(
            Triple("2x3_portrait", 600, 900),
            Triple("1x1_square", 800, 800),
            Triple("16x9_landscape", 1280, 720),
            Triple("9x21_webtoon_tall", 450, 1050),
            Triple("3x4_classic", 600, 800),
            Triple("21x9_ultrawide", 1260, 540),
        )
        val report = JSONArray()
        for ((tag, w, h) in aspectSpecs) {
            val src = createDiagnosticCoverBitmap(w, h, tag)
            try {
                for (style in listOf(DiscordCoverBackdropStyle.AMBIENT_BLUR, DiscordCoverBackdropStyle.NEUTRAL_DARK)) {
                    val framed = DiscordCoverFraming.frameBitmapToSquare(
                        source = src,
                        targetSize = DiscordCoverFraming.TARGET_SIZE,
                        backdropStyle = style,
                    )
                    val outFile = File(coverDir, "${tag}_${style.name.lowercase()}.png")
                    FileOutputStream(outFile).use { framed.compress(Bitmap.CompressFormat.PNG, 92, it) }
                    val rect = DiscordCoverFraming.computeContainedRect(w, h, DiscordCoverFraming.TARGET_SIZE)
                    report.put(
                        JSONObject()
                            .put("aspect", tag)
                            .put("style", style.name)
                            .put("srcSize", "${w}x${h}")
                            .put("outSize", "${framed.width}x${framed.height}")
                            .put("containedWidth", rect.width)
                            .put("containedHeight", rect.height)
                            .put("srcAspectRatio", w.toFloat() / h.toFloat())
                            .put("outAspectRatio", rect.width.toFloat() / rect.height.coerceAtLeast(1).toFloat()),
                    )
                    framed.recycle()
                }
            } finally {
                src.recycle()
            }
        }
        val meta = File(coverDir, "discord_cover_audit.json")
        meta.writeText(report.toString(2))
        logcat(LogPriority.INFO) { "[NoxOcrBench] Exported ${report.length()} Discord cover samples to ${coverDir.absolutePath}" }
        return meta
    }

    private fun createDiagnosticCoverBitmap(width: Int, height: Int, label: String): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint().apply { color = Color.rgb(34, 48, 92); style = Paint.Style.FILL }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)

        val stripe = Paint().apply { color = Color.rgb(218, 72, 95); strokeWidth = 18f; isAntiAlias = true }
        canvas.drawLine(0f, 0f, width.toFloat(), height.toFloat(), stripe)
        canvas.drawLine(width.toFloat(), 0f, 0f, height.toFloat(), stripe)

        // Exact border markers inside outer edge to prove zero cropping
        val corner = Paint().apply { color = Color.rgb(255, 224, 90); style = Paint.Style.STROKE; strokeWidth = 10f }
        canvas.drawRect(6f, 6f, width - 6f, height - 6f, corner)

        // Perfect circle in center: any aspect distortion turns it into an oval
        val radius = min(width, height) * 0.24f
        val circlePaint = Paint().apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 12f; isAntiAlias = true }
        canvas.drawCircle(width * 0.5f, height * 0.5f, radius, circlePaint)

        val txt = Paint().apply {
            color = Color.WHITE
            textSize = (min(width, height) * 0.08f).coerceIn(18f, 44f)
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
        }
        canvas.drawText(label, width * 0.5f, height * 0.52f, txt)
        return bmp
    }

    private fun shouldSaveOverlay(split: String, category: String, idx: Int, relPath: String = ""): Boolean {
        if (relPath.contains("p014_") || relPath.contains("p024_") || relPath.contains("p025_")) return true
        if (split == "authentic_ccby" && idx % 16 == 0) return true
        if (split == "dev" && idx % 4 == 0) return true
        return category in setOf(
            "vertical_cjk",
            "narrow_balloons",
            "irregular_spiky_balloons",
            "tailed_balloons",
            "dark_balloons",
            "text_over_scenery",
            "onomatopoeia_sfx",
            "manga_bw_screentone",
        ) && idx % 6 == 0
    }

    private fun aggregateRecords(records: List<PageRecord>): JSONObject {
        val lats = records.map { it.wallMs }.sorted()
        val vertical = records.filter { it.vertical }
        val wers = records.mapNotNull { it.eval.wer }
        val dialogueCers = records.mapNotNull { it.eval.dialogueExclusiveCer }
        val sfxCers = records.mapNotNull { it.eval.sfxExclusiveCer }
        val labelCers = records.mapNotNull { it.eval.labelExclusiveCer }
        val p50 = lats.getOrElse(lats.size / 2) { 0L }
        val p95 = lats.getOrElse(((lats.size - 1) * 0.95).toInt()) { 0L }
        val p99 = lats.getOrElse(((lats.size - 1) * 0.99).toInt()) { 0L }
        return JSONObject()
            .put("count", records.size)
            .put("avgRecognitionCer", if (records.isNotEmpty()) records.map { it.eval.recognitionCer }.average() else 1.0)
            .put("avgExclusiveRecognitionCer", if (records.isNotEmpty()) records.map { it.eval.exclusiveRecognitionCer }.average() else 1.0)
            .put("avgNormalizedPunctCer", if (records.isNotEmpty()) records.map { it.eval.normalizedPunctCer }.average() else 1.0)
            .put("avgDialogueExclusiveCer", if (dialogueCers.isNotEmpty()) dialogueCers.average() else JSONObject.NULL)
            .put("avgSfxExclusiveCer", if (sfxCers.isNotEmpty()) sfxCers.average() else JSONObject.NULL)
            .put("avgLabelExclusiveCer", if (labelCers.isNotEmpty()) labelCers.average() else JSONObject.NULL)
            .put("avgCerNativeOrder", if (records.isNotEmpty()) records.map { it.eval.pageCerNativeOrder }.average() else 1.0)
            .put("avgCerUnifiedOrder", if (records.isNotEmpty()) records.map { it.eval.pageCerUnifiedOrder }.average() else 1.0)
            .put("avgWer", if (wers.isNotEmpty()) wers.average() else JSONObject.NULL)
            .put("avgF1", if (records.isNotEmpty()) records.map { it.eval.f1 }.average() else 0.0)
            .put("avgIoU", if (records.isNotEmpty()) records.map { it.eval.avgIoU }.average() else 0.0)
            .put("avgGroupedUnionIoU", if (records.isNotEmpty()) records.map { it.eval.groupedUnionIoU }.average() else 0.0)
            .put("avgPostGrouperIoU", if (records.isNotEmpty()) records.map { it.eval.postGrouperIoU }.average() else 0.0)
            .put("avgBalloonGroupingAccuracy", if (records.isNotEmpty()) records.map { it.eval.balloonGroupingAccuracy }.average() else 0.0)
            .put("avgExact1to1Rate", if (records.isNotEmpty()) records.map { it.eval.exact1to1Rate }.average() else 0.0)
            .put("avgOverMergeRate", if (records.isNotEmpty()) records.map { it.eval.overMergeRate }.average() else 0.0)
            .put("avgUnderMergeRate", if (records.isNotEmpty()) records.map { it.eval.underMergeRate }.average() else 0.0)
            .put("totalCrossPanelMergeCount", records.sumOf { it.eval.crossPanelMergeCount })
            .put("totalHallucinationFpCount", records.sumOf { it.eval.hallucinationFpCount })
            .put("avgHallucinationFpRate", if (records.isNotEmpty()) records.map { it.eval.hallucinationFpRate }.average() else 0.0)
            .put("totalCrossScriptFpCount", records.sumOf { it.eval.crossScriptFpCount })
            .put("avgCrossScriptFpRate", if (records.isNotEmpty()) records.map { it.eval.crossScriptFpRate }.average() else 0.0)
            .put("avgOrderMatchNative", if (records.isNotEmpty()) records.map { it.eval.orderMatchNative }.average() else 0.0)
            .put("avgOrderMatchUnified", if (records.isNotEmpty()) records.map { it.eval.orderMatchUnified }.average() else 0.0)
            .put(
                "avgVerticalCer",
                if (vertical.isNotEmpty()) vertical.map { it.eval.recognitionCer }.average() else JSONObject.NULL,
            )
            .put("latencyAvgMs", if (records.isNotEmpty()) records.map { it.wallMs }.average() else 0.0)
            .put("latencyP50Ms", p50)
            .put("latencyP95Ms", p95)
            .put("latencyP99Ms", p99)
    }

    private fun boxOverlapFraction(
        ax: Float,
        ay: Float,
        aw: Float,
        ah: Float,
        bx: Float,
        by: Float,
        bw: Float,
        bh: Float,
    ): Double {
        val ix1 = max(ax, bx)
        val iy1 = max(ay, by)
        val ix2 = min(ax + aw, bx + bw)
        val iy2 = min(ay + ah, by + bh)
        val inter = max(0f, ix2 - ix1) * max(0f, iy2 - iy1)
        val areaA = (aw * ah).coerceAtLeast(1f)
        return (inter / areaA).toDouble()
    }

    private fun isLatinCorpusLang(langCode: String): Boolean =
        langCode.startsWith("en") || langCode.startsWith("es") || langCode.startsWith("pt") || langCode.startsWith("fr")

    private fun isCrossScriptOrRepeatFp(text: String, langCode: String): Boolean {
        val stripped = text.trim()
        if (stripped.isEmpty()) return false
        var hasCjk = false
        var prevCp = -1
        var run = 0
        var i = 0
        while (i < stripped.length) {
            val cp = stripped.codePointAt(i)
            val charIsCjk = cp in 0x3040..0x30FF || cp in 0x4E00..0x9FFF || cp in 0xAC00..0xD7AF
            if (charIsCjk) {
                hasCjk = true
                if (cp == prevCp) {
                    run++
                    if (run >= 3) return true
                } else {
                    prevCp = cp
                    run = 1
                }
            } else if (!Character.isWhitespace(cp)) {
                prevCp = -1
                run = 0
            }
            i += Character.charCount(cp)
        }
        return isLatinCorpusLang(langCode) && hasCjk
    }

    private fun evaluatePage(
        langCode: String,
        gtBlocks: List<GtBlock>,
        predBlocks: List<OcrTextBlock>,
        strictGrouper: Boolean = true,
        bitmap: Bitmap? = null,
        ignoreRegions: List<FloatArray> = emptyList(),
    ): PageEval {
        val isIgnoredPred = BooleanArray(predBlocks.size) { pIdx ->
            val p = predBlocks[pIdx]
            val hitsGt = gtBlocks.any { gt ->
                intersects(gt.textBox[0], gt.textBox[1], gt.textBox[2], gt.textBox[3], p.x, p.y, p.width, p.height)
            }
            !hitsGt && ignoreRegions.any { ign ->
                boxOverlapFraction(p.x, p.y, p.width, p.height, ign[0], ign[1], ign[2], ign[3]) >= 0.45
            }
        }
        val activePreds = predBlocks.filterIndexed { idx, _ -> !isIgnoredPred[idx] }
        val unifiedPred = sortBlocksUnified(langCode, activePreds)

        val normGt = gtBlocks.joinToString(" ") { normalizeText(it.text) }
        val normPredNative = activePreds.joinToString(" ") { normalizeText(it.text) }
        val normPredUnified = unifiedPred.joinToString(" ") { normalizeText(it.text) }

        val pageCerNative = levenshteinRatio(normGt.replace(" ", ""), normPredNative.replace(" ", ""))
        val pageCerUnified = levenshteinRatio(normGt.replace(" ", ""), normPredUnified.replace(" ", ""))

        // Exclusive assignment: each non-ignored predicted box is assigned to the single highest-IoU GT block
        val assignedToGt = Array(gtBlocks.size) { mutableListOf<OcrTextBlock>() }
        for (p in activePreds) {
            var bestGtIdx = -1
            var bestScore = 0.0
            for (gIdx in gtBlocks.indices) {
                val gt = gtBlocks[gIdx]
                val tbIou = computeIoU(gt.textBox[0], gt.textBox[1], gt.textBox[2], gt.textBox[3], p.x, p.y, p.width, p.height)
                val blIou = computeIoU(gt.balloon[0], gt.balloon[1], gt.balloon[2], gt.balloon[3], p.x, p.y, p.width, p.height)
                val interTb = intersects(gt.textBox[0], gt.textBox[1], gt.textBox[2], gt.textBox[3], p.x, p.y, p.width, p.height)
                val interBl = intersects(gt.balloon[0], gt.balloon[1], gt.balloon[2], gt.balloon[3], p.x, p.y, p.width, p.height)
                val score = if (tbIou > 0.0) 10.0 + tbIou else if (interTb) 5.0 + blIou else if (interBl) blIou + 0.001 else 0.0
                if (score > bestScore) {
                    bestScore = score
                    bestGtIdx = gIdx
                }
            }
            if (bestGtIdx >= 0) assignedToGt[bestGtIdx] += p
        }

        val blockCers = mutableListOf<Double>()
        val exclBlockCers = mutableListOf<Double>()
        val normPunctCers = mutableListOf<Double>()
        val dialogueExclCers = mutableListOf<Double>()
        val sfxExclCers = mutableListOf<Double>()
        val labelExclCers = mutableListOf<Double>()
        val blockWers = mutableListOf<Double>()
        val blockIous = mutableListOf<Double>()
        val unionIous = mutableListOf<Double>()
        var matchedGt = 0
        val usedActivePred = BooleanArray(activePreds.size)

        for ((gIdx, gt) in gtBlocks.withIndex()) {
            val gx = gt.balloon[0]
            val gy = gt.balloon[1]
            val gw = gt.balloon[2]
            val gh = gt.balloon[3]
            val tx = gt.textBox[0]
            val ty = gt.textBox[1]
            val tw = gt.textBox[2]
            val th = gt.textBox[3]

            val overlapping = mutableListOf<OcrTextBlock>()
            var bestIou = 0.0
            for (pIdx in activePreds.indices) {
                val p = activePreds[pIdx]
                if (intersects(gx, gy, gw, gh, p.x, p.y, p.width, p.height) ||
                    intersects(tx, ty, tw, th, p.x, p.y, p.width, p.height)
                ) {
                    overlapping += p
                    usedActivePred[pIdx] = true
                    bestIou = max(bestIou, computeIoU(tx, ty, tw, th, p.x, p.y, p.width, p.height))
                }
            }
            if (overlapping.isNotEmpty()) {
                matchedGt++
            }
            blockIous += bestIou

            val uSrc = if (assignedToGt[gIdx].isNotEmpty()) assignedToGt[gIdx] else overlapping
            val unionIoU = if (uSrc.isNotEmpty()) {
                val ux0 = uSrc.minOf { it.x }
                val uy0 = uSrc.minOf { it.y }
                val ux1 = uSrc.maxOf { it.x + it.width }
                val uy1 = uSrc.maxOf { it.y + it.height }
                computeIoU(tx, ty, tw, th, ux0, uy0, ux1 - ux0, uy1 - uy0)
            } else {
                0.0
            }
            unionIous += unionIoU

            val localSorted = sortLocalFragmentBlocks(langCode, overlapping)
            val gtNorm = normalizeText(gt.text)
            val predNorm = normalizeText(localSorted.joinToString(" ") { it.text })
            blockCers += levenshteinRatio(gtNorm.replace(" ", ""), predNorm.replace(" ", ""))

            val exclSorted = sortLocalFragmentBlocks(langCode, uSrc)
            val exclPredNorm = normalizeText(exclSorted.joinToString(" ") { it.text })
            val exclCer = levenshteinRatio(gtNorm.replace(" ", ""), exclPredNorm.replace(" ", ""))
            exclBlockCers += exclCer
            when (gt.type.uppercase()) {
                "SFX" -> sfxExclCers += exclCer
                "LABEL" -> labelExclCers += exclCer
                else -> dialogueExclCers += exclCer
            }
            normPunctCers += levenshteinRatio(
                normalizePunctuation(gtNorm).replace(" ", ""),
                normalizePunctuation(exclPredNorm).replace(" ", ""),
            )
            if (supportsWer(langCode)) {
                val gWords = gtNorm.split(Regex("\\s+")).filter { it.isNotEmpty() }
                val pWords = exclPredNorm.split(Regex("\\s+")).filter { it.isNotEmpty() }
                blockWers += wordErrorRate(gWords, pWords)
            }
        }

        var hallucinationFpCount = 0
        var crossScriptFpCount = 0
        for (pIdx in activePreds.indices) {
            val p = activePreds[pIdx]
            if (!usedActivePred[pIdx]) {
                hallucinationFpCount++
            }
            if (isCrossScriptOrRepeatFp(p.text, langCode)) {
                crossScriptFpCount++
            }
        }
        val activePredDenom = activePreds.size.coerceAtLeast(1).toDouble()
        val hallucinationFpRate = if (activePreds.isEmpty()) 0.0 else hallucinationFpCount / activePredDenom
        val crossScriptFpRate = if (activePreds.isEmpty()) 0.0 else crossScriptFpCount / activePredDenom

        // Measure post-grouper balloon consolidation accuracy & IoU using production SpeechBubbleAnalyzer + PanelBarrierDetector
        val grouperInput = activePreds.map {
            TranslationBlock(
                text = it.text,
                width = it.width,
                height = it.height,
                symWidth = it.symbolWidth,
                symHeight = it.symbolHeight,
                angle = it.angle,
                x = it.x,
                y = it.y,
            ).withReliableSourceMetrics()
        }
        val analyzer = bitmap?.let { bmp ->
            val rawRegions = grouperInput.map { TranslationRegion(it.x, it.y, it.width, it.height) }
            SpeechBubbleAnalyzer(bmp, bmp.width, bmp.height, rawRegions)
        }
        if (analyzer != null) {
            grouperInput.forEach { b ->
                val a = analyzer.analyze(b)
                b.cleanupRegion = a.cleanupRegion
                b.layoutRegion = a.layoutRegion
                b.backgroundColor = a.backgroundColor
                b.foregroundColor = a.foregroundColor
                b.balloonDetected = a.balloonDetected
                b.regionType = a.regionType
                b.contourLeftFractions = a.contourLeftFractions
                b.contourRightFractions = a.contourRightFractions
            }
        }
        val barrierDetector = bitmap?.let { PanelBarrierDetector(it, it.width, it.height) }
        val readingOrderMode = if (langCode.startsWith("ja") || langCode.startsWith("zh")) 1 else 0
        val groupedBlocks = TranslationBlockGrouper.group(
            blocks = grouperInput,
            strict = strictGrouper,
            readingOrderMode = readingOrderMode,
            panelBarrier = barrierDetector?.let { it::hasBarrierBetween },
        )
        if (analyzer != null) {
            groupedBlocks.forEach { b ->
                val a = analyzer.analyze(b)
                b.cleanupRegion = a.cleanupRegion
                b.layoutRegion = a.layoutRegion
                b.backgroundColor = a.backgroundColor
                b.foregroundColor = a.foregroundColor
                b.balloonDetected = a.balloonDetected
                b.regionType = a.regionType
                b.contourLeftFractions = a.contourLeftFractions
                b.contourRightFractions = a.contourRightFractions
            }
        }

        val postGrouperIous = mutableListOf<Double>()
        val groupToGt = Array(groupedBlocks.size) { mutableListOf<Int>() }
        val gtToGroups = Array(gtBlocks.size) { mutableListOf<Int>() }
        for (gIdx in gtBlocks.indices) {
            val gt = gtBlocks[gIdx]
            val tx = gt.textBox[0]
            val ty = gt.textBox[1]
            val tw = gt.textBox[2]
            val th = gt.textBox[3]
            var bestGrpIou = 0.0
            for (gbIdx in groupedBlocks.indices) {
                val gb = groupedBlocks[gbIdx]
                if (intersects(tx, ty, tw, th, gb.x, gb.y, gb.width, gb.height)) {
                    val overlapArea = max(0f, min(tx + tw, gb.x + gb.width) - max(tx, gb.x)) *
                        max(0f, min(ty + th, gb.y + gb.height) - max(ty, gb.y))
                    val gtArea = (tw * th).coerceAtLeast(1f)
                    val gbArea = (gb.width * gb.height).coerceAtLeast(1f)
                    if (overlapArea / min(gtArea, gbArea) >= 0.08f) {
                        gtToGroups[gIdx] += gbIdx
                        groupToGt[gbIdx] += gIdx
                    }
                    bestGrpIou = max(bestGrpIou, computeIoU(tx, ty, tw, th, gb.x, gb.y, gb.width, gb.height))
                }
            }
            postGrouperIous += bestGrpIou
        }

        var exact1to1Count = 0
        var overMergeCount = 0
        var underMergeCount = 0
        for (gIdx in gtBlocks.indices) {
            val hits = gtToGroups[gIdx]
            when {
                hits.size > 1 -> underMergeCount++
                hits.size == 1 -> {
                    val coveredGts = groupToGt[hits[0]]
                    if (coveredGts.size == 1) exact1to1Count++ else overMergeCount++
                }
            }
        }
        var crossPanelMergeCount = 0
        for (gbIdx in groupedBlocks.indices) {
            val covered = groupToGt[gbIdx]
            if (covered.size >= 2) {
                var detectedCrossPanel = false
                for (a in 0 until covered.size) {
                    for (b in a + 1 until covered.size) {
                        val g1 = gtBlocks[covered[a]]
                        val g2 = gtBlocks[covered[b]]
                        val diffPanelId = !g1.panelId.isNullOrBlank() && !g2.panelId.isNullOrBlank() && g1.panelId != g2.panelId
                        val diffBarrier = barrierDetector?.hasBarrierBetween(
                            TranslationBlock(text = g1.text, width = g1.textBox[2], height = g1.textBox[3], symWidth = 16f, symHeight = 16f, angle = 0f, x = g1.textBox[0], y = g1.textBox[1]),
                            TranslationBlock(text = g2.text, width = g2.textBox[2], height = g2.textBox[3], symWidth = 16f, symHeight = 16f, angle = 0f, x = g2.textBox[0], y = g2.textBox[1]),
                        ) == true
                        if (diffPanelId || diffBarrier) {
                            detectedCrossPanel = true
                            break
                        }
                    }
                    if (detectedCrossPanel) break
                }
                if (detectedCrossPanel) crossPanelMergeCount++
            }
        }

        val recognitionCer = if (blockCers.isNotEmpty()) blockCers.average() else 1.0
        val exclusiveCer = if (exclBlockCers.isNotEmpty()) exclBlockCers.average() else 1.0
        val normalizedPunctCer = if (normPunctCers.isNotEmpty()) normPunctCers.average() else 1.0
        val recognitionWer = if (blockWers.isNotEmpty()) blockWers.average() else null
        val pageWer = if (supportsWer(langCode)) {
            val gw = normGt.split(Regex("\\s+")).filter { it.isNotEmpty() }
            val pw = normPredUnified.split(Regex("\\s+")).filter { it.isNotEmpty() }
            wordErrorRate(gw, pw)
        } else {
            null
        }

        val matchedPred = usedActivePred.count { it }
        val recall = if (gtBlocks.isNotEmpty()) matchedGt.toDouble() / gtBlocks.size else 1.0
        val precision = if (activePreds.isNotEmpty()) matchedPred.toDouble() / activePreds.size else 0.0
        val f1 = if (precision + recall > 0.0) 2.0 * precision * recall / (precision + recall) else 0.0
        val avgIoU = if (blockIous.isNotEmpty()) blockIous.average() else 0.0
        val groupedUnionIoU = if (unionIous.isNotEmpty()) unionIous.average() else 0.0
        val postGrouperIoU = if (postGrouperIous.isNotEmpty()) postGrouperIous.average() else 0.0
        val gtDenom = gtBlocks.size.coerceAtLeast(1).toDouble()
        val exact1to1Rate = if (gtBlocks.isNotEmpty()) exact1to1Count / gtDenom else 1.0
        val overMergeRate = if (gtBlocks.isNotEmpty()) overMergeCount / gtDenom else 0.0
        val underMergeRate = if (gtBlocks.isNotEmpty()) underMergeCount / gtDenom else 0.0

        val orderNative = computeOrderConcordance(gtBlocks, activePreds, recall)
        val orderUnified = computeOrderConcordance(gtBlocks, unifiedPred, recall)

        return PageEval(
            recognitionCer = recognitionCer,
            exclusiveRecognitionCer = exclusiveCer,
            normalizedPunctCer = normalizedPunctCer,
            dialogueExclusiveCer = if (dialogueExclCers.isNotEmpty()) dialogueExclCers.average() else null,
            sfxExclusiveCer = if (sfxExclCers.isNotEmpty()) sfxExclCers.average() else null,
            labelExclusiveCer = if (labelExclCers.isNotEmpty()) labelExclCers.average() else null,
            pageCerNativeOrder = pageCerNative,
            pageCerUnifiedOrder = pageCerUnified,
            wer = pageWer,
            recognitionWer = recognitionWer,
            precision = precision,
            recall = recall,
            f1 = f1,
            avgIoU = avgIoU,
            groupedUnionIoU = groupedUnionIoU,
            postGrouperIoU = postGrouperIoU,
            balloonGroupingAccuracy = exact1to1Rate,
            exact1to1Rate = exact1to1Rate,
            overMergeRate = overMergeRate,
            underMergeRate = underMergeRate,
            crossPanelMergeCount = crossPanelMergeCount,
            hallucinationFpCount = hallucinationFpCount,
            hallucinationFpRate = hallucinationFpRate,
            crossScriptFpCount = crossScriptFpCount,
            crossScriptFpRate = crossScriptFpRate,
            orderMatchNative = orderNative,
            orderMatchUnified = orderUnified,
        )
    }

    private fun computeOrderConcordance(
        gtBlocks: List<GtBlock>,
        orderedPred: List<OcrTextBlock>,
        fallbackScore: Double,
    ): Double {
        val orderPairs = mutableListOf<Pair<Int, Int>>()
        for (gt in gtBlocks) {
            val idx = orderedPred.indexOfFirst { p ->
                intersects(gt.balloon[0], gt.balloon[1], gt.balloon[2], gt.balloon[3], p.x, p.y, p.width, p.height) ||
                    intersects(gt.textBox[0], gt.textBox[1], gt.textBox[2], gt.textBox[3], p.x, p.y, p.width, p.height)
            }
            if (idx >= 0) orderPairs += gt.readingOrder to idx
        }
        return if (orderPairs.size >= 2) {
            var concordant = 0
            var total = 0
            for (a in orderPairs.indices) {
                for (b in a + 1 until orderPairs.size) {
                    total++
                    if (orderPairs[a].second <= orderPairs[b].second) concordant++
                }
            }
            concordant.toDouble() / total
        } else {
            fallbackScore
        }
    }

    private fun sortBlocksUnified(langCode: String, blocks: List<OcrTextBlock>): List<OcrTextBlock> {
        if (blocks.size <= 1) return blocks
        val isRtlManga = langCode.startsWith("ja") || langCode.startsWith("zh")
        // First cluster line fragments belonging to the same balloon/paragraph so left/right balloons aren't interleaved
        val n = blocks.size
        val parent = IntArray(n) { it }
        fun find(x: Int): Int {
            var p = x
            while (parent[p] != p) p = parent[p]
            var c = x
            while (c != p) { val nxt = parent[c]; parent[c] = p; c = nxt }
            return p
        }
        fun union(a: Int, b: Int) {
            val ra = find(a)
            val rb = find(b)
            if (ra != rb) parent[rb] = ra
        }
        for (i in 0 until n) {
            val a = blocks[i]
            val aCx = a.x + a.width * 0.5f
            val hPad = max(a.height, a.symbolHeight) * 1.15f
            for (j in i + 1 until n) {
                val b = blocks[j]
                val horizOverlap = min(a.x + a.width, b.x + b.width) - max(a.x, b.x)
                val closeX = horizOverlap > -max(a.symbolWidth, 16f) * 1.5f ||
                    abs(aCx - (b.x + b.width * 0.5f)) < max(a.width, b.width) * 0.65f
                val vertGap = max(0f, max(a.y, b.y) - min(a.y + a.height, b.y + b.height))
                if (closeX && vertGap <= max(hPad, b.height * 1.15f)) {
                    union(i, j)
                }
            }
        }
        val clusters = blocks.indices.groupBy { find(it) }.values.map { idxs ->
            val items = idxs.map { blocks[it] }
            val minX = items.minOf { it.x }
            val minY = items.minOf { it.y }
            val maxX = items.maxOf { it.x + it.width }
            val maxY = items.maxOf { it.y + it.height }
            val sortedInner = sortLocalFragmentBlocks(langCode, items)
            Triple(minY, if (isRtlManga) -maxX else minX, sortedInner)
        }
        val rowBandPx = 90f
        return clusters.sortedWith { a, b ->
            val aRow = (a.first / rowBandPx).toInt()
            val bRow = (b.first / rowBandPx).toInt()
            if (aRow != bRow) aRow.compareTo(bRow) else a.second.compareTo(b.second)
        }.flatMap { it.third }
    }

    private fun sortLocalFragmentBlocks(langCode: String, blocks: List<OcrTextBlock>): List<OcrTextBlock> {
        if (blocks.size <= 1) return blocks
        val verticalMajority = blocks.count { it.height > it.width * 1.4f } > blocks.size / 2
        return if (verticalMajority && (langCode.startsWith("ja") || langCode.startsWith("zh"))) {
            blocks.sortedWith(compareByDescending<OcrTextBlock> { it.x }.thenBy { it.y })
        } else {
            blocks.sortedWith(compareBy<OcrTextBlock> { (it.y / 24f).toInt() }.thenBy { it.x })
        }
    }

    private fun normalizePunctuation(s: String): String = s
        .replace('！', '!')
        .replace('？', '?')
        .replace('，', ',')
        .replace('。', '.')
        .replace('：', ':')
        .replace('；', ';')
        .replace('…', '.')
        .replace("...", ".")

    private fun computeIoU(ax: Float, ay: Float, aw: Float, ah: Float, bx: Float, by: Float, bw: Float, bh: Float): Double {
        val ix1 = max(ax, bx)
        val iy1 = max(ay, by)
        val ix2 = min(ax + aw, bx + bw)
        val iy2 = min(ay + ah, by + bh)
        val inter = max(0f, ix2 - ix1) * max(0f, iy2 - iy1)
        if (inter <= 0f) return 0.0
        val union = max(1f, aw * ah + bw * bh - inter)
        return (inter / union).toDouble()
    }

    private fun intersects(ax: Float, ay: Float, aw: Float, ah: Float, bx: Float, by: Float, bw: Float, bh: Float): Boolean {
        return ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by
    }

    private fun normalizeText(s: String): String =
        s.lowercase().replace(Regex("\\s+"), " ").trim()

    private fun levenshteinRatio(a: String, b: String): Double {
        if (a.isEmpty()) return if (b.isEmpty()) 0.0 else 1.0
        val dist = levenshtein(a.toList(), b.toList())
        return dist.toDouble() / max(1, a.length)
    }

    private fun wordErrorRate(a: List<String>, b: List<String>): Double {
        if (a.isEmpty()) return if (b.isEmpty()) 0.0 else 1.0
        return levenshtein(a, b).toDouble() / max(1, a.size)
    }

    private fun <T> levenshtein(a: List<T>, b: List<T>): Int {
        var prev = IntArray(b.size + 1) { it }
        var curr = IntArray(b.size + 1)
        for (i in 1..a.size) {
            curr[0] = i
            for (j in 1..b.size) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.size]
    }

    private fun charNgramFScore(ref: String, hyp: String, n: Int = 4): Double {
        val r = ref.lowercase().replace(Regex("\\s+"), " ").trim()
        val h = hyp.lowercase().replace(Regex("\\s+"), " ").trim()
        if (r.isEmpty() || h.isEmpty()) return 0.0
        fun ngrams(s: String): Map<String, Int> {
            val map = HashMap<String, Int>()
            val effN = min(n, s.length).coerceAtLeast(1)
            for (i in 0..(s.length - effN)) {
                val g = s.substring(i, i + effN)
                map[g] = (map[g] ?: 0) + 1
            }
            return map
        }
        val rMap = ngrams(r)
        val hMap = ngrams(h)
        var overlap = 0
        for ((k, rc) in rMap) {
            overlap += min(rc, hMap[k] ?: 0)
        }
        val rTotal = rMap.values.sum().coerceAtLeast(1)
        val hTotal = hMap.values.sum().coerceAtLeast(1)
        val p = overlap.toDouble() / hTotal
        val rec = overlap.toDouble() / rTotal
        return if (p + rec > 0.0) (2.0 * p * rec) / (p + rec) else 0.0
    }

    private fun hasPtEuLeakage(text: String): Boolean {
        val patterns = listOf(
            Regex("""\b(?:estou|estás|está|estamos|estão)\s+a\s+\p{L}+[aei]r\b""", RegexOption.IGNORE_CASE),
            Regex("""\b(?:ecrã|ficheiro|autocarro|telemóvel|comboio|casa de banho|foste tu que|pequeno-almoço)\b""", RegexOption.IGNORE_CASE),
        )
        return patterns.any { it.containsMatchIn(text) }
    }

    private fun renderDetectionOverlay(
        srcFile: File,
        outFile: File,
        gtBlocks: List<GtBlock>,
        predBlocks: List<OcrTextBlock>,
    ) {
        val orig = BitmapFactory.decodeFile(srcFile.absolutePath) ?: return
        try {
            val out = orig.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(out)
            val gtPaint = Paint().apply {
                color = Color.argb(220, 40, 220, 110)
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            val predPaint = Paint().apply {
                color = Color.argb(230, 0, 210, 255)
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            val textPaint = Paint().apply {
                color = Color.rgb(180, 30, 240)
                textSize = 18f
                isAntiAlias = true
            }
            for (gt in gtBlocks) {
                canvas.drawRect(
                    gt.textBox[0],
                    gt.textBox[1],
                    gt.textBox[0] + gt.textBox[2],
                    gt.textBox[1] + gt.textBox[3],
                    gtPaint,
                )
            }
            for (p in predBlocks) {
                canvas.drawRect(p.x, p.y, p.x + p.width, p.y + p.height, predPaint)
                canvas.drawText(p.text.take(24), p.x, max(20f, p.y - 4f), textPaint)
            }
            FileOutputStream(outFile).use { fos ->
                out.compress(Bitmap.CompressFormat.PNG, 90, fos)
            }
            out.recycle()
        } finally {
            orig.recycle()
        }
    }

    private suspend fun renderLayoutBeforeAfter(
        context: Context,
        corpusDir: File,
        manifest: JSONObject,
        layoutDir: File,
        datasetType: String = "synthetic",
    ): JSONObject {
        val isAuthentic = datasetType.startsWith("authentic")
        val targetCategories = listOf(
            "narrow_balloons",
            "tailed_balloons",
            "irregular_spiky_balloons",
            "dark_balloons",
            "text_over_scenery",
            "onomatopoeia_sfx",
            "manga_bw_screentone",
            "manhwa_color",
        )
        val pagesJson = manifest.getJSONArray("pages")
        val selectedPages = mutableListOf<JSONObject>()
        if (isAuthentic) {
            val prioritySubstrings = listOf(
                "roc_mod_hualien_01",
                "Amazing-Man_Comics_5_page_05",
                "pc_en_E01P01",
                "blackjack",
                "Gusundol_Love",
                "yangming_guwu",
            )
            val addedFiles = hashSetOf<String>()
            for (needle in prioritySubstrings) {
                for (i in 0 until pagesJson.length()) {
                    val pObj = pagesJson.getJSONObject(i)
                    val file = pObj.optString("file", "")
                    if (file.contains(needle) && addedFiles.add(file)) {
                        selectedPages += pObj
                        break
                    }
                }
            }
            val seenLangs = selectedPages.map { it.getString("language") }.toHashSet()
            for (i in 0 until pagesJson.length()) {
                val pObj = pagesJson.getJSONObject(i)
                val lang = pObj.getString("language")
                val file = pObj.optString("file", "")
                if (seenLangs.add(lang) && addedFiles.add(file)) {
                    selectedPages += pObj
                }
            }
        } else {
            val seenCats = hashSetOf<String>()
            for (i in 0 until pagesJson.length()) {
                val pObj = pagesJson.getJSONObject(i)
                val file = pObj.optString("file", "")
                if (file.contains("p014_") || file.contains("p024_") || file.contains("p025_")) {
                    selectedPages += pObj
                    seenCats += pObj.getString("category")
                }
            }
            for (i in 0 until pagesJson.length()) {
                val pObj = pagesJson.getJSONObject(i)
                val cat = pObj.getString("category")
                if (cat in targetCategories && seenCats.add(cat)) {
                    selectedPages += pObj
                }
            }
        }

        val auditPages = JSONArray()
        var totalBlocks = 0
        var totalOverflow = 0
        var totalRenderedGlyphOverflow = 0
        var belowLegibilityFloorBlocks = 0
        var labelPreservedOriginalBlocks = 0
        var emptyCleanedBubbleCount = 0
        var minFontSizePxUsed = Float.MAX_VALUE
        var maxGlyphOutsideRatio = 0.0
        var totalInpainted = 0
        val residualRatios = mutableListOf<Double>()
        val flatBalloonResidualRatios = mutableListOf<Double>()
        val complexSurfaceResidualRatios = mutableListOf<Double>()
        val outsideExactDiffRatios = mutableListOf<Double>()
        val outsideVisibleArtDiffRatios = mutableListOf<Double>()
        val outsideAntialiasDiffRatios = mutableListOf<Double>()

        for (pObj in selectedPages) {
            val relPath = pObj.getString("file")
            val langCode = pObj.getString("language")
            val category = pObj.getString("category")
            val imgFile = File(corpusDir, relPath)
            if (!imgFile.exists()) continue
            val bitmap = BitmapFactory.decodeFile(imgFile.absolutePath) ?: continue
            val engine = SmartOcrEngine(context, mapLang(langCode))
            try {
                val ocrPage = engine.recognize(OcrImage(Uri.fromFile(imgFile)) { imgFile.inputStream() })
                val gtArr = pObj.getJSONArray("blocks")
                val gtEntries = (0 until gtArr.length()).map { idx ->
                    val bObj = gtArr.getJSONObject(idx)
                    val tb = bObj.getJSONArray("textBox")
                    val bl = bObj.getJSONArray("balloon")
                    GtBlock(
                        id = bObj.optString("id", "b$idx"),
                        text = bObj.optString("text", ""),
                        expectedPtBr = bObj.optString("expectedPtBr", ""),
                        type = bObj.optString("type", "DIALOGUE"),
                        vertical = bObj.optBoolean("vertical", false),
                        readingOrder = bObj.optInt("readingOrder", idx + 1),
                        textBox = floatArrayOf(tb.getDouble(0).toFloat(), tb.getDouble(1).toFloat(), tb.getDouble(2).toFloat(), tb.getDouble(3).toFloat()),
                        balloon = floatArrayOf(bl.getDouble(0).toFloat(), bl.getDouble(1).toFloat(), bl.getDouble(2).toFloat(), bl.getDouble(3).toFloat()),
                        panelId = bObj.optString("panelId", "").ifBlank { null },
                    )
                }

                val rawRegions = ocrPage.blocks.map { TranslationRegion(it.x, it.y, it.width, it.height) }
                val analyzer = SpeechBubbleAnalyzer(bitmap, bitmap.width, bitmap.height, rawRegions)
                val initialBlocks = ocrPage.blocks.map {
                    TranslationBlock(
                        text = it.text,
                        width = it.width,
                        height = it.height,
                        symWidth = it.symbolWidth,
                        symHeight = it.symbolHeight,
                        angle = it.angle,
                        x = it.x,
                        y = it.y,
                    ).withReliableSourceMetrics()
                }.onEach { b ->
                    val a = analyzer.analyze(b)
                    b.cleanupRegion = a.cleanupRegion
                    b.layoutRegion = a.layoutRegion
                    b.backgroundColor = a.backgroundColor
                    b.foregroundColor = a.foregroundColor
                    b.balloonDetected = a.balloonDetected
                    b.regionType = a.regionType
                    b.contourLeftFractions = a.contourLeftFractions
                    b.contourRightFractions = a.contourRightFractions
                }
                val barrierDetector = PanelBarrierDetector(bitmap, bitmap.width, bitmap.height)
                val readingOrderMode = if (langCode.startsWith("ja") || langCode.startsWith("zh")) 1 else 0
                val grouped = TranslationBlockGrouper.group(
                    blocks = initialBlocks,
                    strict = true,
                    readingOrderMode = readingOrderMode,
                    panelBarrier = barrierDetector::hasBarrierBetween,
                )
                grouped.forEachIndexed { idx, b ->
                    val a = analyzer.analyze(b)
                    b.cleanupRegion = a.cleanupRegion
                    b.layoutRegion = a.layoutRegion
                    b.backgroundColor = a.backgroundColor
                    b.foregroundColor = a.foregroundColor
                    b.balloonDetected = a.balloonDetected
                    b.regionType = a.regionType
                    b.contourLeftFractions = a.contourLeftFractions
                    b.contourRightFractions = a.contourRightFractions
                    val matchedGt = gtEntries.maxByOrNull { gt ->
                        computeIoU(gt.textBox[0], gt.textBox[1], gt.textBox[2], gt.textBox[3], b.x, b.y, b.width, b.height)
                    }?.takeIf { gt ->
                        intersects(gt.balloon[0], gt.balloon[1], gt.balloon[2], gt.balloon[3], b.x, b.y, b.width, b.height)
                    }
                    val base = matchedGt?.expectedPtBr?.takeIf { it.isNotBlank() }
                        ?: gtEntries.getOrNull(idx)?.expectedPtBr?.takeIf { it.isNotBlank() }
                        ?: "TRADUÇÃO ADAPTADA AO CONTORNO DO BALÃO."
                    b.translation = if (category == "narrow_balloons" && idx == 0) {
                        "$base MESMO EM ESPAÇO ESTREITO E CURVO COM QUEBRAS NATURAIS."
                    } else {
                        base
                    }
                }

                // Decide which small non-balloon labels/SFX remain untouched on original artwork
                val preservedBlocks = HashSet<TranslationBlock>()
                val shapedByBlock = HashMap<TranslationBlock, BalloonTextShaper.ShapedResult>()
                val measurePaint = Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER }
                fun solveLayoutBlock(b: TranslationBlock, layout: TranslationRegion, contourLeft: List<Float>, contourRight: List<Float>): BalloonTextShaper.ShapedResult {
                    val isSfx = b.regionType == TranslationBlock.REGION_TYPE_SFX
                    val isLabel = b.regionType == TranslationBlock.REGION_TYPE_LABEL
                    measurePaint.typeface = when (b.regionType) {
                        TranslationBlock.REGION_TYPE_SFX, TranslationBlock.REGION_TYPE_SHOUT -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        TranslationBlock.REGION_TYPE_THOUGHT -> Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
                        else -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    }
                    fun paintLineHeight(fontPx: Float, nominalLh: Float): Float {
                        measurePaint.textSize = fontPx
                        val fm = measurePaint.fontMetrics
                        return max(nominalLh, fm.descent - fm.ascent)
                    }
                    var shaped = BalloonTextShaper.solve(
                        text = b.translation,
                        boxWidthPx = layout.width,
                        boxHeightPx = layout.height,
                        contourLeftFractions = contourLeft,
                        contourRightFractions = contourRight,
                        minFontSizePx = if (isSfx) 12f else 11f,
                        maxFontSizePx = if (isSfx) (b.symHeight * 1.45f).coerceIn(16f, 44f) else (b.symHeight * 1.35f).coerceIn(14f, 34f),
                        lineHeightMultiplier = 1.12f,
                        horizontalPaddingPx = (layout.width * 0.06f).coerceAtLeast(5f),
                        measureLineHeight = ::paintLineHeight,
                    ) { sample, fPx ->
                        measurePaint.textSize = fPx
                        measurePaint.measureText(sample)
                    }
                    if ((!shaped.fitsInside || shaped.overflowRequiresInspector) && !isLabel) {
                        shaped = BalloonTextShaper.solve(
                            text = b.translation,
                            boxWidthPx = layout.width,
                            boxHeightPx = layout.height,
                            contourLeftFractions = contourLeft,
                            contourRightFractions = contourRight,
                            minFontSizePx = 8f,
                            maxFontSizePx = (b.symHeight * 1.35f).coerceIn(12f, 34f),
                            lineHeightMultiplier = 1.12f,
                            horizontalPaddingPx = (layout.width * 0.05f).coerceAtLeast(4f),
                            measureLineHeight = ::paintLineHeight,
                        ) { sample, fPx ->
                            measurePaint.textSize = fPx
                            measurePaint.measureText(sample)
                        }
                    }
                    return shaped
                }

                for (b in grouped) {
                    val isSfx = b.regionType == TranslationBlock.REGION_TYPE_SFX
                    val isLabel = b.regionType == TranslationBlock.REGION_TYPE_LABEL
                    val willInpaintFloating = !b.balloonDetected || b.backgroundColor == null || isSfx
                    val layout = if (isLabel || (willInpaintFloating && !b.balloonDetected)) {
                        b.cleanupRegion ?: b.sourceRegion()
                    } else {
                        b.layoutRegion ?: b.defaultLayoutRegion(bitmap.width.toFloat(), bitmap.height.toFloat())
                    }
                    val useContour = !willInpaintFloating || (b.balloonDetected && b.contourLeftFractions.size >= 3 && !isSfx)
                    val shaped = solveLayoutBlock(
                        b = b,
                        layout = layout,
                        contourLeft = if (useContour && !isLabel) b.contourLeftFractions else emptyList(),
                        contourRight = if (useContour && !isLabel) b.contourRightFractions else emptyList(),
                    )
                    val preserveAsOriginal = isLabel || !shaped.fitsInside || shaped.overflowRequiresInspector ||
                        (isSfx && !b.balloonDetected && (layout.width < 76f || layout.height < 44f))
                    if (preserveAsOriginal) {
                        preservedBlocks += b
                        labelPreservedOriginalBlocks++
                    } else {
                        shapedByBlock[b] = shaped
                    }
                }

                val inpaintTargets = grouped.filter { it !in preservedBlocks }.toMutableList()
                val pageModel = PageTranslation(
                    blocks = inpaintTargets,
                    imgWidth = bitmap.width.toFloat(),
                    imgHeight = bitmap.height.toFloat(),
                )
                var inpaintedCount = OpenCvPageInpainter.inpaintPage(bitmap, pageModel)
                // Re-verify post-inpaint blocks so layout & text fitting always agree on identical bounds;
                // never fall back to solid opaque rectangles over complex non-balloon scenery/SFX.
                for (b in inpaintTargets) {
                    if (!b.balloonDetected && b.aotPatchBase64.isNullOrBlank()) {
                        preservedBlocks += b
                        shapedByBlock.remove(b)
                        labelPreservedOriginalBlocks++
                        continue
                    }
                    if (!b.aotPatchBase64.isNullOrBlank() && !b.balloonDetected) {
                        val finalLayout = b.cleanupRegion ?: b.sourceRegion()
                        val reShaped = solveLayoutBlock(b, finalLayout, emptyList(), emptyList())
                        if (!reShaped.fitsInside || reShaped.overflowRequiresInspector) {
                            b.aotPatchBase64 = null
                            b.aotPatchRegion = null
                            preservedBlocks += b
                            shapedByBlock.remove(b)
                            labelPreservedOriginalBlocks++
                            inpaintedCount = (inpaintedCount - 1).coerceAtLeast(0)
                        } else {
                            shapedByBlock[b] = reShaped
                        }
                    }
                }
                totalInpainted += inpaintedCount

                val prefix = if (isAuthentic) "auth_" else ""
                // BEFORE (naive square fill + uniform text size)
                val beforeBmp = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                val beforeCanvas = Canvas(beforeBmp)
                val naiveFill = Paint().apply { style = Paint.Style.FILL; isAntiAlias = true }
                val naiveText = Paint().apply {
                    isAntiAlias = true
                    textAlign = Paint.Align.CENTER
                    textSize = 22f
                }
                for (b in grouped) {
                    val reg = b.defaultLayoutRegion(bitmap.width.toFloat(), bitmap.height.toFloat())
                    naiveFill.color = b.backgroundColor ?: Color.WHITE
                    beforeCanvas.drawRect(RectF(reg.x, reg.y, reg.x + reg.width, reg.y + reg.height), naiveFill)
                    naiveText.color = b.foregroundColor ?: Color.BLACK
                    val words = b.translation.split(' ')
                    var curY = reg.y + 24f
                    val sb = StringBuilder()
                    for (w in words) {
                        val cand = if (sb.isEmpty()) w else "$sb $w"
                        if (naiveText.measureText(cand) > reg.width * 0.9f && sb.isNotEmpty()) {
                            beforeCanvas.drawText(sb.toString(), reg.x + reg.width / 2f, curY, naiveText)
                            curY += 26f
                            sb.clear().append(w)
                        } else {
                            sb.clear().append(cand)
                        }
                    }
                    if (sb.isNotEmpty()) beforeCanvas.drawText(sb.toString(), reg.x + reg.width / 2f, curY, naiveText)
                }
                FileOutputStream(File(layoutDir, "${prefix}${imgFile.nameWithoutExtension}_before_naive.png")).use {
                    beforeBmp.compress(Bitmap.CompressFormat.PNG, 90, it)
                }
                beforeBmp.recycle()

                // CLEANED-ONLY CANVAS (before rendering PT-BR text) for residual ink & outside-mask diff audit
                val cleanedOnlyBmp = bitmap.copy(Bitmap.Config.ARGB_8888, true)
                val cleanedCanvas = Canvas(cleanedOnlyBmp)
                val fillPaint = Paint().apply { style = Paint.Style.FILL; isAntiAlias = true }
                for (b in grouped) {
                    if (b in preservedBlocks) continue
                    val patchB64 = b.aotPatchBase64
                    val patchReg = b.aotPatchRegion
                    if (!patchB64.isNullOrBlank() && patchReg != null) {
                        val bytes = Base64.decode(patchB64, Base64.DEFAULT)
                        val patchBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (patchBmp != null) {
                            cleanedCanvas.drawBitmap(
                                patchBmp,
                                null,
                                RectF(patchReg.x, patchReg.y, patchReg.x + patchReg.width, patchReg.y + patchReg.height),
                                null,
                            )
                            patchBmp.recycle()
                        }
                    } else if (b.balloonDetected && b.contourLeftFractions.size >= 3) {
                        val layout = (b.layoutRegion ?: b.defaultLayoutRegion(bitmap.width.toFloat(), bitmap.height.toFloat()))
                        val contourPath = buildContourPath(layout, b.contourLeftFractions, b.contourRightFractions)
                        fillPaint.color = b.backgroundColor ?: Color.WHITE
                        cleanedCanvas.drawPath(contourPath, fillPaint)
                        // Wipe full detected source extents + cleanup patches inside the balloon without
                        // clipping to the inset layout contour (prevents leftover glyph edges in wide balloons).
                        b.sourceRegions.ifEmpty { listOf(b.sourceRegion()) }.forEach { sr ->
                            cleanedCanvas.drawRoundRect(
                                RectF(sr.x - 2.5f, sr.y - 2.5f, sr.x + sr.width + 2.5f, sr.y + sr.height + 2.5f),
                                4f,
                                4f,
                                fillPaint,
                            )
                        }
                        b.resolvedCleanupPatches(bitmap.width.toFloat(), bitmap.height.toFloat()).forEach { patch ->
                            val r = patch.region
                            cleanedCanvas.drawRoundRect(RectF(r.x - 2f, r.y - 2f, r.x + r.width + 2f, r.y + r.height + 2f), 4f, 4f, fillPaint)
                        }
                    } else if (b.balloonDetected && b.backgroundColor != null) {
                        fillPaint.color = b.backgroundColor!!
                        b.sourceRegions.ifEmpty { listOf(b.sourceRegion()) }.forEach { sr ->
                            cleanedCanvas.drawRoundRect(RectF(sr.x - 2.5f, sr.y - 2.5f, sr.x + sr.width + 2.5f, sr.y + sr.height + 2.5f), 4f, 4f, fillPaint)
                        }
                        b.resolvedCleanupPatches(bitmap.width.toFloat(), bitmap.height.toFloat()).forEach { patch ->
                            val r = patch.region
                            cleanedCanvas.drawRoundRect(RectF(r.x - 2f, r.y - 2f, r.x + r.width + 2f, r.y + r.height + 2f), 6f, 6f, fillPaint)
                        }
                    }
                }

                // Compute residual ink & decomposed outside-mask preservation metrics per cleaned block
                for (b in grouped) {
                    if (b in preservedBlocks) continue
                    val targetReg = b.aotPatchRegion
                        ?: b.cleanupRegion
                        ?: b.defaultCleanupRegion(bitmap.width.toFloat(), bitmap.height.toFloat())
                    val metrics = measureCleanRegionMetrics(bitmap, cleanedOnlyBmp, targetReg, b.backgroundColor)
                    residualRatios += metrics.insideResidualRatio
                    if (b.balloonDetected && b.aotPatchBase64.isNullOrBlank()) {
                        flatBalloonResidualRatios += metrics.insideResidualRatio
                    } else {
                        complexSurfaceResidualRatios += metrics.insideResidualRatio
                    }
                    outsideExactDiffRatios += metrics.outsideExactDiffRatio
                    outsideVisibleArtDiffRatios += metrics.outsideVisibleArtDiffRatio
                    outsideAntialiasDiffRatios += metrics.outsideAntialiasDiffRatio
                }

                // Snapshot cleaned pixels before drawing translated text so empty-bubble check can verify drawn ink
                val cleanedSnapshot = cleanedOnlyBmp.copy(Bitmap.Config.ARGB_8888, false)

                // Render AFTER text onto cleanedOnlyBmp
                val afterBmp = cleanedOnlyBmp
                val afterCanvas = Canvas(afterBmp)
                val textPaint = Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER }
                val strokePaint = Paint().apply {
                    isAntiAlias = true
                    textAlign = Paint.Align.CENTER
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                    strokeJoin = Paint.Join.ROUND
                }
                var pageOverflow = 0
                var pageGlyphOverflow = 0
                for (b in grouped) {
                    totalBlocks++
                    if (b in preservedBlocks) {
                        continue
                    }
                    val isSfx = b.regionType == TranslationBlock.REGION_TYPE_SFX
                    val isInpaintedFloating = !b.aotPatchBase64.isNullOrBlank() && !b.balloonDetected
                    val layout = if (isInpaintedFloating || isSfx) {
                        b.cleanupRegion ?: b.sourceRegion()
                    } else {
                        b.layoutRegion ?: b.defaultLayoutRegion(bitmap.width.toFloat(), bitmap.height.toFloat())
                    }
                    val isShout = b.regionType == TranslationBlock.REGION_TYPE_SHOUT
                    val isThought = b.regionType == TranslationBlock.REGION_TYPE_THOUGHT
                    textPaint.typeface = when {
                        isShout || isSfx -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        isThought -> Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
                        else -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    }
                    strokePaint.typeface = textPaint.typeface
                    val shaped = shapedByBlock[b] ?: continue
                    minFontSizePxUsed = min(minFontSizePxUsed, shaped.fontSizePx)
                    if (shaped.fontSizePx < 10.5f) {
                        belowLegibilityFloorBlocks++
                    }
                    if (!shaped.fitsInside || shaped.overflowRequiresInspector) {
                        totalOverflow++
                        pageOverflow++
                    }

                    val glyphOutsideRatio = measureRenderedGlyphOverflowRatio(
                        layout = layout,
                        shaped = shaped,
                        leftFracs = if (isInpaintedFloating) emptyList() else b.contourLeftFractions,
                        rightFracs = if (isInpaintedFloating) emptyList() else b.contourRightFractions,
                        typeface = textPaint.typeface,
                        withStroke = isInpaintedFloating || isSfx,
                    )
                    maxGlyphOutsideRatio = max(maxGlyphOutsideRatio, glyphOutsideRatio)
                    if (glyphOutsideRatio > 0.015) {
                        totalRenderedGlyphOverflow++
                        pageGlyphOverflow++
                    }

                    afterCanvas.save()
                    if (!isInpaintedFloating && b.balloonDetected && b.contourLeftFractions.size >= 3) {
                        afterCanvas.clipPath(buildContourPath(layout, b.contourLeftFractions, b.contourRightFractions))
                    }
                    textPaint.textSize = shaped.fontSizePx
                    textPaint.color = b.foregroundColor ?: Color.BLACK
                    strokePaint.textSize = shaped.fontSizePx
                    strokePaint.color = if (textPaint.color == Color.WHITE) Color.BLACK else Color.WHITE
                    val fm = textPaint.fontMetrics
                    var yCursor = layout.y + shaped.yOffsetPx - fm.ascent
                    val safeLayoutH = layout.height.coerceAtLeast(1f)
                    val activeLeft = if (isInpaintedFloating) emptyList() else b.contourLeftFractions
                    val activeRight = if (isInpaintedFloating) emptyList() else b.contourRightFractions
                    shaped.lines.forEachIndexed { idx, line ->
                        val yTopFrac = ((shaped.yOffsetPx + idx * shaped.lineHeightPx) / safeLayoutH).coerceIn(0f, 1f)
                        val yBotFrac = ((shaped.yOffsetPx + (idx + 1) * shaped.lineHeightPx) / safeLayoutH).coerceIn(0f, 1f)
                        val slice = BalloonTextShaper.bandSpan(activeLeft, activeRight, yTopFrac, yBotFrac)
                        val drawX = layout.x + layout.width * slice.centerFraction
                        if (isInpaintedFloating || isSfx) {
                            afterCanvas.drawText(line, drawX, yCursor, strokePaint)
                        }
                        afterCanvas.drawText(line, drawX, yCursor, textPaint)
                        yCursor += shaped.lineHeightPx
                    }
                    afterCanvas.restore()
                }

                // Detect any GT dialogue bubble whose original text was erased/cleaned yet received zero rendered translation pixels
                val pageEmptyCleaned = countEmptyCleanedBubbles(bitmap, cleanedSnapshot, afterBmp, gtEntries)
                emptyCleanedBubbleCount += pageEmptyCleaned
                cleanedSnapshot.recycle()

                FileOutputStream(File(layoutDir, "${prefix}${imgFile.nameWithoutExtension}_after_contour.png")).use {
                    afterBmp.compress(Bitmap.CompressFormat.PNG, 90, it)
                }
                afterBmp.recycle()

                auditPages.put(
                    JSONObject()
                        .put("file", relPath)
                        .put("category", category)
                        .put("blocks", grouped.size)
                        .put("inpaintedByOpenCv", inpaintedCount)
                        .put("overflowBlocks", pageOverflow)
                        .put("renderedGlyphOverflowBlocks", pageGlyphOverflow)
                        .put("emptyCleanedBubbleCount", pageEmptyCleaned),
                )
            } finally {
                runCatching { engine.release() }
                bitmap.recycle()
            }
        }

        val auditSummaryJson = JSONObject()
            .put("datasetType", datasetType)
            .put("auditedPages", auditPages.length())
            .put("totalBlocks", totalBlocks)
            .put("totalOverflowBlocks", totalOverflow)
            .put("totalRenderedGlyphOverflowBlocks", totalRenderedGlyphOverflow)
            .put("labelPreservedOriginalBlocks", labelPreservedOriginalBlocks)
            .put("emptyCleanedBubbleCount", emptyCleanedBubbleCount)
            .put("maxGlyphOutsideRatio", maxGlyphOutsideRatio)
            .put("belowLegibilityFloorBlocks", belowLegibilityFloorBlocks)
            .put("minFontSizePxUsed", if (minFontSizePxUsed == Float.MAX_VALUE) 0.0 else minFontSizePxUsed.toDouble())
            .put("totalOpenCvInpaintedBlocks", totalInpainted)
            .put("avgInsideResidualRatio", if (residualRatios.isNotEmpty()) residualRatios.average() else 0.0)
            .put("avgFlatBalloonResidualRatio", if (flatBalloonResidualRatios.isNotEmpty()) flatBalloonResidualRatios.average() else 0.0)
            .put("avgComplexSurfaceResidualRatio", if (complexSurfaceResidualRatios.isNotEmpty()) complexSurfaceResidualRatios.average() else 0.0)
            .put("avgOutsideExactDiffRatio", if (outsideExactDiffRatios.isNotEmpty()) outsideExactDiffRatios.average() else 0.0)
            .put("avgOutsideVisibleArtDiffRatio", if (outsideVisibleArtDiffRatios.isNotEmpty()) outsideVisibleArtDiffRatios.average() else 0.0)
            .put("avgOutsideAntialiasDiffRatio", if (outsideAntialiasDiffRatios.isNotEmpty()) outsideAntialiasDiffRatios.average() else 0.0)
            .put("avgOutsideMaskDiffRatio", if (outsideVisibleArtDiffRatios.isNotEmpty()) outsideVisibleArtDiffRatios.average() else 0.0)
            .put("pages", auditPages)
        if (!isAuthentic) {
            auditSummaryJson.put(
                "connectedAndClippingRegression",
                runConnectedAndClippingRegressionAudit(layoutDir),
            )
        }
        return auditSummaryJson
    }

    private fun runConnectedAndClippingRegressionAudit(layoutDir: File): JSONObject {
        val casesOut = JSONArray()
        var passedCases = 0

        fun drawTwoLobes(w: Int, h: Int, drawFn: (Canvas, Paint, Paint, Paint) -> Unit, rawBlocks: List<TranslationBlock>, translations: List<String>, tag: String, expectedGroups: Int): Boolean {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            return try {
                val c = Canvas(bmp)
                c.drawColor(Color.rgb(215, 220, 226))
                val fill = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL; isAntiAlias = true }
                val stroke = Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 4f; isAntiAlias = true }
                val txt = Paint().apply { color = Color.BLACK; textSize = 22f; isAntiAlias = true; textAlign = Paint.Align.CENTER }
                drawFn(c, fill, stroke, txt)

                val rawRegions = rawBlocks.map { TranslationRegion(it.x, it.y, it.width, it.height) }
                val analyzer = SpeechBubbleAnalyzer(bmp, w, h, rawRegions)
                val analyzed = rawBlocks.mapIndexed { i, tb ->
                    val cp = tb.copy().withReliableSourceMetrics()
                    cp.translation = translations.getOrElse(i) { "Tradução." }
                    val a = analyzer.analyze(cp)
                    cp.cleanupRegion = a.cleanupRegion
                    cp.layoutRegion = a.layoutRegion
                    cp.backgroundColor = a.backgroundColor
                    cp.foregroundColor = a.foregroundColor
                    cp.balloonDetected = a.balloonDetected
                    cp.regionType = a.regionType
                    cp.contourLeftFractions = a.contourLeftFractions
                    cp.contourRightFractions = a.contourRightFractions
                    cp
                }
                val barrier = PanelBarrierDetector(bmp, w, h)
                // Also run without pre-filling translations on grouping so source-level separation is tested honestly
                val unTranslated = analyzed.map { it.copy().apply { translation = "" } }
                val groupedPre = TranslationBlockGrouper.group(
                    blocks = unTranslated,
                    strict = true,
                    readingOrderMode = 0,
                    panelBarrier = barrier::hasBarrierBetween,
                )
                groupedPre.forEachIndexed { i, b ->
                    val a = analyzer.analyze(b)
                    b.cleanupRegion = a.cleanupRegion
                    b.layoutRegion = a.layoutRegion
                    b.backgroundColor = a.backgroundColor
                    b.foregroundColor = a.foregroundColor
                    b.balloonDetected = a.balloonDetected
                    b.regionType = a.regionType
                    b.contourLeftFractions = a.contourLeftFractions
                    b.contourRightFractions = a.contourRightFractions
                    b.translation = translations.getOrElse(i) { translations.lastOrNull().orEmpty() }
                }

                // Render BEFORE (merged all-in-one naive square) vs AFTER (segmented contours)
                val beforeBmp = bmp.copy(Bitmap.Config.ARGB_8888, true)
                val bc = Canvas(beforeBmp)
                val minX = rawBlocks.minOf { it.x }
                val minY = rawBlocks.minOf { it.y }
                val maxX = rawBlocks.maxOf { it.x + it.width }
                val maxY = rawBlocks.maxOf { it.y + it.height }
                bc.drawRect(minX, minY, maxX, maxY, fill)
                val combined = translations.joinToString(" ")
                bc.drawText(combined.take(28), (minX + maxX) * 0.5f, minY + 34f, txt)
                FileOutputStream(File(layoutDir, "reg_${tag}_before_naive.png")).use { beforeBmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
                beforeBmp.recycle()

                val afterBmp = bmp.copy(Bitmap.Config.ARGB_8888, true)
                val ac = Canvas(afterBmp)
                val tp = Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER; color = Color.BLACK }
                var anyOverflow = false
                for (b in groupedPre) {
                    val reg = b.layoutRegion ?: b.defaultLayoutRegion(w.toFloat(), h.toFloat())
                    val contourPath = if (b.balloonDetected && b.contourLeftFractions.size >= 3) {
                        buildContourPath(reg, b.contourLeftFractions, b.contourRightFractions)
                    } else {
                        null
                    }
                    if (contourPath != null) {
                        ac.drawPath(contourPath, fill)
                    }
                    b.sourceRegions.ifEmpty { listOf(b.sourceRegion()) }.forEach { sr ->
                        ac.drawRoundRect(
                            RectF(sr.x - 2.5f, sr.y - 2.5f, sr.x + sr.width + 2.5f, sr.y + sr.height + 2.5f),
                            4f,
                            4f,
                            fill,
                        )
                    }
                    val shaped = BalloonTextShaper.solve(
                        text = b.translation,
                        boxWidthPx = reg.width,
                        boxHeightPx = reg.height,
                        contourLeftFractions = b.contourLeftFractions,
                        contourRightFractions = b.contourRightFractions,
                        minFontSizePx = 10f,
                        maxFontSizePx = 24f,
                        lineHeightMultiplier = 1.12f,
                        horizontalPaddingPx = 5f,
                        measureLineHeight = { fPx, nom -> tp.textSize = fPx; max(nom, tp.fontMetrics.descent - tp.fontMetrics.ascent) },
                    ) { s, fPx -> tp.textSize = fPx; tp.measureText(s) }
                    if (!shaped.fitsInside || shaped.lines.size * shaped.lineHeightPx > reg.height + 0.5f) anyOverflow = true
                    tp.textSize = shaped.fontSizePx
                    var yCur = reg.y + shaped.yOffsetPx - tp.fontMetrics.ascent
                    shaped.lines.forEachIndexed { li, ln ->
                        val yt = ((shaped.yOffsetPx + li * shaped.lineHeightPx) / reg.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val yb = ((shaped.yOffsetPx + (li + 1) * shaped.lineHeightPx) / reg.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val sp = BalloonTextShaper.bandSpan(b.contourLeftFractions, b.contourRightFractions, yt, yb)
                        ac.drawText(ln, reg.x + reg.width * sp.centerFraction, yCur, tp)
                        yCur += shaped.lineHeightPx
                    }
                }
                FileOutputStream(File(layoutDir, "reg_${tag}_after_contour.png")).use { afterBmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
                afterBmp.recycle()

                val ok = groupedPre.size == expectedGroups && !anyOverflow
                if (ok) passedCases++
                casesOut.put(
                    JSONObject()
                        .put("case", tag)
                        .put("expectedGroups", expectedGroups)
                        .put("actualGroups", groupedPre.size)
                        .put("anyOverflow", anyOverflow)
                        .put("passed", ok),
                )
                ok
            } finally {
                bmp.recycle()
            }
        }

        fun regBlock(text: String, w: Float, h: Float, symW: Float, symH: Float, x: Float, y: Float) =
            TranslationBlock(text = text, width = w, height = h, x = x, y = y, symHeight = symH, symWidth = symW, angle = 0f)

        // 1. Vertically connected figure-8 balloons
        drawTwoLobes(
            w = 500, h = 640, tag = "vertical_fig8", expectedGroups = 2,
            drawFn = { c, fill, stroke, txt ->
                c.drawOval(RectF(70f, 50f, 430f, 290f), fill)
                c.drawOval(RectF(95f, 300f, 405f, 570f), fill)
                c.drawRect(RectF(215f, 260f, 285f, 330f), fill) // open neck
                c.drawOval(RectF(70f, 50f, 430f, 290f), stroke)
                c.drawOval(RectF(95f, 300f, 405f, 570f), stroke)
                c.drawRect(RectF(220f, 255f, 280f, 335f), fill)
                val fitTxt = Paint(txt).apply { textSize = 16f }
                c.drawText("FIRST DIALOGUE LINE", 250f, 175f, fitTxt)
                c.drawText("SECOND INDEPENDENT REPLY", 250f, 440f, fitTxt)
            },
            rawBlocks = listOf(
                regBlock("FIRST DIALOGUE LINE", 240f, 28f, 12f, 16f, 130f, 155f),
                regBlock("SECOND INDEPENDENT REPLY", 260f, 28f, 11f, 16f, 120f, 420f),
            ),
            translations = listOf("PRIMEIRA FALA INDEPENDENTE NO BALÃO SUPERIOR.", "SEGUNDA RESPOSTA COMPLETA NO BALÃO INFERIOR."),
        )

        // 2. Horizontally connected balloons
        drawTwoLobes(
            w = 720, h = 400, tag = "horizontal_connected", expectedGroups = 2,
            drawFn = { c, fill, stroke, txt ->
                c.drawOval(RectF(40f, 60f, 340f, 340f), fill)
                c.drawOval(RectF(365f, 70f, 680f, 330f), fill)
                c.drawOval(RectF(40f, 60f, 340f, 340f), stroke)
                c.drawOval(RectF(365f, 70f, 680f, 330f), stroke)
                c.drawRect(RectF(315f, 175f, 390f, 225f), fill)
                c.drawText("WAIT RIGHT THERE!", 190f, 205f, txt)
                c.drawText("NEVER AGAIN!", 522f, 205f, txt)
            },
            rawBlocks = listOf(
                regBlock("WAIT RIGHT THERE!", 210f, 30f, 14f, 20f, 85f, 182f),
                regBlock("NEVER AGAIN!", 180f, 30f, 14f, 20f, 430f, 182f),
            ),
            translations = listOf("ESPERE BEM AÍ!", "NUNCA MAIS!"),
        )

        // 3. Diagonally connected figure-8 balloons
        drawTwoLobes(
            w = 640, h = 640, tag = "diagonal_fig8", expectedGroups = 2,
            drawFn = { c, fill, stroke, txt ->
                c.drawOval(RectF(60f, 60f, 350f, 330f), fill)
                c.drawOval(RectF(285f, 275f, 590f, 570f), fill)
                c.drawOval(RectF(60f, 60f, 350f, 330f), stroke)
                c.drawOval(RectF(285f, 275f, 590f, 570f), stroke)
                val bridgePaint = Paint(fill).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 38f
                    strokeCap = Paint.Cap.ROUND
                    isAntiAlias = true
                }
                c.drawLine(292f, 282f, 338f, 324f, bridgePaint)
                c.drawText("YOU CAME EARLY.", 202f, 196f, txt)
                c.drawText("THAT WAS THE PLAN.", 440f, 435f, txt)
            },
            rawBlocks = listOf(
                regBlock("YOU CAME EARLY.", 180f, 28f, 14f, 20f, 105f, 168f),
                regBlock("THAT WAS THE PLAN.", 224f, 28f, 14f, 20f, 328f, 412f),
            ),
            translations = listOf("VOCÊ CHEGOU CEDO.", "ESSE SEMPRE FOI O PLANO."),
        )

        // 4. Triple-compartment balloon with unequal text amounts
        drawTwoLobes(
            w = 540, h = 760, tag = "triple_compartments", expectedGroups = 3,
            drawFn = { c, fill, stroke, txt ->
                c.drawOval(RectF(90f, 40f, 450f, 240f), fill)
                c.drawOval(RectF(70f, 260f, 470f, 490f), fill)
                c.drawOval(RectF(110f, 510f, 430f, 710f), fill)
                c.drawOval(RectF(90f, 40f, 450f, 240f), stroke)
                c.drawOval(RectF(70f, 260f, 470f, 490f), stroke)
                c.drawOval(RectF(110f, 510f, 430f, 710f), stroke)
                c.drawRect(RectF(240f, 215f, 300f, 285f), fill)
                c.drawRect(RectF(240f, 465f, 300f, 535f), fill)
                c.drawText("EH?!", 270f, 145f, txt)
                c.drawText("NOBODY TOLD US BEFOREHAND!", 270f, 375f, txt)
                c.drawText("LET'S GO!", 270f, 615f, txt)
            },
            rawBlocks = listOf(
                regBlock("EH?!", 80f, 28f, 14f, 20f, 230f, 122f),
                regBlock("NOBODY TOLD US BEFOREHAND!", 300f, 30f, 14f, 20f, 120f, 355f),
                regBlock("LET'S GO!", 140f, 28f, 14f, 20f, 200f, 592f),
            ),
            translations = listOf("HÃ?!", "NINGUÉM NOS AVISOU SOBRE ISSO COM ANTECEDÊNCIA!", "VAMOS LÁ!"),
        )

        // 5. Single oval control (2 close dialogue lines in ONE balloon MUST stay merged = 1 group)
        drawTwoLobes(
            w = 500, h = 420, tag = "single_oval_control", expectedGroups = 1,
            drawFn = { c, fill, stroke, txt ->
                c.drawOval(RectF(60f, 60f, 440f, 360f), fill)
                c.drawOval(RectF(60f, 60f, 440f, 360f), stroke)
                c.drawText("I KNOW THIS", 250f, 185f, txt)
                c.drawText("FEELING WELL.", 250f, 230f, txt)
            },
            rawBlocks = listOf(
                regBlock("I KNOW THIS", 180f, 26f, 14f, 20f, 160f, 162f),
                regBlock("FEELING WELL.", 190f, 26f, 14f, 20f, 155f, 206f),
            ),
            translations = listOf("EU CONHEÇO MUITO BEM ESSE SENTIMENTO."),
        )

        // 6. Tight rectangular narration caption box with Portuguese diacritics + descenders (0 bottom clip)
        drawTwoLobes(
            w = 520, h = 300, tag = "tight_caption_accents", expectedGroups = 1,
            drawFn = { c, fill, stroke, txt ->
                c.drawRect(RectF(40f, 40f, 480f, 260f), fill)
                c.drawRect(RectF(40f, 40f, 480f, 260f), stroke)
                c.drawText("AFTER LONG NIGHTS", 260f, 130f, txt)
                c.drawText("THE CALM RETURNS.", 260f, 175f, txt)
            },
            rawBlocks = listOf(
                regBlock("AFTER LONG NIGHTS", 280f, 26f, 14f, 20f, 120f, 108f),
                regBlock("THE CALM RETURNS.", 280f, 26f, 14f, 20f, 120f, 152f),
            ),
            translations = listOf("APÓS LONGAS NOITES DE VIGÍLIA, A CALMARIA E A ESPERANÇA RETORNAM À CORAÇÃO DA CIDADE!"),
        )

        return JSONObject()
            .put("totalCases", casesOut.length())
            .put("passedCases", passedCases)
            .put("cases", casesOut)
    }

    private fun countEmptyCleanedBubbles(
        orig: Bitmap,
        cleanedOnly: Bitmap,
        afterRender: Bitmap,
        gtBlocks: List<GtBlock>,
    ): Int {
        var count = 0
        for (gt in gtBlocks) {
            if (gt.type.uppercase() in setOf("SFX", "LABEL", "IGNORE")) continue
            val tx0 = gt.textBox[0].roundToInt().coerceIn(0, orig.width - 1)
            val ty0 = gt.textBox[1].roundToInt().coerceIn(0, orig.height - 1)
            val tx1 = (gt.textBox[0] + gt.textBox[2]).roundToInt().coerceIn(tx0 + 1, orig.width)
            val ty1 = (gt.textBox[1] + gt.textBox[3]).roundToInt().coerceIn(ty0 + 1, orig.height)
            var sampled = 0
            var erased = 0
            for (y in ty0 until ty1 step 2) {
                for (x in tx0 until tx1 step 2) {
                    sampled++
                    val c0 = orig.getPixel(x, y)
                    val c1 = cleanedOnly.getPixel(x, y)
                    val d = maxOf(abs(Color.red(c0) - Color.red(c1)), abs(Color.green(c0) - Color.green(c1)), abs(Color.blue(c0) - Color.blue(c1)))
                    if (d > 24) erased++
                }
            }
            if (sampled == 0 || erased.toDouble() / sampled < 0.05) continue
            val bx0 = gt.balloon[0].roundToInt().coerceIn(0, orig.width - 1)
            val by0 = gt.balloon[1].roundToInt().coerceIn(0, orig.height - 1)
            val bx1 = (gt.balloon[0] + gt.balloon[2]).roundToInt().coerceIn(bx0 + 1, orig.width)
            val by1 = (gt.balloon[1] + gt.balloon[3]).roundToInt().coerceIn(by0 + 1, orig.height)
            var renderedPixels = 0
            for (y in by0 until by1 step 2) {
                for (x in bx0 until bx1 step 2) {
                    val c1 = cleanedOnly.getPixel(x, y)
                    val c2 = afterRender.getPixel(x, y)
                    val d = maxOf(abs(Color.red(c1) - Color.red(c2)), abs(Color.green(c1) - Color.green(c2)), abs(Color.blue(c1) - Color.blue(c2)))
                    if (d > 24) renderedPixels++
                }
            }
            if (renderedPixels < 6) {
                count++
            }
        }
        return count
    }

    private fun measureRenderedGlyphOverflowRatio(
        layout: TranslationRegion,
        shaped: BalloonTextShaper.ShapedResult,
        leftFracs: List<Float>,
        rightFracs: List<Float>,
        typeface: Typeface?,
        withStroke: Boolean,
    ): Double {
        if (shaped.lines.isEmpty()) return 0.0
        val pad = 28
        val w = (layout.width.roundToInt() + pad * 2).coerceAtLeast(32)
        val h = (layout.height.roundToInt() + pad * 2).coerceAtLeast(32)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bmp)
            val paint = Paint().apply {
                isAntiAlias = false
                color = Color.BLACK
                textAlign = Paint.Align.CENTER
                textSize = shaped.fontSizePx
                this.typeface = typeface
            }
            val strokePaint = Paint(paint).apply {
                style = Paint.Style.STROKE
                strokeWidth = 4f
                strokeJoin = Paint.Join.ROUND
            }
            val ox = pad.toFloat()
            val oy = pad.toFloat()
            var yCursor = oy + shaped.yOffsetPx - paint.fontMetrics.ascent
            val safeH = layout.height.coerceAtLeast(1f)
            shaped.lines.forEachIndexed { idx, line ->
                val yTop = ((shaped.yOffsetPx + idx * shaped.lineHeightPx) / safeH).coerceIn(0f, 1f)
                val yBot = ((shaped.yOffsetPx + (idx + 1) * shaped.lineHeightPx) / safeH).coerceIn(0f, 1f)
                val slice = BalloonTextShaper.bandSpan(leftFracs, rightFracs, yTop, yBot)
                val drawX = ox + layout.width * slice.centerFraction
                if (withStroke) canvas.drawText(line, drawX, yCursor, strokePaint)
                canvas.drawText(line, drawX, yCursor, paint)
                yCursor += shaped.lineHeightPx
            }

            val allowedRegion = Region()
            if (leftFracs.size >= 3) {
                val localRegion = TranslationRegion(ox, oy, layout.width, layout.height)
                val path = buildContourPath(localRegion, leftFracs, rightFracs)
                allowedRegion.setPath(path, Region(0, 0, w, h))
            } else {
                allowedRegion.set(
                    ox.roundToInt(),
                    oy.roundToInt(),
                    (ox + layout.width).roundToInt(),
                    (oy + layout.height).roundToInt(),
                )
            }

            var totalInk = 0
            var outsideInk = 0
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            for (y in 0 until h) {
                val rowOff = y * w
                for (x in 0 until w) {
                    if ((px[rowOff + x] ushr 24) > 32) {
                        totalInk++
                        if (!allowedRegion.contains(x, y)) {
                            outsideInk++
                        }
                    }
                }
            }
            if (totalInk == 0) 0.0 else outsideInk.toDouble() / totalInk.toDouble()
        } finally {
            bmp.recycle()
        }
    }

    private data class CleanRegionMetrics(
        val insideResidualRatio: Double,
        val outsideExactDiffRatio: Double,
        val outsideVisibleArtDiffRatio: Double,
        val outsideAntialiasDiffRatio: Double,
    )

    private fun buildContourPath(
        region: TranslationRegion,
        leftFracs: List<Float>,
        rightFracs: List<Float>,
    ): Path = Path().apply {
        val n = leftFracs.size
        val topS = BalloonTextShaper.interpolateSlice(leftFracs, rightFracs, 0f)
        moveTo(region.x + topS.centerFraction * region.width, region.y)
        for (i in 0 until n) {
            val y = region.y + ((i + 0.5f) / n) * region.height
            lineTo(region.x + leftFracs[i] * region.width, y)
        }
        val botS = BalloonTextShaper.interpolateSlice(leftFracs, rightFracs, 1f)
        lineTo(region.x + botS.centerFraction * region.width, region.y + region.height)
        for (i in n - 1 downTo 0) {
            val y = region.y + ((i + 0.5f) / n) * region.height
            lineTo(region.x + rightFracs[i] * region.width, y)
        }
        close()
    }

    private fun measureCleanRegionMetrics(
        orig: Bitmap,
        cleaned: Bitmap,
        region: TranslationRegion,
        expectedBg: Int?,
    ): CleanRegionMetrics {
        val rx0 = region.x.roundToInt().coerceIn(0, orig.width - 1)
        val ry0 = region.y.roundToInt().coerceIn(0, orig.height - 1)
        val rx1 = (region.x + region.width).roundToInt().coerceIn(rx0 + 1, orig.width)
        val ry1 = (region.y + region.height).roundToInt().coerceIn(ry0 + 1, orig.height)

        var insideTotal = 0
        var residualCount = 0
        val refLuma = expectedBg?.let { luma(it) } ?: -1

        val ix0 = (rx0 + 4).coerceAtMost(rx1 - 1)
        val iy0 = (ry0 + 4).coerceAtMost(ry1 - 1)
        val ix1 = (rx1 - 4).coerceAtLeast(ix0 + 1)
        val iy1 = (ry1 - 4).coerceAtLeast(iy0 + 1)
        for (y in iy0 until iy1 step 2) {
            for (x in ix0 until ix1 step 2) {
                insideTotal++
                if (refLuma >= 0) {
                    val cl = luma(cleaned.getPixel(x, y))
                    if (abs(cl - refLuma) > 42) residualCount++
                }
            }
        }

        var outsideTotal = 0
        var outsideExactDiff = 0
        var outsideVisibleArtDiff = 0
        var outsideAntialiasDiff = 0
        val ox0 = (rx0 - 6).coerceAtLeast(0)
        val oy0 = (ry0 - 6).coerceAtLeast(0)
        val ox1 = (rx1 + 6).coerceAtMost(orig.width)
        val oy1 = (ry1 + 6).coerceAtMost(orig.height)
        for (y in oy0 until oy1 step 2) {
            for (x in ox0 until ox1 step 2) {
                if (x in rx0 until rx1 && y in ry0 until ry1) continue
                outsideTotal++
                val cOrig = orig.getPixel(x, y)
                val cClean = cleaned.getPixel(x, y)
                if (cOrig != cClean) {
                    outsideExactDiff++
                    val maxDelta = maxOf(
                        abs(Color.red(cOrig) - Color.red(cClean)),
                        abs(Color.green(cOrig) - Color.green(cClean)),
                        abs(Color.blue(cOrig) - Color.blue(cClean)),
                    )
                    if (maxDelta > 12) {
                        outsideVisibleArtDiff++
                    } else {
                        outsideAntialiasDiff++
                    }
                }
            }
        }
        val denomOut = outsideTotal.coerceAtLeast(1).toDouble()
        return CleanRegionMetrics(
            insideResidualRatio = if (insideTotal > 0) residualCount.toDouble() / insideTotal else 0.0,
            outsideExactDiffRatio = outsideExactDiff.toDouble() / denomOut,
            outsideVisibleArtDiffRatio = outsideVisibleArtDiff.toDouble() / denomOut,
            outsideAntialiasDiffRatio = outsideAntialiasDiff.toDouble() / denomOut,
        )
    }

    private fun luma(color: Int): Int {
        val r = Color.red(color)
        val g = Color.green(color)
        val b = Color.blue(color)
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    suspend fun runProlongedMemoryStressTest(
        context: Context,
        corpusDirPath: String? = null,
        authenticDirPath: String? = null,
        outDirPath: String? = null,
    ): File = withContext(Dispatchers.IO) {
        val outDir = resolveOutDir(context, outDirPath)
        val manager = OcrEngineManager { engineType, lang ->
            when (engineType) {
                OcrEngineType.PADDLE_OCR -> PaddleOcrEngine(context, lang)
                OcrEngineType.AUTO_SMART -> SmartOcrEngine(context, lang)
                else -> MlKitOcrEngine(context, lang)
            }
        }
        fun snapMem(label: String): JSONObject {
            val mi = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
            val rt = Runtime.getRuntime()
            return JSONObject()
                .put("stage", label)
                .put("totalPssKb", mi.totalPss)
                .put("nativePssKb", mi.nativePss)
                .put("dalvikPssKb", mi.dalvikPss)
                .put("otherPssKb", mi.otherPss)
                .put("jvmUsedHeapMb", (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0))
        }

        val stages = JSONArray()
        stages.put(snapMem("initial_before_stress"))

        val corpusDir = resolveCorpusDir(context, corpusDirPath)
        val manifestFile = File(corpusDir, "manifest.json")
        val sequence = mutableListOf<Pair<TextRecognizerLanguage, File>>()
        if (manifestFile.exists()) {
            val pages = JSONObject(manifestFile.readText()).getJSONArray("pages")
            for (langCode in listOf("en", "ja", "ko", "zh-Hans", "en")) {
                var picked = 0
                for (i in 0 until pages.length()) {
                    val p = pages.getJSONObject(i)
                    if (p.getString("language") == langCode) {
                        val f = File(corpusDir, p.getString("file"))
                        if (f.exists()) {
                            sequence += mapLang(langCode) to f
                            picked++
                            if (picked >= 7) break
                        }
                    }
                }
            }
        }
        if (!authenticDirPath.isNullOrBlank()) {
            val authManifest = File(authenticDirPath, "manifest.json")
            if (authManifest.exists()) {
                val pages = JSONObject(authManifest.readText()).getJSONArray("pages")
                for (i in 0 until min(pages.length(), 8)) {
                    val p = pages.getJSONObject(i)
                    val f = File(authenticDirPath, p.getString("file"))
                    if (f.exists()) sequence += mapLang(p.getString("language")) to f
                }
            }
        }

        var peakPssKb = 0
        var pagesProcessed = 0
        var prevLang: TextRecognizerLanguage? = null
        val pageTimesMs = mutableListOf<Long>()

        for ((idx, pair) in sequence.withIndex()) {
            val (lang, file) = pair
            val t0 = System.nanoTime()
            runCatching {
                manager.withEngine(OcrEngineType.AUTO_SMART, lang) { engine ->
                    engine.recognize(OcrImage(Uri.fromFile(file)) { file.inputStream() })
                }
            }
            pageTimesMs += (System.nanoTime() - t0) / 1_000_000L
            pagesProcessed++
            val snap = snapMem("page_${idx + 1}_${lang.name}")
            peakPssKb = max(peakPssKb, snap.getInt("totalPssKb"))
            if (prevLang != null && prevLang != lang) {
                stages.put(snapMem("after_lang_switch_${prevLang.name}_to_${lang.name}"))
            } else if ((idx + 1) % 10 == 0) {
                stages.put(snap)
            }
            prevLang = lang
        }

        // Tall 1080x4800 webtoon strip stress page
        val webtoonFile = File(context.cacheDir, "nox_stress_webtoon_4800.png")
        try {
            val wb = Bitmap.createBitmap(1080, 4800, Bitmap.Config.ARGB_8888)
            val wc = Canvas(wb)
            wc.drawColor(Color.WHITE)
            val txtPaint = Paint().apply { color = Color.BLACK; textSize = 36f; isAntiAlias = true }
            for (row in 0 until 8) {
                val y = 300f + row * 560f
                wc.drawOval(RectF(140f, y - 80f, 940f, y + 80f), Paint().apply {
                    color = Color.WHITE; style = Paint.Style.FILL
                })
                wc.drawOval(RectF(140f, y - 80f, 940f, y + 80f), Paint().apply {
                    color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 4f
                })
                wc.drawText("Webtoon panel ${row + 1}: stay sharp!", 240f, y + 12f, txtPaint)
            }
            FileOutputStream(webtoonFile).use { wb.compress(Bitmap.CompressFormat.PNG, 90, it) }
            wb.recycle()
            val t0 = System.nanoTime()
            runCatching {
                manager.withEngine(OcrEngineType.AUTO_SMART, TextRecognizerLanguage.ENGLISH) { engine ->
                    engine.recognize(OcrImage(Uri.fromFile(webtoonFile)) { webtoonFile.inputStream() })
                }
            }
            pageTimesMs += (System.nanoTime() - t0) / 1_000_000L
            pagesProcessed++
            val webtoonSnap = snapMem("after_tall_webtoon_1080x4800")
            peakPssKb = max(peakPssKb, webtoonSnap.getInt("totalPssKb"))
            stages.put(webtoonSnap)
        } finally {
            webtoonFile.delete()
        }

        // Simulate idle / trimMemory pressure release
        val pauseReleaseT0 = System.nanoTime()
        manager.release()
        System.gc()
        delay(250)
        val pauseReleaseMs = (System.nanoTime() - pauseReleaseT0) / 1_000_000L
        stages.put(snapMem("after_pause_and_trim_release"))

        val report = JSONObject()
            .put("pagesProcessed", pagesProcessed)
            .put("productionLruCapacity", 1)
            .put("peakTotalPssKb", peakPssKb)
            .put("avgLatencyMs", if (pageTimesMs.isNotEmpty()) pageTimesMs.average() else 0.0)
            .put("releaseDurationMs", pauseReleaseMs)
            .put("stages", stages)
        val outFile = File(outDir, "mem_stress.json")
        outFile.writeText(report.toString(2))
        logcat(LogPriority.INFO) { "[NoxOcrBench] Stress test wrote ${outFile.absolutePath} peakPss=${peakPssKb}KB" }
        outFile
    }

    suspend fun runLiveOcrSpaceCheck(
        context: Context,
        sampleImagePath: String? = null,
        outDirPath: String? = null,
    ): File = withContext(Dispatchers.IO) {
        val outDir = resolveOutDir(context, outDirPath)
        val imgBytes: ByteArray = if (!sampleImagePath.isNullOrBlank() && File(sampleImagePath).exists()) {
            File(sampleImagePath).readBytes()
        } else {
            val bmp = Bitmap.createBitmap(640, 220, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            canvas.drawText(
                "Hello Project Nox! Test chapter one.",
                48f,
                120f,
                Paint().apply { color = Color.BLACK; textSize = 36f; isAntiAlias = true },
            )
            ByteArrayOutputStream().use { bos ->
                bmp.compress(Bitmap.CompressFormat.PNG, 95, bos)
                bmp.recycle()
                bos.toByteArray()
            }
        }

        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("apikey", "helloworld")
            .addFormDataPart("language", "eng")
            .addFormDataPart("OCREngine", "2")
            .addFormDataPart("isOverlayRequired", "true")
            .addFormDataPart("file", "sample.png", imgBytes.toRequestBody("image/png".toMediaType()))
            .build()
        val req = Request.Builder()
            .url("https://api.ocr.space/parse/image")
            .post(body)
            .build()

        val result = JSONObject().put("provider", "OCR.space").put("endpoint", "https://api.ocr.space/parse/image").put("demoKeyUsed", "helloworld")
        val t0 = System.nanoTime()
        runCatching {
            client.newCall(req).execute().use { resp ->
                val rawBody = resp.body.string()
                val latMs = (System.nanoTime() - t0) / 1_000_000L
                result
                    .put("httpCode", resp.code)
                    .put("latencyMs", latMs)
                    .put("rawResponse", rawBody.take(1200))
                if (resp.isSuccessful) {
                    val json = runCatching { JSONObject(rawBody) }.getOrNull()
                    val parsed = json?.optJSONArray("ParsedResults")?.optJSONObject(0)?.optString("ParsedText").orEmpty().trim()
                    val isErr = json?.optBoolean("IsErroredOnProcessing", false) ?: true
                    result.put("parsedText", parsed)
                    result.put("status", if (!isErr && parsed.isNotBlank()) "APROVADO" else "RATE_LIMITED_OR_ERROR")
                } else {
                    result.put("status", if (resp.code == 429 || resp.code == 403) "RATE_LIMITED" else "HTTP_ERROR")
                }
            }
        }.onFailure { err ->
            result
                .put("status", "NETWORK_ERROR")
                .put("error", "${err::class.simpleName}: ${err.message}")
        }

        val outFile = File(outDir, "live_ocr_space_check.json")
        outFile.writeText(result.toString(2))
        logcat(LogPriority.INFO) { "[NoxOcrBench] Live OCR.space check wrote ${outFile.absolutePath}" }
        outFile
    }
}
