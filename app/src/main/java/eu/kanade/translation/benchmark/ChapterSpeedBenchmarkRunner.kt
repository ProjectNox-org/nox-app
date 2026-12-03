package eu.kanade.translation.benchmark

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation as MlKitTranslation
import com.google.mlkit.nl.translate.TranslatorOptions
import eu.kanade.translation.ChapterStageTimings
import eu.kanade.translation.ChapterTranslator
import eu.kanade.translation.data.TranslationProvider
import eu.kanade.translation.memory.TranslationCache
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TextTranslators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import logcat.LogPriority
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Repeatable full-chapter translation pipeline speed benchmark across real corpus/authentic
 * comic pages (cold, warm, cached, short/medium/long, color manhwa, tall webtoon, sparse/dense).
 */
object ChapterSpeedBenchmarkRunner {

    private data class ManifestPage(
        val file: File,
        val language: String,
        val category: String,
        val blockCount: Int,
        val width: Int,
        val height: Int,
    )

    private fun parseManifestPages(dir: File): List<ManifestPage> {
        val manifestFile = File(dir, "manifest.json")
        if (!manifestFile.exists()) return emptyList()
        val arr = JSONObject(manifestFile.readText()).optJSONArray("pages") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val rel = obj.optString("file").takeIf { it.isNotBlank() } ?: continue
                val f = File(dir, rel)
                if (!f.exists()) continue
                add(
                    ManifestPage(
                        file = f,
                        language = obj.optString("language", "en"),
                        category = obj.optString("category", ""),
                        blockCount = obj.optJSONArray("blocks")?.length() ?: 0,
                        width = obj.optInt("width", 0),
                        height = obj.optInt("height", 0),
                    ),
                )
            }
        }
    }

    private fun resolveDir(context: Context, explicit: String?, name: String): File {
        val extRoot = context.getExternalFilesDir(null)
        return listOfNotNull(
            explicit?.takeIf { it.isNotBlank() }?.let(::File),
            extRoot?.let { File(it, name) },
            File("/sdcard/Android/data/${context.packageName}/files/$name"),
        ).firstOrNull { File(it, "manifest.json").exists() }
            ?: error("Corpus $name not found on device")
    }

    private suspend fun ensureMlKitPairReady(sourceCode: String, targetCode: String) {
        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceCode)
            .setTargetLanguage(targetCode)
            .build()
        val client = MlKitTranslation.getClient(options)
        try {
            suspendCancellableCoroutine<Unit> { cont ->
                client.downloadModelIfNeeded(DownloadConditions.Builder().build())
                    .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
                    .addOnFailureListener { err -> if (cont.isActive) cont.resumeWithException(err) }
            }
        } finally {
            client.close()
        }
    }

    private fun buildTallWebtoonStrip(sourcePages: List<File>, outFile: File): List<File> {
        val decoded = sourcePages.mapNotNull { BitmapFactory.decodeFile(it.absolutePath) }
        if (decoded.isEmpty()) return sourcePages
        return try {
            val targetWidth = decoded.maxOf { it.width }.coerceIn(720, 1080)
            val scaledHeights = decoded.map { bmp ->
                ((bmp.height.toDouble() * targetWidth) / bmp.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
            }
            var totalHeight = scaledHeights.sum()
            val repeats = mutableListOf<Int>()
            while (totalHeight < 4800) {
                for (i in decoded.indices) {
                    repeats += i
                    totalHeight += scaledHeights[i]
                    if (totalHeight >= 4800) break
                }
            }
            val finalIndices = decoded.indices.toList() + repeats
            val canvasHeight = finalIndices.sumOf { scaledHeights[it] }.coerceAtLeast(4800)
            val result = Bitmap.createBitmap(targetWidth, canvasHeight, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(result)
                canvas.drawColor(Color.WHITE)
                var y = 0
                for (idx in finalIndices) {
                    val bmp = decoded[idx]
                    val h = scaledHeights[idx]
                    val dst = android.graphics.Rect(0, y, targetWidth, y + h)
                    canvas.drawBitmap(bmp, null, dst, null)
                    y += h
                }
                outFile.parentFile?.mkdirs()
                outFile.outputStream().use { out ->
                    result.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            } finally {
                result.recycle()
            }
            listOf(outFile)
        } finally {
            decoded.forEach { it.recycle() }
        }
    }

    suspend fun run(
        context: Context,
        corpusDirPath: String? = null,
        authenticDirPath: String? = null,
        outDirPath: String? = null,
        outFileName: String = "chapter_speed_benchmark.json",
    ): File = withContext(Dispatchers.IO) {
        val corpusDir = resolveDir(context, corpusDirPath, "ocr-corpus-v4")
        val authenticDir = resolveDir(context, authenticDirPath, "authentic-comics-v2")
        val extRoot = context.getExternalFilesDir(null)
        val outDir = (outDirPath?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(extRoot ?: context.filesDir, "ocr-benchmark-results")).apply { mkdirs() }

        val authPages = parseManifestPages(authenticDir)
        val synthPages = parseManifestPages(corpusDir)
        val allPages = (authPages + synthPages).distinctBy { it.file.absolutePath }

        val jaPages = (authPages.filter { it.language == "ja" } + synthPages.filter { it.language == "ja" })
            .map { it.file }
            .distinct()
        val colorManhwaPages = (authPages.filter { it.language == "ko" || it.language == "en" } +
            synthPages.filter { it.language == "en" || it.language == "ko" })
            .map { it.file }
            .distinct()
        val mixed24 = (authPages.map { it.file } + synthPages.map { it.file }).distinct().take(24)
        val sparse3 = allPages.filter { it.blockCount in 1..2 }.ifEmpty { allPages.sortedBy { it.blockCount } }
            .take(3).map { it.file }
        val dense3 = allPages.filter { it.blockCount >= 6 }.ifEmpty { allPages.sortedByDescending { it.blockCount } }
            .take(3).map { it.file }

        val short6 = jaPages.take(6).ifEmpty { allPages.take(6).map { it.file } }
        val medium15 = colorManhwaPages.take(15).ifEmpty { allPages.take(15).map { it.file } }

        val scratchRoot = File(context.cacheDir, "nox-speed-bench").apply { mkdirs() }
        val webtoonSources = colorManhwaPages.take(3).ifEmpty { short6.take(3) }
        val tallWebtoon = buildTallWebtoonStrip(webtoonSources, File(scratchRoot, "tall_webtoon_4800px.png"))

        // Pre-download offline ML Kit models before cold/warm timing so we measure execution, not APK setup downloads.
        val modelWarmStart = System.nanoTime()
        runCatching { ensureMlKitPairReady(TranslateLanguage.JAPANESE, TranslateLanguage.ENGLISH) }
        runCatching { ensureMlKitPairReady(TranslateLanguage.ENGLISH, TranslateLanguage.PORTUGUESE) }
        val mlKitModelSetupMs = (System.nanoTime() - modelWarmStart) / 1_000_000L

        val preferences: TranslationPreferences = Injekt.get()
        val provider: TranslationProvider = Injekt.get()
        val translator = ChapterTranslator(context = context, provider = provider)

        val savedEngine = preferences.translationEngine().get()
        val savedFallback = preferences.translationFallbackEngine().get()
        val savedStrictOffline = preferences.translationStrictOfflineMode().get()
        val savedHybridCv = preferences.hybridInpainting().get()
        val savedAot = preferences.inpainterAot().get()

        val timings = mutableListOf<ChapterStageTimings>()
        try {
            preferences.translationEngine().set(TextTranslators.MLKIT.ordinal)
            preferences.translationFallbackEngine().set(TextTranslators.MLKIT.ordinal)
            preferences.translationStrictOfflineMode().set(true)
            preferences.hybridInpainting().set(true)
            preferences.inpainterAot().set(false)

            val shortCtx = ComicTranslationContext("NoxBench Short 6p", "Cap. 01")
            val medCtx = ComicTranslationContext("NoxBench Medium 15p", "Cap. 01")
            val longCtx = ComicTranslationContext("NoxBench Long 24p", "Cap. 01")
            val tallCtx = ComicTranslationContext("NoxBench Tall Webtoon", "Cap. 01")
            val sparseCtx = ComicTranslationContext("NoxBench Sparse 3p", "Cap. 01")
            val denseCtx = ComicTranslationContext("NoxBench Dense 3p", "Cap. 01")

            listOf(shortCtx, medCtx, longCtx, tallCtx, sparseCtx, denseCtx).forEach {
                TranslationCache.clearForContext(it)
            }

            // 1. Short 6p Manga B&W — COLD
            translator.releaseEnginesForBenchmark()
            timings += translator.benchmarkChapterDirectory(
                scenario = "short_6p_manga_bw_cold",
                chapterId = -91001L,
                mangaTitle = shortCtx.mangaTitle,
                chapterName = shortCtx.chapterName,
                imageFiles = short6,
                outputFile = File(scratchRoot, "out_short_cold.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.JAPANESE,
                toLang = TextTranslatorLanguage.ENGLISH,
                releaseAfterOcr = false,
                closeInpaintAfterRun = false,
            )

            // 2. Short 6p Manga B&W — WARM (OCR + ML Kit warm, cache cleared)
            TranslationCache.clearForContext(shortCtx)
            timings += translator.benchmarkChapterDirectory(
                scenario = "short_6p_manga_bw_warm",
                chapterId = -91002L,
                mangaTitle = shortCtx.mangaTitle,
                chapterName = shortCtx.chapterName,
                imageFiles = short6,
                outputFile = File(scratchRoot, "out_short_warm.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.JAPANESE,
                toLang = TextTranslatorLanguage.ENGLISH,
                releaseAfterOcr = false,
                closeInpaintAfterRun = false,
            )

            // 3. Short 6p Manga B&W — CACHED (warm engines + cache populated by run #2)
            timings += translator.benchmarkChapterDirectory(
                scenario = "short_6p_manga_bw_cached",
                chapterId = -91003L,
                mangaTitle = shortCtx.mangaTitle,
                chapterName = shortCtx.chapterName,
                imageFiles = short6,
                outputFile = File(scratchRoot, "out_short_cached.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.JAPANESE,
                toLang = TextTranslatorLanguage.ENGLISH,
                releaseAfterOcr = false,
                closeInpaintAfterRun = false,
            )

            // 4. Medium 15p Color Manhwa/Comic — WARM
            timings += translator.benchmarkChapterDirectory(
                scenario = "medium_15p_manhwa_color_warm",
                chapterId = -91004L,
                mangaTitle = medCtx.mangaTitle,
                chapterName = medCtx.chapterName,
                imageFiles = medium15,
                outputFile = File(scratchRoot, "out_medium_15p.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.ENGLISH,
                toLang = TextTranslatorLanguage.PORTUGUESE,
                releaseAfterOcr = false,
                closeInpaintAfterRun = false,
            )

            // 5. Long 24p Mixed Manga — WARM
            timings += translator.benchmarkChapterDirectory(
                scenario = "long_24p_manga_mixed_warm",
                chapterId = -91005L,
                mangaTitle = longCtx.mangaTitle,
                chapterName = longCtx.chapterName,
                imageFiles = mixed24,
                outputFile = File(scratchRoot, "out_long_24p.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.JAPANESE,
                toLang = TextTranslatorLanguage.ENGLISH,
                releaseAfterOcr = false,
                closeInpaintAfterRun = false,
            )

            // 6. Tall Webtoon Strip (>= 4800px) — WARM
            timings += translator.benchmarkChapterDirectory(
                scenario = "tall_webtoon_4800px_warm",
                chapterId = -91006L,
                mangaTitle = tallCtx.mangaTitle,
                chapterName = tallCtx.chapterName,
                imageFiles = tallWebtoon,
                outputFile = File(scratchRoot, "out_tall_webtoon.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.ENGLISH,
                toLang = TextTranslatorLanguage.PORTUGUESE,
                releaseAfterOcr = false,
                closeInpaintAfterRun = false,
            )

            // 7. Sparse 3p — WARM
            timings += translator.benchmarkChapterDirectory(
                scenario = "sparse_3p_warm",
                chapterId = -91007L,
                mangaTitle = sparseCtx.mangaTitle,
                chapterName = sparseCtx.chapterName,
                imageFiles = sparse3,
                outputFile = File(scratchRoot, "out_sparse_3p.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.ENGLISH,
                toLang = TextTranslatorLanguage.PORTUGUESE,
                releaseAfterOcr = false,
                closeInpaintAfterRun = false,
            )

            // 8. Dense 3p — WARM
            timings += translator.benchmarkChapterDirectory(
                scenario = "dense_3p_warm",
                chapterId = -91008L,
                mangaTitle = denseCtx.mangaTitle,
                chapterName = denseCtx.chapterName,
                imageFiles = dense3,
                outputFile = File(scratchRoot, "out_dense_3p.json"),
                ocrType = OcrEngineType.AUTO_SMART,
                fromLang = TextRecognizerLanguage.ENGLISH,
                toLang = TextTranslatorLanguage.PORTUGUESE,
                releaseAfterOcr = true,
                closeInpaintAfterRun = true,
            )

            listOf(shortCtx, medCtx, longCtx, tallCtx, sparseCtx, denseCtx).forEach {
                TranslationCache.clearForContext(it)
            }
        } finally {
            translator.releaseEnginesForBenchmark()
            preferences.translationEngine().set(savedEngine)
            preferences.translationFallbackEngine().set(savedFallback)
            preferences.translationStrictOfflineMode().set(savedStrictOffline)
            preferences.hybridInpainting().set(savedHybridCv)
            preferences.inpainterAot().set(savedAot)
            scratchRoot.deleteRecursively()
        }

        val scenariosJson = JSONArray()
        timings.forEach { t ->
            scenariosJson.put(
                JSONObject()
                    .put("scenario", t.scenario)
                    .put("ocrEngine", t.ocrEngine)
                    .put("translatorEngine", t.translatorEngine)
                    .put("pagesCount", t.pagesCount)
                    .put("translatedPagesCount", t.translatedPagesCount)
                    .put("totalBlocksCount", t.totalBlocksCount)
                    .put("translatableBlocksCount", t.translatableBlocksCount)
                    .put("inpaintedBlocksCount", t.inpaintedBlocksCount)
                    .put("outputBytes", t.outputBytes)
                    .put("ocrInitMs", t.ocrInitMs)
                    .put("ocrRecognizeMs", t.ocrRecognizeMs)
                    .put("bubbleAnalysisMs", t.bubbleAnalysisMs)
                    .put("queueAndCacheIoMs", t.queueAndCacheIoMs)
                    .put("textTranslationMs", t.textTranslationMs)
                    .put("groupingAndLayoutMs", t.groupingAndLayoutMs)
                    .put("inpaintAotMs", t.inpaintAotMs)
                    .put("inpaintOpenCvMs", t.inpaintOpenCvMs)
                    .put("fileWriteMs", t.fileWriteMs)
                    .put("totalChapterMs", t.totalChapterMs),
            )
        }

        val report = JSONObject()
            .put("packageName", context.packageName)
            .put("mlKitModelSetupMs", mlKitModelSetupMs)
            .put("scenarios", scenariosJson)

        val outFile = File(outDir, outFileName)
        outFile.writeText(report.toString(2))
        logcat(LogPriority.INFO) { "[NoxSpeedBench] Wrote benchmark report to ${outFile.absolutePath}" }
        outFile
    }
}
