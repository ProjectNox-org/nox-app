package eu.kanade.translation.benchmark

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.download.DownloadProvider
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.source.AndroidSourceManager
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.extension.novel.download.NovelDownloadManager
import eu.kanade.tachiyomi.extension.novel.translation.NovelLanguageDetector
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslator
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.translation.AutoTranslateDownloadPolicy
import eu.kanade.translation.ChapterTranslator
import eu.kanade.translation.OcrChapterCheckpointStore
import eu.kanade.translation.TranslationConcurrencyController
import eu.kanade.translation.TranslationManager
import eu.kanade.translation.TranslationRequestOrigin
import eu.kanade.translation.data.TranslationProvider
import eu.kanade.translation.memory.TranslationCache
import eu.kanade.translation.model.Translation
import eu.kanade.translation.model.TranslationStage
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.GoogleTranslateRateLimiter
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TextTranslators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.core.common.util.system.logcat
import tachiyomi.data.Database
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Debug-only end-to-end validation harness for:
 * 1) Real 5-chapter + consecutive live Google Translate validation (`mode = "5chapters"`).
 * 2) In-app determinate translation progress UI demonstration (`mode = "progress_demo"`).
 * 3) Clean teardown (`mode = "cleanup"`).
 */
object GoogleTranslateE2eHarness {

    private const val SOURCE_ID_GOOGLE_E2E = 918273645099L
    private const val MANGA_URL_GOOGLE = "/e2e/google5ch/series"
    private const val MANGA_URL_PROGRESS = "/e2e/progressdemo/series"
    private const val MANGA_URL_BG = "/e2e/bgresilience/series"
    private const val MANGA_URL_NOVEL = "/e2e/novele2e/series"
    private const val PREF_FILE = "nox_google_e2e_harness_state"

    @Volatile
    var lastLaunchedNovelChapterId: Long? = null

    private data class ChapterSpec(
        val key: String,
        val title: String,
        val pageCount: Int,
        val number: Double,
        val consecutiveBatch: Boolean = false,
    )

    private val CHAPTER_SPECS = listOf(
        ChapterSpec("ch01_6p", "Chapter 1", 6, 1.0),
        ChapterSpec("ch02_12p", "Chapter 2", 12, 2.0),
        ChapterSpec("ch03_18p", "Chapter 3", 18, 3.0),
        ChapterSpec("ch04_24p", "Chapter 4", 24, 4.0),
        ChapterSpec("ch05_40p", "Chapter 5", 40, 5.0),
        ChapterSpec("ch06_10p_consec", "Chapter 6", 10, 6.0, consecutiveBatch = true),
    )

    private val SUBJECTS = listOf(
        "The vanguard", "Commander Jin", "Every hunter", "The shadow", "My sister",
        "That gatekeeper", "Our guild", "The ancient dragon", "Her dagger", "The signal",
    )
    private val VERBS = listOf(
        "crossed the eastern ridge", "sealed the crumbling gate", "found the hidden key",
        "heard footsteps behind us", "broke the silver barrier", "checked the northern bridge",
        "called for backup right now", "lit the watchtower beacon", "dodged the falling stones",
        "unlocked the secret vault",
    )
    private val SECOND_LINES = listOf(
        "Stay alert until dawn arrives.",
        "Do not let them surround our flank.",
        "We only have one chance to escape.",
        "Hold this position at all costs.",
        "Follow my lead through the corridor.",
        "Tell the others we made it safely.",
        "Keep moving before the storm hits.",
        "Nobody leaves this room tonight.",
    )

    private class ControlledSource(
        override val id: Long,
        override val lang: String,
        override val name: String,
        override val baseUrl: String,
        private val pagesByChapterUrl: Map<String, List<String>>,
    ) : HttpSource() {
        override val supportsLatest: Boolean = false
        override val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()

        override suspend fun getPopularManga(page: Int): MangasPage = MangasPage(emptyList(), false)
        override suspend fun getLatestUpdates(page: Int): MangasPage = MangasPage(emptyList(), false)
        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
            MangasPage(emptyList(), false)

        override suspend fun getPageList(chapter: SChapter): List<Page> {
            return pagesByChapterUrl[chapter.url].orEmpty().mapIndexed { idx, imgUrl ->
                Page(index = idx, url = imgUrl, imageUrl = imgUrl)
            }
        }

        override fun imageRequest(page: Page): Request = Request.Builder().url(page.imageUrl!!).build()
    }

    private class LoopbackImageServer(
        private val routes: Map<String, ByteArray>,
    ) {
        private val running = AtomicBoolean(true)
        private val serverSocket = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = serverSocket.localPort

        private val acceptThread = Thread({
            while (running.get()) {
                val sock: Socket = try {
                    serverSocket.accept()
                } catch (_: Throwable) {
                    break
                }
                Thread({
                    sock.use { client ->
                        runCatching {
                            val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                            val reqLine = reader.readLine() ?: return@use
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                            }
                            val path = reqLine.split(' ').getOrNull(1)?.substringBefore('?') ?: "/"
                            val payload = routes[path]
                            val out = client.getOutputStream()
                            if (payload != null) {
                                val headers = buildString {
                                    append("HTTP/1.1 200 OK\r\n")
                                    append("Content-Type: image/png\r\n")
                                    append("Content-Length: ${payload.size}\r\n")
                                    append("Connection: close\r\n\r\n")
                                }.toByteArray()
                                out.write(headers)
                                out.write(payload)
                            } else {
                                val notFound = "Not Found".toByteArray()
                                val headers = buildString {
                                    append("HTTP/1.1 404 Not Found\r\n")
                                    append("Content-Length: ${notFound.size}\r\n")
                                    append("Connection: close\r\n\r\n")
                                }.toByteArray()
                                out.write(headers)
                                out.write(notFound)
                            }
                            out.flush()
                        }
                    }
                }, "nox-ge2e-http").apply { isDaemon = true }.start()
            }
        }, "nox-ge2e-accept").apply { isDaemon = true }

