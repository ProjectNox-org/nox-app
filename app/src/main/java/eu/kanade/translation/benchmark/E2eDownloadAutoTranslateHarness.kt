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
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.reader.ReaderActivity
import eu.kanade.translation.AutoTranslateDownloadPolicy
import eu.kanade.translation.TranslationManager
import eu.kanade.translation.data.TranslationProvider
import eu.kanade.translation.model.Translation
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.translator.TextTranslators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import logcat.LogPriority
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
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
 * End-to-end verification harness traversing real production components:
 * Loopback HTTP Server -> Controlled HttpSource -> DownloadManager -> Downloader ->
 * DOWNLOAD_COMPLETION -> TranslationManager -> AutoTranslateDownloadPolicy ->
 * ChapterTranslator (OCR + ML Kit offline + Inpainting) -> Persisted Translation JSON ->
 * Optional ReaderActivity verification.
 */
object E2eDownloadAutoTranslateHarness {

    private const val SOURCE_ID_EN = 918273645001L
    private const val SOURCE_ID_PT = 918273645002L
    private const val MANGA_URL_EN = "/e2e/en/series"
    private const val MANGA_URL_PT = "/e2e/pt/series"
    private const val CHAPTER_URL_EN = "/e2e/en/ch1"
    private const val CHAPTER_URL_PT = "/e2e/pt/ch1"
    private const val PREF_FILE = "nox_e2e_harness_state"

    private class ControlledLoopbackSource(
        override val id: Long,
        override val lang: String,
        override val name: String,
        override val baseUrl: String,
        private val chapterPagesMap: Map<String, List<String>>,
    ) : HttpSource() {
        override val supportsLatest: Boolean = false
        override val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        override suspend fun getPopularManga(page: Int): MangasPage = MangasPage(emptyList(), false)
        override suspend fun getLatestUpdates(page: Int): MangasPage = MangasPage(emptyList(), false)
        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
            MangasPage(emptyList(), false)

        override suspend fun getPageList(chapter: SChapter): List<Page> {
            val urls = chapterPagesMap[chapter.url].orEmpty()
            return urls.mapIndexed { idx, imgUrl ->
                Page(index = idx, url = imgUrl, imageUrl = imgUrl)
            }
        }

        override fun imageRequest(page: Page): Request {
            return Request.Builder().url(page.imageUrl!!).build()
        }
    }

