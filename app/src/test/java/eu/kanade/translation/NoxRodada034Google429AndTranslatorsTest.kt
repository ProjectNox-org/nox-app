package eu.kanade.translation

import eu.kanade.translation.memory.TranslationCache
import eu.kanade.translation.memory.TranslationMemory
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.TranslationProgress
import eu.kanade.translation.model.TranslationStage
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.GoogleTranslateRateLimiter
import eu.kanade.translation.translator.GoogleTranslator
import eu.kanade.translation.translator.MyMemoryTranslator
import eu.kanade.translation.translator.ReliableTextTranslator
import eu.kanade.translation.translator.TextTranslator
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TranslationFailureCategory
import eu.kanade.translation.translator.TranslationNetworkHelper
import eu.kanade.translation.translator.TranslationProviderException
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class NoxRodada034Google429AndTranslatorsTest {

    @BeforeEach
    fun setUp() {
        GoogleTranslateRateLimiter.resetForTests()
    }

    @AfterEach
    fun tearDown() {
        GoogleTranslateRateLimiter.resetForTests()
    }

    @Test
    fun `google translator retries 429 with retry-after backoff and never amplifies into single-block bursts`() = runBlocking {
        val store = TranslatorsTestPrefStore()
        val ctx = ComicTranslationContext("GoogleBackoffManga", "Ch 01")
        TranslationCache.clearForContext(ctx, store)

        val requestCount = AtomicInteger(0)
        val recordedSleepMs = mutableListOf<Long>()
        val fakeNow = AtomicLong(10_000L)
        val capturedUrls = mutableListOf<String>()
        val capturedMethods = mutableListOf<String>()

        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val callIdx = requestCount.incrementAndGet()
                    capturedUrls += req.url.toString()
                    capturedMethods += req.method
                    val buf = Buffer()
                    req.body?.writeTo(buf)
                    val formDecoded = java.net.URLDecoder.decode(buf.readUtf8(), "UTF-8")
                    val qParam = formDecoded.removePrefix("q=")

                    if (callIdx == 1) {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(429)
                            .header("Retry-After", "4")
                            .message("Too Many Requests")
                            .body("rate limited".toResponseBody("text/plain".toMediaType()))
                            .build()
                    } else {
                        val translatedPayload = echoMarkedGoogleJson(qParam, prefix = "PT:")
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(translatedPayload.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                },
            )
            .build()

        val pages = linkedMapOf(
            "01.jpg" to PageTranslation(
                blocks = (1..6).map { idx ->
                    testBlock("Hello line $idx")
                }.toMutableList(),
            ),
        )

        val translator = GoogleTranslator(
            fromLang = TextRecognizerLanguage.ENGLISH,
            toLang = TextTranslatorLanguage.PORTUGUESE,
            okHttpClient = client,
            endpointBaseUrl = "https://mock.translate.local/single",
            cachePrefStoreProvider = { store },
            minIntervalOverrideMs = 50L,
            maxRateLimitRetries = 2,
            clockMs = { fakeNow.get() },
            sleepFn = { ms ->
                recordedSleepMs += ms
                fakeNow.addAndGet(ms)
            },
        )

        translator.translate(pages, ctx)

        assertEquals(2, requestCount.get(), "Expected 1 initial batch 429 + 1 successful retry, zero N-block burst")
        assertTrue(capturedMethods.all { it == "POST" }, "GoogleTranslator should send lean FormBody POST")
        assertTrue(capturedUrls.all { it.contains("dt=t") && !it.contains("dt=at") })
        assertTrue(recordedSleepMs.any { it >= 4_000L }, "Expected >=4000ms Retry-After backoff sleep, got $recordedSleepMs")
        pages["01.jpg"]!!.blocks.forEachIndexed { i, block ->
            assertEquals("PT:Hello line ${i + 1}", block.translation)
        }
    }

    @Test
    fun `google translator saves chunk 1 to incremental cache before chunk 2 fails with friendly 429 error`() = runBlocking {
        val store = TranslatorsTestPrefStore()
        val ctx = ComicTranslationContext("PartialCacheManga", "Ch 02")
        TranslationCache.clearForContext(ctx, store)

        val requestCount = AtomicInteger(0)
        val fakeNow = AtomicLong(50_000L)
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val callIdx = requestCount.incrementAndGet()
                    val buf = Buffer()
                    req.body?.writeTo(buf)
                    val qParam = java.net.URLDecoder.decode(buf.readUtf8(), "UTF-8").removePrefix("q=")

                    if (callIdx == 1) {
                        val json = echoMarkedGoogleJson(qParam, prefix = "Trad:")
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(200)
                            .message("OK")
                            .body(json.toResponseBody("application/json".toMediaType()))
                            .build()
                    } else {
                        Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(429)
                            .message("Too Many Requests")
                            .body("limit exceeded".toResponseBody("text/plain".toMediaType()))
                            .build()
                    }
                },
            )
            .build()

        // 27 unique blocks force 2 chunks (GOOGLE_CONTEXT_MAX_ITEMS = 25)
        val pages = linkedMapOf(
            "01.jpg" to PageTranslation(
                blocks = (1..27).map { idx ->
                    testBlock("Sentence number $idx")
                }.toMutableList(),
            ),
        )

        val translator = GoogleTranslator(
            fromLang = TextRecognizerLanguage.ENGLISH,
            toLang = TextTranslatorLanguage.PORTUGUESE,
            okHttpClient = client,
            endpointBaseUrl = "https://mock.translate.local/single",
            cachePrefStoreProvider = { store },
            minIntervalOverrideMs = 10L,
            maxRateLimitRetries = 0,
            clockMs = { fakeNow.get() },
            sleepFn = { ms -> fakeNow.addAndGet(ms) },
        )

        val ex = assertThrows(TranslationProviderException::class.java) {
            runBlocking { translator.translate(pages, ctx) }
        }
        assertEquals(TranslationFailureCategory.RATE_LIMIT, ex.category)
        assertEquals(GoogleTranslateRateLimiter.FRIENDLY_RATE_LIMIT_MESSAGE, ex.message)
        assertFalse(ex.message.orEmpty().contains("HTTP 429", ignoreCase = true))
        assertEquals(2, requestCount.get(), "Failure on chunk 2 must not trigger single-block burst")

        // Chunk 1 blocks (1..25) must already be cached cleanly while chunk 2 (26..27) remain absent.
        assertEquals(
            "Trad:Sentence number 1",
            TranslationCache.get(ctx, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE, "Sentence number 1", store),
        )
        assertEquals(
            "Trad:Sentence number 25",
            TranslationCache.get(ctx, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE, "Sentence number 25", store),
        )
        assertNull(
            TranslationCache.get(ctx, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE, "Sentence number 26", store),
        )
    }

    @Test
    fun `google translator uses client=at, isolated no-redirect client, and real completed page counts`() = runBlocking {
        val store = TranslatorsTestPrefStore()
        val progressEvents = mutableListOf<Pair<Int, Int>>()
        val ctx = ComicTranslationContext(
            mangaTitle = "PageProgressManga",
            chapterName = "Ch 03",
            onProgress = { completedPages, totalPages, _, _ ->
                progressEvents += completedPages to totalPages
            },
        )
        TranslationCache.clearForContext(ctx, store)

        assertFalse(TranslationNetworkHelper.googleClient.followRedirects)
        assertFalse(TranslationNetworkHelper.googleClient.followSslRedirects)

        val capturedUrls = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedUrls += req.url.toString()
                val buf = Buffer()
                req.body?.writeTo(buf)
                val qParam = java.net.URLDecoder.decode(buf.readUtf8(), "UTF-8").removePrefix("q=")
                val json = echoMarkedGoogleJson(qParam, prefix = "OK:")
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val pages = linkedMapOf(
            "01.jpg" to PageTranslation(blocks = mutableListOf(testBlock("First page line"))),
            "02.jpg" to PageTranslation(blocks = mutableListOf(testBlock("Second page line"))),
            "03.jpg" to PageTranslation(blocks = mutableListOf(testBlock("Third page line"))),
        )
        val translator = GoogleTranslator(
            fromLang = TextRecognizerLanguage.ENGLISH,
            toLang = TextTranslatorLanguage.PORTUGUESE,
            okHttpClient = client,
            endpointBaseUrl = "https://mock.translate.local/single",
            cachePrefStoreProvider = { store },
            minIntervalOverrideMs = 5L,
        )
        translator.translate(pages, ctx)

        assertTrue(capturedUrls.all { it.contains("client=at") && !it.contains("client=gtx") })
        assertTrue(progressEvents.isNotEmpty())
        assertEquals(3 to 3, progressEvents.last())
        val snap = GoogleTranslateRateLimiter.snapshot()
        assertTrue(snap.http200 >= 1)
        assertEquals(0, snap.http429)
    }

    @Test
    fun `rate limiter and reliable translator distinguish 403 from 429 and defer google rate limit to auto-resume`() = runBlocking {
        val serverErr = assertThrows(TranslationProviderException::class.java) {
            runBlocking {
                GoogleTranslateRateLimiter.execute<String>(minIntervalOverrideMs = 0L, maxRateLimitRetries = 0) {
                    GoogleTranslateRateLimiter.HttpAttemptResult<String>(statusCode = 403, detailMessage = "Forbidden")
                }
            }
        }
        assertEquals(TranslationFailureCategory.FORBIDDEN_OR_BLOCKED, serverErr.category)
        assertFalse(serverErr.message.orEmpty().contains("temporariamente ocupado"))
        assertEquals(1, GoogleTranslateRateLimiter.snapshot().otherErrors)

        var retryInvoked = 0
        var fallbackInvoked = 0
        val failingGoogleDelegate = object : TextTranslator {
            override val fromLang = TextRecognizerLanguage.ENGLISH
            override val toLang = TextTranslatorLanguage.PORTUGUESE
            override suspend fun translate(pages: MutableMap<String, PageTranslation>, context: ComicTranslationContext) {
                throw TranslationProviderException(
                    provider = eu.kanade.translation.translator.TranslationProviderId.GOOGLE,
                    category = TranslationFailureCategory.RATE_LIMIT,
                    retryable = true,
                    message = GoogleTranslateRateLimiter.FRIENDLY_RATE_LIMIT_MESSAGE,
                    statusCode = 429,
                    retryAfterSeconds = 20L,
                )
            }
            override fun close() = Unit
        }
        val reliable = ReliableTextTranslator(
            delegate = failingGoogleDelegate,
            retryFactory = {
                retryInvoked++
                failingGoogleDelegate
            },
            fallbackFactory = {
                fallbackInvoked++
                failingGoogleDelegate
            },
            deferGoogleRateLimitToAutoResume = true,
        )
        val pages = linkedMapOf("01.jpg" to PageTranslation(blocks = mutableListOf(testBlock("Hello!"))))
        val ex = assertThrows(TranslationProviderException::class.java) {
            runBlocking { reliable.translate(pages, ComicTranslationContext.EMPTY) }
        }
        assertEquals(TranslationFailureCategory.RATE_LIMIT, ex.category)
        assertEquals(0, retryInvoked, "RATE_LIMIT must not trigger immediate retry burst")
        assertEquals(0, fallbackInvoked, "Foreground Google RATE_LIMIT must defer to auto-resume instead of masking")
    }

    @Test
    fun `translation progress percent stays monotonic and never hits 100 before completed`() {
        assertNull(TranslationProgress.computeOverallPercent(TranslationStage.QUEUED, 0, 43))
        val ocrMid = TranslationProgress.computeOverallPercent(TranslationStage.RECOGNIZING_TEXT, 12, 43)!!
        val ocrDone = TranslationProgress.computeOverallPercent(TranslationStage.RECOGNIZING_TEXT, 43, 43)!!
        val transMid = TranslationProgress.computeOverallPercent(TranslationStage.TRANSLATING, 28, 43)!!
        val applyMid = TranslationProgress.computeOverallPercent(TranslationStage.APPLYING_TRANSLATION, 40, 43)!!
        val finalizing = TranslationProgress.computeOverallPercent(TranslationStage.FINALIZING, 43, 43)!!
        val waiting = TranslationProgress.computeOverallPercent(TranslationStage.WAITING_TRANSLATOR, 28, 43, previousPercent = transMid)
        val completed = TranslationProgress.computeOverallPercent(TranslationStage.COMPLETED, 43, 43)

        assertTrue(ocrMid in 1..44)
        assertEquals(45, ocrDone)
        assertTrue(transMid in 46..84)
        assertTrue(applyMid in 86..95)
        assertEquals(99, finalizing)
        assertEquals(transMid, waiting)
        assertEquals(100, completed)
    }

    @Test
    fun `ocr chapter checkpoint store persists validates and clears cleanly`(@TempDir tempDir: Path) {
        val baseDir = tempDir.toFile()
        val chapterId = 9034L
        val pages = mapOf(
            "001.png" to PageTranslation(blocks = mutableListOf(testBlock("Konnichiwa"))),
        )

        OcrChapterCheckpointStore.saveToDir(
            baseDir = baseDir,
            chapterId = chapterId,
            ocrEngineName = "AUTO_SMART",
            fromLangName = "JAPANESE",
            pageCount = 1,
            pages = pages,
        )

        val loaded = OcrChapterCheckpointStore.loadFromDirIfValid(
            baseDir = baseDir,
            chapterId = chapterId,
            ocrEngineName = "AUTO_SMART",
            fromLangName = "JAPANESE",
            pageCount = 1,
        )
        assertNotNull(loaded)
        assertEquals("Konnichiwa", loaded!!["001.png"]?.blocks?.firstOrNull()?.text)

        // Mismatch in OCR engine, source language, or page count invalidates reuse
        assertNull(
            OcrChapterCheckpointStore.loadFromDirIfValid(baseDir, chapterId, "ML_KIT", "JAPANESE", 1),
        )
        assertNull(
            OcrChapterCheckpointStore.loadFromDirIfValid(baseDir, chapterId, "AUTO_SMART", "KOREAN", 1),
        )
        assertNull(
            OcrChapterCheckpointStore.loadFromDirIfValid(baseDir, chapterId, "AUTO_SMART", "JAPANESE", 2),
        )

        OcrChapterCheckpointStore.clearFromDir(baseDir, chapterId)
        assertNull(
            OcrChapterCheckpointStore.loadFromDirIfValid(baseDir, chapterId, "AUTO_SMART", "JAPANESE", 1),
        )
    }

    @Test
    fun `mymemory translator uses mt=1 optional email chunks cache and maps 429 quota`() = runBlocking {
        val store = TranslatorsTestPrefStore()
        val ctx = ComicTranslationContext("MyMemoryManga", "Ch 05")
        TranslationCache.clearForContext(ctx, store)

        val capturedUrls = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val urlStr = req.url.toString()
                    capturedUrls += urlStr
                    val qRaw = req.url.queryParameter("q").orEmpty()
                    val json = JSONObject()
                        .put("responseStatus", 200)
                        .put("responseData", JSONObject().put("translatedText", qRaw.replace("Hello", "Olá")))
                        .toString()
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(json.toResponseBody("application/json".toMediaType()))
                        .build()
                },
            )
            .build()

        val pages = linkedMapOf(
            "01.jpg" to PageTranslation(
                blocks = mutableListOf(
                    testBlock("Hello world"),
                    testBlock("Hello friend"),
                ),
            ),
        )

        val translator = MyMemoryTranslator(
            fromLang = TextRecognizerLanguage.ENGLISH,
            toLang = TextTranslatorLanguage.PORTUGUESE,
            contactEmail = "reader@example.com",
            okHttpClient = client,
            endpointUrl = "https://mock.mymemory.local/get",
            cachePrefStoreProvider = { store },
        )

        translator.translate(pages, ctx)

        assertTrue(capturedUrls.isNotEmpty())
        assertTrue(capturedUrls.first().contains("mt=1"))
        assertTrue(capturedUrls.first().contains("de=reader%40example.com"))
        assertEquals("Olá world", pages["01.jpg"]!!.blocks[0].translation)
        assertEquals("Olá friend", pages["01.jpg"]!!.blocks[1].translation)
        assertEquals(
            "Olá world",
            TranslationCache.get(ctx, TextRecognizerLanguage.ENGLISH, TextTranslatorLanguage.PORTUGUESE, "Hello world", store),
        )

        // Verify quotaFinished JSON parsing throws typed QUOTA_EXHAUSTED exception
        val quotaBody = JSONObject()
            .put("responseStatus", 429)
            .put("quotaFinished", true)
            .put("responseData", JSONObject().put("translatedText", "MYMEMORY WARNING: YOU USED ALL AVAILABLE FREE TRANSLATIONS"))
            .toString()
        val quotaEx = assertThrows(TranslationProviderException::class.java) {
            MyMemoryTranslator.parseMyMemoryResponse(quotaBody)
        }
        assertEquals(TranslationFailureCategory.QUOTA_EXHAUSTED, quotaEx.category)
        assertFalse(quotaEx.retryable)
    }

    private fun testBlock(text: String) = TranslationBlock(
        text = text,
        width = 120f,
        height = 40f,
        x = 100f,
        y = 100f,
        symHeight = 16f,
        symWidth = 12f,
        angle = 0f,
    )

    private fun echoMarkedGoogleJson(input: String, prefix: String): String {
        val markerPattern = Regex("(__YMX_BLOCK_\\d{4}__)")
        val matches = markerPattern.findAll(input).toList()
        val transformed = if (matches.isEmpty()) {
            "$prefix$input"
        } else {
            buildString {
                for (idx in matches.indices) {
                    val m = matches[idx]
                    val start = m.range.last + 1
                    val end = if (idx + 1 < matches.size) matches[idx + 1].range.first else input.length
                    val segmentText = input.substring(start, end).trim()
                    append(m.value)
                    append("\n")
                    append(prefix)
                    append(segmentText)
                    append("\n")
                }
            }
        }
        val inner = JSONArray().put(JSONArray().put(transformed).put(input))
        return JSONArray().put(inner).toString()
    }
}