        fun start() = acceptThread.start()
        fun stop() {
            running.set(false)
            runCatching { serverSocket.close() }
        }
    }

    suspend fun run(
        context: Context,
        mode: String,
        outDirPath: String? = null,
        openUi: Boolean = false,
    ): Long? = withContext(Dispatchers.IO) {
        when (mode) {
            "cleanup" -> {
                cleanup(context)
                null
            }
            "progress_demo" -> runProgressDemo(context)
            "progress_reopen" -> {
                val mangaRepo = Injekt.get<MangaRepository>()
                mangaRepo.getMangaByUrlAndSourceId(MANGA_URL_PROGRESS, SOURCE_ID_GOOGLE_E2E)?.id
            }
            "concurrency_sweep" -> {
                runConcurrencySweep(context, outDirPath)
                null
            }
            "bg_resilience" -> {
                runBgResilienceValidation(context, outDirPath)
                null
            }
            "novel_e2e" -> runNovelE2eValidation(context, outDirPath, openUi)
            else -> {
                runFiveChaptersValidation(context, outDirPath, openUi)
                null
            }
        }
    }

    private suspend fun runFiveChaptersValidation(
        context: Context,
        outDirPath: String?,
        openReader: Boolean,
    ) {
        val extRoot = context.getExternalFilesDir(null)
        val outDir = (if (!outDirPath.isNullOrBlank()) File(outDirPath) else File(extRoot, "ocr-benchmark-results")).apply {
            mkdirs()
        }
        val statePrefs = context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
        val routes = LinkedHashMap<String, ByteArray>(120)
        CHAPTER_SPECS.forEachIndexed { chIdx, spec ->
            for (p in 0 until spec.pageCount) {
                routes["/${spec.key}/p_$p.png"] = renderDialoguePageBytes(chIdx, p)
            }
        }
        val server = LoopbackImageServer(routes).apply { start() }
        val baseUrl = "http://127.0.0.1:${server.port}"
        val pageMap = CHAPTER_SPECS.associate { spec ->
            "/e2e/google5ch/${spec.key}" to (0 until spec.pageCount).map { "$baseUrl/${spec.key}/p_$it.png" }
        }
        val source = ControlledSource(
            id = SOURCE_ID_GOOGLE_E2E,
            lang = "en",
            name = "ProjectNox Google E2E",
            baseUrl = baseUrl,
            pagesByChapterUrl = pageMap,
        )

        val sourceManager = Injekt.get<SourceManager>() as AndroidSourceManager
        val downloadManager = Injekt.get<DownloadManager>()
        val translationManager = Injekt.get<TranslationManager>()
        val translationProvider = Injekt.get<TranslationProvider>()
        val translationPrefs = Injekt.get<TranslationPreferences>()
        val mangaRepo = Injekt.get<MangaRepository>()
        val chapterRepo = Injekt.get<ChapterRepository>()

        val origEngine = translationPrefs.translationEngine().get()
        val origFallback = translationPrefs.translationFallbackEngine().get()
        val origConsent = translationPrefs.onlineTranslationConsentGranted().get()
        val origAutoDl = translationPrefs.autoTranslateAfterDownload().get()
        val origWifi = translationPrefs.autoTranslateOnlyWifi().get()
        val origCharging = translationPrefs.autoTranslateOnlyCharging().get()
        val origOcr = translationPrefs.ocrEngine().get()
        val origFrom = translationPrefs.translateFromLanguage().get()
        val origTo = translationPrefs.translateToLanguage().get()
        val origAot = translationPrefs.inpainterAot().get()
        val origHybrid = translationPrefs.hybridInpainting().get()

        statePrefs.edit()
            .putInt("orig_engine", origEngine)
            .putInt("orig_fallback", origFallback)
            .putBoolean("orig_consent", origConsent)
            .putBoolean("orig_auto_dl", origAutoDl)
            .putBoolean("orig_wifi", origWifi)
            .putBoolean("orig_charging", origCharging)
            .putInt("orig_ocr", origOcr)
            .putString("orig_from", origFrom)
            .putString("orig_to", origTo)
            .putBoolean("orig_aot", origAot)
            .putBoolean("orig_hybrid", origHybrid)
            .apply()

        val report = JSONObject().put("timestamp", System.currentTimeMillis())
        val chapterResults = JSONArray()
        var readerMangaId: Long? = null
        var readerChapterId: Long? = null

        try {
            sourceManager.registerTemporaryDebugSource(source)

            // Disable background auto-translate so we control exact download vs translation timings per chapter.
            translationPrefs.autoTranslateAfterDownload().set(false)
            translationPrefs.autoTranslateOnlyWifi().set(false)
            translationPrefs.autoTranslateOnlyCharging().set(false)
            translationPrefs.ocrEngine().set(OcrEngineType.ML_KIT.preferenceValue)
            translationPrefs.translationEngine().set(TextTranslators.GOOGLE.ordinal)
            translationPrefs.translationFallbackEngine().set(0) // NONE: never mask Google errors!
            translationPrefs.onlineTranslationConsentGranted().set(true)
            translationPrefs.translateFromLanguage().set("ENGLISH")
            translationPrefs.translateToLanguage().set("PORTUGUESE")
            translationPrefs.inpainterAot().set(false)
            translationPrefs.hybridInpainting().set(true)

            val existingManga = mangaRepo.getMangaByUrlAndSourceId(MANGA_URL_GOOGLE, SOURCE_ID_GOOGLE_E2E)
            if (existingManga != null) {
                translationManager.deleteManga(existingManga, source, removeQueued = true)
                downloadManager.deleteManga(existingManga, source, removeQueued = true)
                delay(500)
            }

            val savedManga = existingManga ?: mangaRepo.insertNetworkManga(
                listOf(
                    Manga.create().copy(
                        source = SOURCE_ID_GOOGLE_E2E,
                        url = MANGA_URL_GOOGLE,
                        title = "Solo Leveling E2E Test",
                        favorite = false,
                        initialized = true,
                    ),
                ),
            ).first()

            val chapterEntities = CHAPTER_SPECS.mapIndexed { idx, spec ->
                val chUrl = "/e2e/google5ch/${spec.key}"
                chapterRepo.getChapterByUrlAndMangaId(chUrl, savedManga.id) ?: chapterRepo.addAll(
                    listOf(
                        Chapter.create().copy(
                            mangaId = savedManga.id,
                            url = chUrl,
                            name = spec.title,
                            chapterNumber = spec.number,
                            sourceOrder = idx.toLong(),
                        ),
                    ),
                ).first()
            }

            val downloadProvider = Injekt.get<DownloadProvider>()
            // Step A: Download all 6 chapters completely via real DownloadManager
            downloadManager.downloadChapters(savedManga, chapterEntities, autoStart = true)
            delay(500)
            val dlDeadline = System.currentTimeMillis() + 120_000L
            while (System.currentTimeMillis() < dlDeadline) {
                val allDirsReady = CHAPTER_SPECS.indices.all { idx ->
                    val ch = chapterEntities[idx]
                    val spec = CHAPTER_SPECS[idx]
                    val dir = downloadProvider.findChapterDir(ch.name, ch.scanlator, ch.url, savedManga.title, source)
                    val filesCount = dir?.listFiles()?.count { it.name?.endsWith(".png") == true || it.name?.endsWith(".jpg") == true } ?: 0
                    val qStatus = downloadManager.getQueuedDownloadOrNull(ch.id)?.status
                    filesCount >= spec.pageCount && (qStatus == null || qStatus == Download.State.DOWNLOADED)
                }
                if (allDirsReady && !downloadManager.isRunning) break
                delay(250)
            }

            // Step B: Translate chapters 1..5 individually + chapter 6 right after
            for ((idx, spec) in CHAPTER_SPECS.withIndex()) {
                val ch = chapterEntities[idx]
                TranslationCache.clearForContext(ComicTranslationContext(savedManga.title, ch.name))

                val beforeSnap = GoogleTranslateRateLimiter.snapshot()
                val tStart = System.currentTimeMillis()
                var sawWaitingTranslator = false
                translationManager.translateChapter(savedManga, ch, TranslationRequestOrigin.USER_ACTION)

                val chDeadline = System.currentTimeMillis() + 180_000L
                while (System.currentTimeMillis() < chDeadline) {
                    val qItem = translationManager.getQueuedTranslationOrNull(ch.id)
                    if (qItem?.progress?.stage == TranslationStage.WAITING_TRANSLATOR) {
                        sawWaitingTranslator = true
                    }
                    val st = translationManager.getChapterTranslationStatus(
                        ch.id,
                        ch.name,
                        ch.scanlator,
                        savedManga.title,
                        SOURCE_ID_GOOGLE_E2E,
                    )
                    if (st == Translation.State.TRANSLATED || st == Translation.State.ERROR) {
                        break
                    }
                    delay(300)
                }

                val totalMs = System.currentTimeMillis() - tStart
                val afterSnap = GoogleTranslateRateLimiter.snapshot()
                val transFile = translationProvider.findTranslationFile(ch.name, ch.scanlator, savedManga.title, source)
                val rawJson = transFile?.takeIf { it.exists() }?.openInputStream()?.bufferedReader()?.use { it.readText() }.orEmpty()
                val parsedRoot = runCatching { JSONObject(rawJson) }.getOrNull()
                val pagesObj = parsedRoot?.optJSONObject("pages") ?: parsedRoot

                var ocrRecognizedBlocks = 0
                var translatedBlocks = 0
                var translatedPages = 0
                val samples = JSONArray()
                pagesObj?.keys()?.forEach { pName ->
                    val pObj = pagesObj.optJSONObject(pName) ?: return@forEach
                    val arr = pObj.optJSONArray("blocks") ?: JSONArray()
                    ocrRecognizedBlocks += arr.length()
                    var pageHasTrans = false
                    for (bi in 0 until arr.length()) {
                        val b = arr.getJSONObject(bi)
                        val tr = b.optString("translation")
                        if (tr.isNotBlank()) {
                            translatedBlocks++
                            pageHasTrans = true
                            if (samples.length() < 4) {
                                samples.put(
                                    JSONObject()
                                        .put("page", pName)
                                        .put("source", b.optString("text"))
                                        .put("translated", tr),
                                )
                            }
                        }
                    }
                    if (pageHasTrans) translatedPages++
                }

                val qItemAfter = translationManager.getQueuedTranslationOrNull(ch.id)
                val finalStatus = translationManager.getChapterTranslationStatus(
                    ch.id,
                    ch.name,
                    ch.scanlator,
                    savedManga.title,
                    SOURCE_ID_GOOGLE_E2E,
                )

                chapterResults.put(
                    JSONObject()
                        .put("key", spec.key)
                        .put("chapterName", ch.name)
                        .put("consecutiveBatch", spec.consecutiveBatch)
                        .put("totalPages", spec.pageCount)
                        .put("ocrRecognizedBlocks", ocrRecognizedBlocks)
                        .put("translatedBlocks", translatedBlocks)
                        .put("httpRequests", afterSnap.totalRequests - beforeSnap.totalRequests)
                        .put("http200", afterSnap.http200 - beforeSnap.http200)
                        .put("http429", afterSnap.http429 - beforeSnap.http429)
                        .put("http302Sorry", afterSnap.http302Sorry - beforeSnap.http302Sorry)
                        .put("otherErrors", afterSnap.otherErrors - beforeSnap.otherErrors)
                        .put("totalTimeMs", totalMs)
                        .put("rateLimitWaitMs", afterSnap.rateLimitWaitMs - beforeSnap.rateLimitWaitMs)
                        .put("translatedPages", translatedPages)
                        .put("outputBytes", transFile?.length() ?: 0L)
                        .put("finalStatus", finalStatus.name)
                        .put("sawWaitingTranslator", sawWaitingTranslator)
                        .put("errorDetail", qItemAfter?.progress?.detailMessage ?: JSONObject.NULL)
                        .put("sampleTranslations", samples),
                )

                if (idx == 0 && finalStatus == Translation.State.TRANSLATED) {
                    readerMangaId = savedManga.id
                    readerChapterId = ch.id
                }
            }

            val allTranslated = (0 until CHAPTER_SPECS.size).all { idx ->
                val chResult = chapterResults.getJSONObject(idx)
                chResult.optString("finalStatus") == "TRANSLATED" &&
                    chResult.optInt("translatedPages") == chResult.optInt("totalPages") &&
                    chResult.optInt("translatedBlocks") > 0
            }
            report.put("status", if (allTranslated) "APROVADO" else "REPROVADO")
            report.put("endpoint", "https://translate.googleapis.com/translate_a/single?client=at")
            report.put("chapters", chapterResults)

            if (openReader && readerMangaId != null && readerChapterId != null) {
                withContext(Dispatchers.Main) {
                    val intent = ReaderActivity.newIntent(context, readerMangaId!!, readerChapterId!!).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
        } catch (err: Throwable) {
            report.put("status", "REPROVADO").put("error", "${err::class.simpleName}: ${err.message}")
            logcat(LogPriority.ERROR, err) { "[NoxGoogleE2E] Failed" }
        } finally {
            server.stop()
            if (!openReader) {
                translationPrefs.translationEngine().set(origEngine)
                translationPrefs.translationFallbackEngine().set(origFallback)
                translationPrefs.onlineTranslationConsentGranted().set(origConsent)
                translationPrefs.autoTranslateAfterDownload().set(origAutoDl)
                translationPrefs.autoTranslateOnlyWifi().set(origWifi)
                translationPrefs.autoTranslateOnlyCharging().set(origCharging)
                translationPrefs.ocrEngine().set(origOcr)
                translationPrefs.translateFromLanguage().set(origFrom)
                translationPrefs.translateToLanguage().set(origTo)
                translationPrefs.inpainterAot().set(origAot)
                translationPrefs.hybridInpainting().set(origHybrid)
            }
        }

        val outFile = File(outDir, "google_e2e_5chapters.json")
        outFile.writeText(report.toString(2))
        logcat(LogPriority.INFO) { "[NoxGoogleE2E] Wrote ${outFile.absolutePath}" }
    }

    private suspend fun runProgressDemo(context: Context): Long {
        val sourceManager = Injekt.get<SourceManager>() as AndroidSourceManager
        val downloadProvider = Injekt.get<DownloadProvider>()
        val translationManager = Injekt.get<TranslationManager>()
        val mangaRepo = Injekt.get<MangaRepository>()
        val chapterRepo = Injekt.get<ChapterRepository>()

        val baseUrl = "http://127.0.0.1:1"
        val source = sourceManager.get(SOURCE_ID_GOOGLE_E2E) as? ControlledSource ?: ControlledSource(
            id = SOURCE_ID_GOOGLE_E2E,
            lang = "en",
            name = "ProjectNox Progress Demo",
            baseUrl = baseUrl,
            pagesByChapterUrl = emptyMap(),
        ).also { sourceManager.registerTemporaryDebugSource(it) }

        val manga = mangaRepo.getMangaByUrlAndSourceId(MANGA_URL_PROGRESS, SOURCE_ID_GOOGLE_E2E)
            ?: mangaRepo.insertNetworkManga(
                listOf(
                    Manga.create().copy(
                        source = SOURCE_ID_GOOGLE_E2E,
                        url = MANGA_URL_PROGRESS,
                        title = "Solo Leveling (Progresso)",
                        favorite = false,
                        initialized = true,
                    ),
                ),
            ).first()

        val chapterTitles = listOf(
            "Capítulo 206 — Concluído",
            "Capítulo 205 — Aguardando Google",
            "Capítulo 204 — Finalizando",
            "Capítulo 203 — Traduzindo",
            "Capítulo 202 — Reconhecendo OCR",
            "Capítulo 201 — Na fila",
        )
        val chapters = chapterTitles.mapIndexed { idx, name ->
            val url = "/e2e/progressdemo/ch_${6 - idx}"
            chapterRepo.getChapterByUrlAndMangaId(url, manga.id) ?: chapterRepo.addAll(
                listOf(
                    Chapter.create().copy(
                        mangaId = manga.id,
                        url = url,
                        name = name,
                        chapterNumber = (6 - idx).toDouble(),
                        sourceOrder = idx.toLong(),
                    ),
                ),
            ).first()
        }

        // Create minimal download directories + update DownloadCache so MangaViewModel sets downloadState = DOWNLOADED
        val downloadCache = Injekt.get<eu.kanade.tachiyomi.data.download.DownloadCache>()
        val translationProvider = Injekt.get<TranslationProvider>()
        val mangaDir = downloadProvider.getMangaDir(manga.title, source).getOrNull()
        chapters.forEachIndexed { idx, ch ->
            val dirName = downloadProvider.getChapterDirName(ch.name, ch.scanlator, ch.url)
            val dir = downloadProvider.findChapterDir(ch.name, ch.scanlator, ch.url, manga.title, source)
                ?: mangaDir?.createDirectory(dirName)
            if (dir != null && dir.findFile("01.png") == null) {
                dir.createFile("01.png")?.openOutputStream()?.use { out: java.io.OutputStream ->
                    out.write(renderDialoguePageBytes(0, 0))
                }
            }
            if (mangaDir != null) {
                downloadCache.addChapter(dirName, mangaDir, manga)
            }
            if (idx == 0) {
                val transDir = translationProvider.getMangaDir(manga.title, source)
                val transName = translationProvider.getTranslationFileName(ch.name, ch.scanlator)
                if (transDir.findFile(transName) == null) {
                    transDir.createFile(transName)?.openOutputStream()?.use { out: java.io.OutputStream ->
                        out.write("""{"pages":{}}""".toByteArray())
                    }
                }
            }
        }

        val resumeAt = System.currentTimeMillis() + 3 * 60_000L
        translationManager.stageProgressDemoEntries(
            manga = manga,
            source = source,
            chapters = chapters,
            stageSpecs = listOf(
                Triple(Translation.State.TRANSLATED, TranslationStage.COMPLETED, Triple(43, 43, null)),
                Triple(Translation.State.QUEUE, TranslationStage.WAITING_TRANSLATOR, Triple(28, 43, resumeAt)),
                Triple(Translation.State.TRANSLATING, TranslationStage.FINALIZING, Triple(40, 43, null)),
                Triple(Translation.State.TRANSLATING, TranslationStage.TRANSLATING, Triple(28, 43, null)),
                Triple(Translation.State.TRANSLATING, TranslationStage.RECOGNIZING_TEXT, Triple(12, 43, null)),
                Triple(Translation.State.QUEUE, TranslationStage.QUEUED, Triple(0, 43, null)),
            ),
        )
        return manga.id
    }

    suspend fun cleanup(context: Context) = withContext(Dispatchers.IO) {
        val sourceManager = Injekt.get<SourceManager>() as AndroidSourceManager
        val downloadManager = Injekt.get<DownloadManager>()
        val translationManager = Injekt.get<TranslationManager>()
        val translationPrefs = Injekt.get<TranslationPreferences>()
        val mangaRepo = Injekt.get<MangaRepository>()
        val chapterRepo = Injekt.get<ChapterRepository>()
        val database = Injekt.get<Database>()
        val statePrefs = context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
        val stubSource = sourceManager.getOrStub(SOURCE_ID_GOOGLE_E2E)

        runCatching {
            listOf(MANGA_URL_GOOGLE, MANGA_URL_PROGRESS, MANGA_URL_BG, MANGA_URL_NOVEL).forEach { mUrl ->
                val m = mangaRepo.getMangaByUrlAndSourceId(mUrl, SOURCE_ID_GOOGLE_E2E)
                if (m != null) {
                    translationManager.deleteManga(m, stubSource, removeQueued = true)
                    downloadManager.deleteManga(m, stubSource, removeQueued = true)
                    NovelDownloadManager.deleteManga(m.id)
                    val chs = chapterRepo.getChapterByMangaId(m.id)
                    if (chs.isNotEmpty()) chapterRepo.removeChaptersWithIds(chs.map { it.id })
                }
            }
            database.mangasQueries.deleteNonLibraryManga(
                sourceIds = listOf(SOURCE_ID_GOOGLE_E2E),
                keepReadManga = 0L,
            )
        }
        sourceManager.unregisterTemporaryDebugSource(SOURCE_ID_GOOGLE_E2E)

        if (statePrefs.contains("orig_engine")) {
            translationPrefs.translationEngine().set(statePrefs.getInt("orig_engine", 1))
            translationPrefs.translationFallbackEngine().set(statePrefs.getInt("orig_fallback", 1))
            translationPrefs.onlineTranslationConsentGranted().set(statePrefs.getBoolean("orig_consent", false))
            translationPrefs.autoTranslateAfterDownload().set(statePrefs.getBoolean("orig_auto_dl", true))
            translationPrefs.autoTranslateOnlyWifi().set(statePrefs.getBoolean("orig_wifi", false))
            translationPrefs.autoTranslateOnlyCharging().set(statePrefs.getBoolean("orig_charging", false))
            translationPrefs.ocrEngine().set(statePrefs.getInt("orig_ocr", 0))
            translationPrefs.translateFromLanguage().set(statePrefs.getString("orig_from", "AUTO") ?: "AUTO")
            translationPrefs.translateToLanguage().set(statePrefs.getString("orig_to", "PORTUGUESE") ?: "PORTUGUESE")
            translationPrefs.inpainterAot().set(statePrefs.getBoolean("orig_aot", true))
            translationPrefs.hybridInpainting().set(statePrefs.getBoolean("orig_hybrid", true))
            statePrefs.edit().clear().apply()
        }
    }

    private fun renderDialoguePageBytes(chapterIdx: Int, pageIdx: Int): ByteArray {
        val w = 960
        val h = 1360
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(245, 245, 245))
        val framePaint = Paint().apply { color = Color.rgb(35, 38, 48); style = Paint.Style.STROKE; strokeWidth = 6f }
        canvas.drawRect(36f, 36f, w - 36f, h - 36f, framePaint)

        fun drawBalloon(rect: RectF, text: String) {
            canvas.drawOval(rect, Paint().apply { color = Color.WHITE; style = Paint.Style.FILL; isAntiAlias = true })
            canvas.drawOval(rect, Paint().apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = 4f; isAntiAlias = true })
            val p = Paint().apply {
                color = Color.BLACK
                textSize = 30f
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
            }
            val words = text.split(' ')
            val mid = (words.size + 1) / 2
            val l1 = words.take(mid).joinToString(" ")
            val l2 = words.drop(mid).joinToString(" ")
            canvas.drawText(l1, rect.centerX(), rect.centerY() - 10f, p)
            if (l2.isNotBlank()) canvas.drawText(l2, rect.centerX(), rect.centerY() + 34f, p)
        }

        val subj = SUBJECTS[(chapterIdx * 3 + pageIdx) % SUBJECTS.size]
        val verb = VERBS[(chapterIdx * 5 + pageIdx) % VERBS.size]
        val line1 = "$subj $verb on sector ${chapterIdx + 1} stage ${pageIdx + 1}!"
        val line2 = "${SECOND_LINES[(chapterIdx + pageIdx) % SECOND_LINES.size]} Check unit ${chapterIdx * 100 + pageIdx + 1}."

        drawBalloon(RectF(80f, 120f, 880f, 390f), line1)
        drawBalloon(RectF(90f, 760f, 870f, 1030f), line2)
        return ByteArrayOutputStream().use { bos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, bos)
            bmp.recycle()
            bos.toByteArray()
        }
    }

    private suspend fun runConcurrencySweep(
        context: Context,
        outDirPath: String?,
    ) {
        val extRoot = context.getExternalFilesDir(null)
        val outDir = (if (!outDirPath.isNullOrBlank()) File(outDirPath) else File(extRoot, "ocr-benchmark-results")).apply {
            mkdirs()
        }
        val translationPrefs = Injekt.get<TranslationPreferences>()
        val translationProvider = Injekt.get<TranslationProvider>()
        val origEngine = translationPrefs.translationEngine().get()
        val origFallback = translationPrefs.translationFallbackEngine().get()
        val origAot = translationPrefs.inpainterAot().get()
        val origHybrid = translationPrefs.hybridInpainting().get()
        val scratchSrc = File(context.cacheDir, "nox_sweep_pages").apply {
            deleteRecursively()
            mkdirs()
        }
        val imageFiles = (0 until 10).map { pIdx ->
            File(scratchSrc, "${(pIdx + 1).toString().padStart(3, '0')}.png").apply {
                writeBytes(renderDialoguePageBytes(9, pIdx))
            }
        }
        val chapterTranslator = ChapterTranslator(context, translationProvider, fileMutex = Mutex())
        val levels = listOf(1, 2, 4, 6, 8, 10, 12)
        val results = JSONArray()
        try {
            translationPrefs.translationEngine().set(TextTranslators.MLKIT.ordinal)
            translationPrefs.translationFallbackEngine().set(0)
            translationPrefs.inpainterAot().set(false)
            translationPrefs.hybridInpainting().set(true)

            levels.forEachIndexed { idx, level ->
                val outFile = File(scratchSrc, "out_sweep_$level.json")
                TranslationCache.clearForContext(ComicTranslationContext("SweepTest", "Sweep p=$level"))
                System.gc()
                val snapBefore = TranslationConcurrencyController.captureSnapshot(context)
                val pssBefore = android.os.Debug.getPss()
                val timings = chapterTranslator.benchmarkChapterDirectory(
                    scenario = "sweep_p$level",
                    chapterId = -90_000L - idx,
                    mangaTitle = "SweepTest",
                    chapterName = "Sweep p=$level",
                    imageFiles = imageFiles,
                    outputFile = outFile,
                    ocrType = OcrEngineType.AUTO_SMART,
                    fromLang = TextRecognizerLanguage.ENGLISH,
                    toLang = TextTranslatorLanguage.PORTUGUESE,
                    releaseAfterOcr = true,
                    closeInpaintAfterRun = true,
                    overrideParallelPages = level,
                )
                val snapAfter = TranslationConcurrencyController.captureSnapshot(context)
                val pssAfter = android.os.Debug.getPss()
                results.put(
                    JSONObject()
                        .put("parallelLevel", level)
                        .put("effectivePermitsObserved", TranslationConcurrencyController.computeSafePermits(level, snapAfter))
                        .put("totalChapterMs", timings.totalChapterMs)
                        .put("ocrRecognizeMs", timings.ocrRecognizeMs)
                        .put("bubbleAnalysisMs", timings.bubbleAnalysisMs)
                        .put("groupingAndLayoutMs", timings.groupingAndLayoutMs)
                        .put("inpaintOpenCvMs", timings.inpaintOpenCvMs)
                        .put("textTranslationMs", timings.textTranslationMs)
                        .put("pssKbBefore", pssBefore)
                        .put("pssKbAfter", pssAfter)
                        .put("availMemMbBefore", snapBefore.availMemBytes / (1024L * 1024L))
                        .put("availMemMbAfter", snapAfter.availMemBytes / (1024L * 1024L))
                        .put("thermalStatus", snapAfter.thermalStatus)
                        .put("translatedPages", timings.translatedPagesCount),
                )
                outFile.delete()
            }

            val finalReport = JSONObject()
                .put("timestamp", System.currentTimeMillis())
                .put("recommendedAutoParallel", TranslationConcurrencyController.recommendedAutoParallelPages(context))
                .put("cpuCores", Runtime.getRuntime().availableProcessors())
                .put("totalMemMb", TranslationConcurrencyController.captureSnapshot(context).totalMemBytes / (1024L * 1024L))
                .put("levels", results)
            File(outDir, "concurrency_sweep_v19.json").writeText(finalReport.toString(2))
        } finally {
            runCatching { chapterTranslator.releaseEnginesForBenchmark() }
            scratchSrc.deleteRecursively()
            translationPrefs.translationEngine().set(origEngine)
            translationPrefs.translationFallbackEngine().set(origFallback)
            translationPrefs.inpainterAot().set(origAot)
            translationPrefs.hybridInpainting().set(origHybrid)
        }
    }

    private suspend fun runBgResilienceValidation(
        context: Context,
        outDirPath: String?,
    ) {
        val extRoot = context.getExternalFilesDir(null)
        val outDir = (if (!outDirPath.isNullOrBlank()) File(outDirPath) else File(extRoot, "ocr-benchmark-results")).apply {
            mkdirs()
        }
        val sourceManager = Injekt.get<SourceManager>() as AndroidSourceManager
        val downloadManager = Injekt.get<DownloadManager>()
        val translationManager = Injekt.get<TranslationManager>()
        val translationPrefs = Injekt.get<TranslationPreferences>()
        val mangaRepo = Injekt.get<MangaRepository>()
        val chapterRepo = Injekt.get<ChapterRepository>()

        val origEngine = translationPrefs.translationEngine().get()
        val origAutoDl = translationPrefs.autoTranslateAfterDownload().get()
        val origFrom = translationPrefs.translateFromLanguage().get()
        val origTo = translationPrefs.translateToLanguage().get()
        val origParallel = translationPrefs.autoTranslateMaxParallelPages().get()
        val origOnlyWifi = translationPrefs.autoTranslateOnlyWifi().get()
        val origCharging = translationPrefs.autoTranslateOnlyCharging().get()

        val routes = LinkedHashMap<String, ByteArray>(100)
        val rawUrls = LinkedHashMap<String, List<String>>(20)
        (0 until 20).forEach { chIdx ->
            val chUrl = "/e2e/bg/ch_${chIdx + 1}"
            val urls = (0 until 4).map { pIdx ->
                val pUrl = "/bg/c${chIdx + 1}_p${pIdx + 1}.png"
                routes[pUrl] = renderDialoguePageBytes(chIdx, pIdx)
                pUrl
            }
            rawUrls[chUrl] = urls
        }
        val server = LoopbackImageServer(routes).apply { start() }
        val baseUrl = "http://127.0.0.1:${server.port}"
        val pageMap = rawUrls.mapValues { (_, rels) -> rels.map { "$baseUrl$it" } }
        val source = ControlledSource(SOURCE_ID_GOOGLE_E2E, "en", "NoxBgE2E", baseUrl, pageMap)
        val downloadProvider = Injekt.get<DownloadProvider>()

        val batchReports = JSONArray()
        try {
            sourceManager.registerTemporaryDebugSource(source)
            translationPrefs.translationEngine().set(TextTranslators.MLKIT.ordinal)
            translationPrefs.autoTranslateAfterDownload().set(false)
            translationPrefs.translateFromLanguage().set("ENGLISH")
            translationPrefs.translateToLanguage().set("PORTUGUESE")
            translationPrefs.autoTranslateMaxParallelPages().set(0)
            translationPrefs.autoTranslateOnlyWifi().set(false)
            translationPrefs.autoTranslateOnlyCharging().set(false)

            val existing = mangaRepo.getMangaByUrlAndSourceId(MANGA_URL_BG, SOURCE_ID_GOOGLE_E2E)
            if (existing != null) {
                translationManager.deleteManga(existing, source, removeQueued = true)
                downloadManager.deleteManga(existing, source, removeQueued = true)
                delay(400)
            }
            val savedManga = mangaRepo.insertNetworkManga(
                listOf(
                    Manga.create().copy(
                        source = SOURCE_ID_GOOGLE_E2E,
                        url = MANGA_URL_BG,
                        title = "Background Resilience Stress",
                        favorite = false,
                        initialized = true,
                    ),
                ),
            ).first()
            val allChapters = (0 until 20).map { chIdx ->
                val chUrl = "/e2e/bg/ch_${chIdx + 1}"
                chapterRepo.addAll(
                    listOf(
                        Chapter.create().copy(
                            mangaId = savedManga.id,
                            url = chUrl,
                            name = "Chapter ${chIdx + 1}",
                            chapterNumber = (chIdx + 1).toDouble(),
                            sourceOrder = chIdx.toLong(),
                        ),
                    ),
                ).first()
            }

            suspend fun runBatch(name: String, slice: List<Chapter>, simulateInterruption: Boolean) {
                val t0 = System.currentTimeMillis()
                val snap0 = TranslationConcurrencyController.captureSnapshot(context)
                val missingDownloads = slice.filter { ch ->
                    val dir = downloadProvider.findChapterDir(ch.name, ch.scanlator, ch.url, savedManga.title, source)
                    (dir?.listFiles()?.count { it.name?.endsWith(".png") == true } ?: 0) < 4
                }
                if (missingDownloads.isNotEmpty()) {
                    downloadManager.downloadChapters(savedManga, missingDownloads, autoStart = true)
                    val dlDeadline = System.currentTimeMillis() + 60_000L
                    while (System.currentTimeMillis() < dlDeadline) {
                        val ready = slice.all { ch ->
                            val dir = downloadProvider.findChapterDir(ch.name, ch.scanlator, ch.url, savedManga.title, source)
                            (dir?.listFiles()?.count { it.name?.endsWith(".png") == true } ?: 0) >= 4
                        }
                        if (ready && !downloadManager.isRunning) break
                        delay(200)
                    }
                }
                slice.forEach { ch ->
                    TranslationCache.clearForContext(ComicTranslationContext(savedManga.title, ch.name))
                    translationManager.translateChapter(savedManga, ch, TranslationRequestOrigin.USER_ACTION)
                }
                var interrupted = false
                var restoredCount = 0
                val triggerAt = if (slice.size >= 10) 5 else 2
                val deadline = System.currentTimeMillis() + 180_000L
                while (System.currentTimeMillis() < deadline) {
                    val doneCount = slice.count { ch ->
                        translationManager.isChapterTranslated(ch.name, ch.scanlator, savedManga.title, savedManga.source)
                    }
                    if (simulateInterruption && !interrupted && doneCount >= triggerAt) {
                        interrupted = true
                        translationManager.translatorStopOnSystemInterruption()
                        delay(400)
                        restoredCount = translationManager.ensureQueueRestored()
                        translationManager.startTranslation()
                    }
                    if (doneCount == slice.size) break
                    delay(300)
                }
                val doneFinal = slice.count { ch ->
                    translationManager.isChapterTranslated(ch.name, ch.scanlator, savedManga.title, savedManga.source)
                }
                val snap1 = TranslationConcurrencyController.captureSnapshot(context)
                val pssKb = android.os.Debug.getPss()
                batchReports.put(
                    JSONObject()
                        .put("batch", name)
                        .put("queuedChapters", slice.size)
                        .put("completedChapters", doneFinal)
                        .put("pagesTranslated", doneFinal * 4)
                        .put("elapsedMs", System.currentTimeMillis() - t0)
                        .put("interruptedMidQueue", interrupted)
                        .put("restoredOnResume", restoredCount)
                        .put("effectiveAutoPermits", TranslationConcurrencyController.computeSafePermits(0, snap1))
                        .put("pssKb", pssKb)
                        .put("availMemMbStart", snap0.availMemBytes / (1024L * 1024L))
                        .put("availMemMbEnd", snap1.availMemBytes / (1024L * 1024L))
                        .put("thermalStatus", snap1.thermalStatus),
                )
            }

            runBatch("5chapters", allChapters.subList(0, 5), simulateInterruption = false)
            runBatch("10chapters", allChapters.subList(5, 15), simulateInterruption = false)
            allChapters.forEach { translationManager.deleteTranslation(it, savedManga, source) }
            delay(300)
            runBatch("20chapters_with_interruption_resume", allChapters, simulateInterruption = true)

            File(outDir, "bg_resilience_v19.json").writeText(
                JSONObject()
                    .put("timestamp", System.currentTimeMillis())
                    .put("batches", batchReports)
                    .toString(2),
            )
        } finally {
            server.stop()
            sourceManager.unregisterTemporaryDebugSource(SOURCE_ID_GOOGLE_E2E)
            translationPrefs.translationEngine().set(origEngine)
            translationPrefs.autoTranslateAfterDownload().set(origAutoDl)
            translationPrefs.translateFromLanguage().set(origFrom)
            translationPrefs.translateToLanguage().set(origTo)
            translationPrefs.autoTranslateMaxParallelPages().set(origParallel)
            translationPrefs.autoTranslateOnlyWifi().set(origOnlyWifi)
            translationPrefs.autoTranslateOnlyCharging().set(origCharging)
        }
    }

    private suspend fun runNovelE2eValidation(
        context: Context,
        outDirPath: String?,
        openUi: Boolean,
    ): Long? {
        val extRoot = context.getExternalFilesDir(null)
        val outDir = (if (!outDirPath.isNullOrBlank()) File(outDirPath) else File(extRoot, "ocr-benchmark-results")).apply {
            mkdirs()
        }
        val translationPrefs = Injekt.get<TranslationPreferences>()
        val mangaRepo = Injekt.get<MangaRepository>()
        val chapterRepo = Injekt.get<ChapterRepository>()

        val origEngine = translationPrefs.novelTranslationEngine().get()
        val origConsent = translationPrefs.onlineTranslationConsentGranted().get()
        val origFrom = translationPrefs.novelTranslateFromLanguage().get()
        val origTo = translationPrefs.novelTranslateToLanguage().get()
        val origAuto = translationPrefs.autoTranslateNovels().get()

        try {
            translationPrefs.autoTranslateNovels().set(true)
            translationPrefs.novelTranslationEngine().set(TextTranslators.GOOGLE.ordinal)
            translationPrefs.onlineTranslationConsentGranted().set(true)
            translationPrefs.novelTranslateFromLanguage().set("AUTO")
            translationPrefs.novelTranslateToLanguage().set("AUTO")

            NovelLanguageDetector.clearCache()
            val enHtml = """
                <p>The vanguard <b>crossed</b> the eastern ridge before sunrise, listening for footsteps along the <i>crumbling</i> stone bridge.</p>
                <p>"Hold your ground," Commander Jin whispered, gripping his silver blade as crimson mana surged through the gate.</p>
                <p>Even without reinforcements, their guild had survived worse dungeons and refused to retreat.</p>
            """.trimIndent()
            val jaHtml = """
                <p>彼は静かに剣を抜き、暗い迷宮の奥へと歩き出した。</p>
                <p>赤い月明かりの下で、仲間たちの声が遠くから響いていた。</p>
            """.trimIndent()
            val koHtml = """
                <p>성진우 헌터는 붉은 게이트 앞에서 조용히 마력을 끌어올렸다.</p>
                <p>이번 던전은 평범한 던전이 아니라는 것을 모두가 알고 있었다.</p>
            """.trimIndent()
            val ptHtml = """
                <p>O caçador atravessou o portão silencioso antes mesmo que o amanhecer chegasse às ruínas da cidade.</p>
                <p>Não havia mais tempo para recuar diante daquela ameaça.</p>
            """.trimIndent()

            NovelTranslator.clearCached(880_001L)
            NovelTranslator.clearCached(880_002L)
            NovelTranslator.clearCached(880_003L)
            NovelTranslator.clearCached(880_004L)

            val outEnPt = NovelTranslator.translate(
                chapterId = 880_001L,
                text = enHtml,
                sourceLang = "auto",
                targetLang = "pt",
                seriesTitle = "Shadow Novel E2E",
                sourceLangHint = "en",
            )
            val outJaPt = NovelTranslator.translate(
                chapterId = 880_002L,
                text = jaHtml,
                sourceLang = "auto",
                targetLang = "pt",
                seriesTitle = "Shadow Novel E2E",
                sourceLangHint = "all",
            )
            val outKoEn = NovelTranslator.translate(
                chapterId = 880_003L,
                text = koHtml,
                sourceLang = "auto",
                targetLang = "en",
                seriesTitle = "Shadow Novel E2E",
                sourceLangHint = "all",
            )
            val skippedSame = NovelTranslator.shouldSkipTranslationForSameLanguage(
                chapterId = 880_004L,
                rawText = ptHtml,
                sourceLangHint = "en",
                targetLangOverride = "pt",
            )
            val outPtPt = NovelTranslator.translate(
                chapterId = 880_004L,
                text = ptHtml,
                sourceLang = "auto",
                targetLang = "pt",
                seriesTitle = "Shadow Novel E2E",
            )

            // Stage real chapter in DB + NovelDownloadManager so NovelReaderActivity renders immediately
            val existingNovel = mangaRepo.getMangaByUrlAndSourceId(MANGA_URL_NOVEL, SOURCE_ID_GOOGLE_E2E)
            val novelManga = existingNovel ?: mangaRepo.insertNetworkManga(
                listOf(
                    Manga.create().copy(
                        source = SOURCE_ID_GOOGLE_E2E,
                        url = MANGA_URL_NOVEL,
                        title = "Solo Novel Auto-Translate E2E",
                        favorite = false,
                        initialized = true,
                    ),
                ),
            ).first()
            val novelChapterUrl = "/e2e/novel/ch1"
            val novelChapter = chapterRepo.getChapterByUrlAndMangaId(novelChapterUrl, novelManga.id)
                ?: chapterRepo.addAll(
                    listOf(
                        Chapter.create().copy(
                            mangaId = novelManga.id,
                            url = novelChapterUrl,
                            name = "Chapter 1 — The Eastern Ridge",
                            chapterNumber = 1.0,
                            sourceOrder = 0L,
                        ),
                    ),
                ).first()
            NovelDownloadManager.stageTestChapterRawText(novelManga.id, novelChapter.id, enHtml)
            NovelTranslator.clearCached(novelChapter.id)
            val uiTranslated = NovelTranslator.translate(
                chapterId = novelChapter.id,
                text = enHtml,
                sourceLang = "auto",
                targetLang = NovelTranslator.resolveTargetLanguageCode("pt", context),
                seriesTitle = novelManga.title,
                sourceLangHint = "en",
                targetContext = context,
            )
            lastLaunchedNovelChapterId = novelChapter.id

            val report = JSONObject()
                .put("timestamp", System.currentTimeMillis())
                .put("detected_en", NovelLanguageDetector.detectChapterLanguage(880_001L, enHtml, "all"))
                .put("detected_ja", NovelLanguageDetector.detectChapterLanguage(880_002L, jaHtml, "all"))
                .put("detected_ko", NovelLanguageDetector.detectChapterLanguage(880_003L, koHtml, "all"))
                .put("detected_pt", NovelLanguageDetector.detectChapterLanguage(880_004L, ptHtml, "en"))
                .put("sameLanguageSkipped", skippedSame && outPtPt == ptHtml)
                .put("htmlTagsPreserved", outEnPt.contains("<b>") && outEnPt.contains("<i>"))
                .put("enToPtSample", outEnPt.take(300))
                .put("jaToPtSample", outJaPt.take(300))
                .put("koToEnSample", outKoEn.take(300))
                .put("readerChapterTranslatedSample", uiTranslated.take(300))
                .put("readerMangaId", novelManga.id)
                .put("readerChapterId", novelChapter.id)
            File(outDir, "novel_e2e_v19.json").writeText(report.toString(2))
            return if (openUi) novelManga.id else null
        } finally {
            if (!openUi) {
                translationPrefs.novelTranslationEngine().set(origEngine)
                translationPrefs.onlineTranslationConsentGranted().set(origConsent)
                translationPrefs.novelTranslateFromLanguage().set(origFrom)
                translationPrefs.novelTranslateToLanguage().set(origTo)
                translationPrefs.autoTranslateNovels().set(origAuto)
            }
        }
    }
}