    private class LoopbackHttpServer(
        private val routes: Map<String, ByteArray>,
    ) {
        private val running = AtomicBoolean(true)
        private val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = serverSocket.localPort
        val hitPaths = mutableListOf<String>()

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
                            synchronized(hitPaths) { hitPaths += path }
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
                }, "nox-e2e-http-worker").apply { isDaemon = true }.start()
            }
        }, "nox-e2e-http-accept").apply { isDaemon = true }

        fun start() = acceptThread.start()
        fun stop() {
            running.set(false)
            runCatching { serverSocket.close() }
        }
    }

    suspend fun run(
        context: Context,
        outDirPath: String? = null,
        openReader: Boolean = false,
    ): File = withContext(Dispatchers.IO) {
        val extRoot = context.getExternalFilesDir(null)
        val outDir = (if (!outDirPath.isNullOrBlank()) File(outDirPath) else File(extRoot, "ocr-benchmark-results")).apply {
            mkdirs()
        }
        val statePrefs = context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)

        // Prepare routes: authentic EN comic page if staged on device + synthetic comic dialogue page + PT-BR control
        val authEnSample = extRoot?.let { File(it, "authentic-comics-v1/en/Amazing-Man_Comics_5_page_05.jpg") }
        val enPage1 = if (authEnSample != null && authEnSample.exists()) {
            authEnSample.readBytes()
        } else {
            renderComicPageBytes("HOLD ON! WE HAVE NO TIME LEFT!")
        }
        val enPage2 = renderComicPageBytes("WAIT FOR ME! CHECK THE NORTHERN GATE!", secondLine = "LET'S MOVE QUICKLY BEFORE DAWN!")
        val ptPage1 = renderComicPageBytes("OLÁ AMIGO! TUDO CERTO PARA HOJE?")

        val routes = mapOf(
            "/en/page1.png" to enPage1,
            "/en/page2.png" to enPage2,
            "/pt/page1.png" to ptPage1,
        )
        val server = LoopbackHttpServer(routes).apply { start() }
        val baseUrl = "http://127.0.0.1:${server.port}"

        val sourceManager = Injekt.get<SourceManager>() as AndroidSourceManager
        val downloadManager = Injekt.get<DownloadManager>()
        val downloadProvider = Injekt.get<DownloadProvider>()
        val translationManager = Injekt.get<TranslationManager>()
        val translationProvider = Injekt.get<TranslationProvider>()
        val translationPrefs = Injekt.get<TranslationPreferences>()
        val mangaRepo = Injekt.get<MangaRepository>()
        val chapterRepo = Injekt.get<ChapterRepository>()

        // Snapshot user preferences to restore cleanly
        val origAutoAfterDl = translationPrefs.autoTranslateAfterDownload().get()
        val origOnlyWifi = translationPrefs.autoTranslateOnlyWifi().get()
        val origOnlyCharging = translationPrefs.autoTranslateOnlyCharging().get()
        val origOcrEngine = translationPrefs.ocrEngine().get()
        val origTransEngine = translationPrefs.translationEngine().get()
        val origFrom = translationPrefs.translateFromLanguage().get()
        val origTo = translationPrefs.translateToLanguage().get()
        val origSrcLangs = translationPrefs.autoTranslateSourceLanguages().get()
        val origRuleEn = translationPrefs.autoTranslateSourceRule(SOURCE_ID_EN).get()
        val origRulePt = translationPrefs.autoTranslateSourceRule(SOURCE_ID_PT).get()

        statePrefs.edit()
            .putBoolean("orig_auto_after_dl", origAutoAfterDl)
            .putBoolean("orig_only_wifi", origOnlyWifi)
            .putBoolean("orig_only_charging", origOnlyCharging)
            .putInt("orig_ocr_engine", origOcrEngine)
            .putInt("orig_trans_engine", origTransEngine)
            .putString("orig_from", origFrom)
            .putString("orig_to", origTo)
            .apply()

        val sourceEn = ControlledLoopbackSource(
            id = SOURCE_ID_EN,
            lang = "en",
            name = "ProjectNox E2E EN",
            baseUrl = baseUrl,
            chapterPagesMap = mapOf(CHAPTER_URL_EN to listOf("$baseUrl/en/page1.png", "$baseUrl/en/page2.png")),
        )
        val sourcePt = ControlledLoopbackSource(
            id = SOURCE_ID_PT,
            lang = "pt-BR",
            name = "ProjectNox E2E PT-BR",
            baseUrl = baseUrl,
            chapterPagesMap = mapOf(CHAPTER_URL_PT to listOf("$baseUrl/pt/page1.png")),
        )

        val resultJson = JSONObject()
            .put("timestamp", System.currentTimeMillis())
            .put("serverBaseUrl", baseUrl)

        var mangaEn: Manga? = null
        var chapterEn: Chapter? = null
        var mangaPt: Manga? = null
        var chapterPt: Chapter? = null

        try {
            sourceManager.registerTemporaryDebugSource(sourceEn)
            sourceManager.registerTemporaryDebugSource(sourcePt)

            translationPrefs.autoTranslateAfterDownload().set(true)
            translationPrefs.autoTranslateOnlyWifi().set(false)
            translationPrefs.autoTranslateOnlyCharging().set(false)
            translationPrefs.ocrEngine().set(OcrEngineType.AUTO_SMART.preferenceValue)
            translationPrefs.translationEngine().set(TextTranslators.MLKIT.ordinal)
            translationPrefs.translateFromLanguage().set("ENGLISH")
            translationPrefs.translateToLanguage().set("PORTUGUESE")
            translationPrefs.autoTranslateSourceLanguages().set(setOf("en", "ja", "ko", "zh"))
            translationPrefs.autoTranslateSourceRule(SOURCE_ID_EN).set(AutoTranslateDownloadPolicy.RULE_GLOBAL)
            translationPrefs.autoTranslateSourceRule(SOURCE_ID_PT).set(AutoTranslateDownloadPolicy.RULE_GLOBAL)

            suspend fun ensureMangaAndChapter(sourceId: Long, mangaUrl: String, title: String, chapterUrl: String, chapterName: String): Pair<Manga, Chapter> {
                val existing = mangaRepo.getMangaByUrlAndSourceId(mangaUrl, sourceId)
                val savedManga = existing ?: mangaRepo.insertNetworkManga(
                    listOf(
                        Manga.create().copy(
                            source = sourceId,
                            url = mangaUrl,
                            title = title,
                            favorite = false,
                            initialized = true,
                        ),
                    ),
                ).first()
                val existingCh = chapterRepo.getChapterByUrlAndMangaId(chapterUrl, savedManga.id)
                val savedCh = existingCh ?: chapterRepo.addAll(
                    listOf(
                        Chapter.create().copy(
                            mangaId = savedManga.id,
                            url = chapterUrl,
                            name = chapterName,
                            chapterNumber = 1.0,
                            sourceOrder = 0,
                        ),
                    ),
                ).first()
                return savedManga to savedCh
            }

            ensureMangaAndChapter(SOURCE_ID_EN, MANGA_URL_EN, "__nox_e2e_en__", CHAPTER_URL_EN, "Chapter 1").let {
                mangaEn = it.first; chapterEn = it.second
            }
            ensureMangaAndChapter(SOURCE_ID_PT, MANGA_URL_PT, "__nox_e2e_pt__", CHAPTER_URL_PT, "Capítulo 1").let {
                mangaPt = it.first; chapterPt = it.second
            }

            // Clear previous downloads/translations if re-running and wait for async delete IO to finish
            translationManager.deleteManga(mangaEn!!, sourceEn, removeQueued = true)
            translationManager.deleteManga(mangaPt!!, sourcePt, removeQueued = true)
            downloadManager.deleteManga(mangaEn!!, sourceEn, removeQueued = true)
            downloadManager.deleteManga(mangaPt!!, sourcePt, removeQueued = true)
            delay(800)

            statePrefs.edit()
                .putLong("manga_en_id", mangaEn!!.id)
                .putLong("chapter_en_id", chapterEn!!.id)
                .putLong("manga_pt_id", mangaPt!!.id)
                .putLong("chapter_pt_id", chapterPt!!.id)
                .apply()

            val tStart = System.currentTimeMillis()
            // Enqueue BOTH via real DownloadManager
            downloadManager.downloadChapters(mangaEn!!, listOf(chapterEn!!), autoStart = true)
            downloadManager.downloadChapters(mangaPt!!, listOf(chapterPt!!), autoStart = true)

            // Wait up to 90s for real Downloader + TranslationManager to finish
            var downloadDoneMs = -1L
            var translationDoneMs = -1L
            val deadline = System.currentTimeMillis() + 90_000L
            while (System.currentTimeMillis() < deadline) {
                val enDownloaded = downloadProvider.findChapterDir(chapterEn!!.name, chapterEn!!.scanlator, chapterEn!!.url, mangaEn!!.title, sourceEn)?.exists() == true &&
                    downloadManager.getQueuedDownloadOrNull(chapterEn!!.id)?.status.let { it == null || it == Download.State.DOWNLOADED }
                val ptDownloaded = downloadProvider.findChapterDir(chapterPt!!.name, chapterPt!!.scanlator, chapterPt!!.url, mangaPt!!.title, sourcePt)?.exists() == true &&
                    downloadManager.getQueuedDownloadOrNull(chapterPt!!.id)?.status.let { it == null || it == Download.State.DOWNLOADED }
                if (enDownloaded && ptDownloaded && downloadDoneMs < 0) {
                    downloadDoneMs = System.currentTimeMillis() - tStart
                }

                val enTransState = translationManager.getChapterTranslationStatus(
                    chapterEn!!.id,
                    chapterEn!!.name,
                    chapterEn!!.scanlator,
                    mangaEn!!.title,
                    SOURCE_ID_EN,
                )
                if (enDownloaded && ptDownloaded && enTransState == Translation.State.TRANSLATED && !translationManager.isRunning) {
                    translationDoneMs = System.currentTimeMillis() - tStart
                    break
                }
                val qErr = translationManager.getQueuedTranslationOrNull(chapterEn!!.id)?.status == Translation.State.ERROR
                if (qErr) break
                delay(400)
            }

            val enChapterDir = downloadProvider.findChapterDir(chapterEn!!.name, chapterEn!!.scanlator, chapterEn!!.url, mangaEn!!.title, sourceEn)
            val ptChapterDir = downloadProvider.findChapterDir(chapterPt!!.name, chapterPt!!.scanlator, chapterPt!!.url, mangaPt!!.title, sourcePt)
            val enTransFile = translationProvider.findTranslationFile(chapterEn!!.name, chapterEn!!.scanlator, mangaEn!!.title, sourceEn)
            val ptTransFile = translationProvider.findTranslationFile(chapterPt!!.name, chapterPt!!.scanlator, mangaPt!!.title, sourcePt)

            val enTransRaw = enTransFile?.takeIf { it.exists() }?.openInputStream()?.bufferedReader()?.use { it.readText() }.orEmpty()
            val enTransJson = runCatching { JSONObject(enTransRaw) }.getOrNull()
            val pagesJson = enTransJson?.optJSONObject("pages") ?: enTransJson
            var translatedBlocksCount = 0
            val sampleTranslations = JSONArray()
            if (pagesJson != null) {
                pagesJson.keys().forEach { pageName ->
                    val pObj = pagesJson.optJSONObject(pageName) ?: return@forEach
                    val blocks = pObj.optJSONArray("blocks") ?: JSONArray()
                    translatedBlocksCount += blocks.length()
                    for (bi in 0 until blocks.length()) {
                        val b = blocks.getJSONObject(bi)
                        sampleTranslations.put(
                            JSONObject()
                                .put("page", pageName)
                                .put("ocrText", b.optString("text"))
                                .put("translationPtBr", b.optString("translation"))
                                .put("hasAotPatch", !b.optString("aotPatchBase64").isNullOrBlank())
                                .put("balloonDetected", b.optBoolean("balloonDetected")),
                        )
                    }
                }
            }

            val positivePassed = enChapterDir?.exists() == true &&
                enTransFile?.exists() == true &&
                translatedBlocksCount > 0
            val negativePassed = ptChapterDir?.exists() == true &&
                (ptTransFile == null || !ptTransFile.exists())

            val enFilesCount = when {
                enChapterDir == null || !enChapterDir.exists() -> 0
                enChapterDir.isDirectory -> enChapterDir.listFiles()?.size ?: 0
                else -> 1
            }

            resultJson
                .put("status", if (positivePassed && negativePassed) "APROVADO" else "REPROVADO")
                .put("downloadCompletedMs", downloadDoneMs)
                .put("translationCompletedMs", translationDoneMs)
                .put("httpServerHits", JSONArray(server.hitPaths))
                .put("enChapterDirExists", enChapterDir?.exists() == true)
                .put("enDownloadedFilesCount", enFilesCount)
                .put("enTranslationFileExists", enTransFile?.exists() == true)
                .put("enTranslationFileSizeBytes", enTransFile?.length() ?: 0L)
                .put("enTranslatedBlocksCount", translatedBlocksCount)
                .put("enSampleTranslations", sampleTranslations)
                .put("ptChapterDirExists", ptChapterDir?.exists() == true)
                .put("ptNegativeControlSkippedTranslation", negativePassed)
                .put("mangaEnId", mangaEn!!.id)
                .put("chapterEnId", chapterEn!!.id)

            if (openReader && positivePassed) {
                withContext(Dispatchers.Main) {
                    val intent = ReaderActivity.newIntent(context, mangaEn!!.id, chapterEn!!.id).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
        } catch (err: Throwable) {
            resultJson.put("status", "REPROVADO").put("error", "${err::class.simpleName}: ${err.message}")
            logcat(LogPriority.ERROR, err) { "[NoxE2eHarness] Failed" }
        } finally {
            server.stop()
            if (!openReader) {
                translationPrefs.autoTranslateAfterDownload().set(origAutoAfterDl)
                translationPrefs.autoTranslateOnlyWifi().set(origOnlyWifi)
                translationPrefs.autoTranslateOnlyCharging().set(origOnlyCharging)
                translationPrefs.ocrEngine().set(origOcrEngine)
                translationPrefs.translationEngine().set(origTransEngine)
                translationPrefs.translateFromLanguage().set(origFrom)
                translationPrefs.translateToLanguage().set(origTo)
                translationPrefs.autoTranslateSourceLanguages().set(origSrcLangs)
                translationPrefs.autoTranslateSourceRule(SOURCE_ID_EN).set(origRuleEn)
                translationPrefs.autoTranslateSourceRule(SOURCE_ID_PT).set(origRulePt)
            }
        }

        val outFile = File(outDir, "e2e_download_autotranslate.json")
        outFile.writeText(resultJson.toString(2))
        logcat(LogPriority.INFO) { "[NoxE2eHarness] Wrote ${outFile.absolutePath}" }
        outFile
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

        runCatching {
            val mEn = mangaRepo.getMangaByUrlAndSourceId(MANGA_URL_EN, SOURCE_ID_EN)
            val sEn = sourceManager.getOrStub(SOURCE_ID_EN)
            if (mEn != null) {
                translationManager.deleteManga(mEn, sEn, removeQueued = true)
                downloadManager.deleteManga(mEn, sEn, removeQueued = true)
                val chs = chapterRepo.getChapterByMangaId(mEn.id)
                if (chs.isNotEmpty()) chapterRepo.removeChaptersWithIds(chs.map { it.id })
            }
            val mPt = mangaRepo.getMangaByUrlAndSourceId(MANGA_URL_PT, SOURCE_ID_PT)
            val sPt = sourceManager.getOrStub(SOURCE_ID_PT)
            if (mPt != null) {
                translationManager.deleteManga(mPt, sPt, removeQueued = true)
                downloadManager.deleteManga(mPt, sPt, removeQueued = true)
                val chs = chapterRepo.getChapterByMangaId(mPt.id)
                if (chs.isNotEmpty()) chapterRepo.removeChaptersWithIds(chs.map { it.id })
            }
            database.mangasQueries.deleteNonLibraryManga(
                sourceIds = listOf(SOURCE_ID_EN, SOURCE_ID_PT),
                keepReadManga = 0L,
            )
        }

        sourceManager.unregisterTemporaryDebugSource(SOURCE_ID_EN)
        sourceManager.unregisterTemporaryDebugSource(SOURCE_ID_PT)

        if (statePrefs.contains("orig_auto_after_dl")) {
            translationPrefs.autoTranslateAfterDownload().set(statePrefs.getBoolean("orig_auto_after_dl", false))
            translationPrefs.autoTranslateOnlyWifi().set(statePrefs.getBoolean("orig_only_wifi", false))
            translationPrefs.autoTranslateOnlyCharging().set(statePrefs.getBoolean("orig_only_charging", false))
            translationPrefs.ocrEngine().set(statePrefs.getInt("orig_ocr_engine", 0))
            translationPrefs.translationEngine().set(statePrefs.getInt("orig_trans_engine", 0))
            translationPrefs.translateFromLanguage().set(statePrefs.getString("orig_from", "ENGLISH") ?: "ENGLISH")
            translationPrefs.translateToLanguage().set(statePrefs.getString("orig_to", "PORTUGUESE") ?: "PORTUGUESE")
            statePrefs.edit().clear().apply()
        }
        logcat(LogPriority.INFO) { "[NoxE2eHarness] Cleaned up temporary sources, downloads, and DB rows" }
    }

    private fun renderComicPageBytes(firstLine: String, secondLine: String? = null): ByteArray {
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
                textSize = 32f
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

        drawBalloon(RectF(80f, 120f, 880f, 380f), firstLine)
        if (!secondLine.isNullOrBlank()) {
            drawBalloon(RectF(100f, 760f, 860f, 1020f), secondLine)
        }
        return ByteArrayOutputStream().use { bos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 95, bos)
            bmp.recycle()
            bos.toByteArray()
        }
    }
}