private class TranslatorsTestPrefStore : PreferenceStore {
    private val map = ConcurrentHashMap<String, Any?>()

    @Suppress("UNCHECKED_CAST")
    private fun <T> pref(key: String, defaultValue: T): Preference<T> = object : Preference<T> {
        private val flow = MutableStateFlow((map[key] as? T) ?: defaultValue)
        override fun key(): String = key
        override fun get(): T = (map[key] as? T) ?: defaultValue
        override fun set(value: T) {
            map[key] = value
            flow.value = value
        }
        override fun isSet(): Boolean = map.containsKey(key)
        override fun delete() {
            map.remove(key)
            flow.value = defaultValue
        }
        override fun defaultValue(): T = defaultValue
        override fun changes(): Flow<T> = flow
        override fun stateIn(scope: CoroutineScope): StateFlow<T> = flow.stateIn(scope, SharingStarted.Eagerly, get())
    }

    override fun getString(key: String, defaultValue: String): Preference<String> = pref(key, defaultValue)
    override fun getLong(key: String, defaultValue: Long): Preference<Long> = pref(key, defaultValue)
    override fun getInt(key: String, defaultValue: Int): Preference<Int> = pref(key, defaultValue)
    override fun getFloat(key: String, defaultValue: Float): Preference<Float> = pref(key, defaultValue)
    override fun getBoolean(key: String, defaultValue: Boolean): Preference<Boolean> = pref(key, defaultValue)
    override fun getStringSet(key: String, defaultValue: Set<String>): Preference<Set<String>> = pref(key, defaultValue)
    override fun <T> getObjectFromString(
        key: String,
        defaultValue: T,
        serializer: (T) -> String,
        deserializer: (String) -> T,
    ): Preference<T> = pref(key, defaultValue)
    override fun <T> getObjectFromInt(
        key: String,
        defaultValue: T,
        serializer: (T) -> Int,
        deserializer: (Int) -> T,
    ): Preference<T> = pref(key, defaultValue)
    override fun <T> getObjectSetFromStringSet(
        key: String,
        defaultValue: Set<T>,
        serializer: (T) -> String,
        deserializer: (String) -> T?,
    ): Preference<Set<T>> = pref(key, defaultValue)
    override fun getAll(): Map<String, *> = map
}
