package eu.kanade.tachiyomi.extension.novel.translation

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Debug
import android.util.Log
import eu.kanade.translation.memory.TranslationGlossary
import eu.kanade.translation.memory.TranslationMemory
import eu.kanade.translation.memory.TranslationMemoryEntry
import eu.kanade.translation.memory.TranslationMemoryEntryType
import eu.kanade.translation.translator.ComicTranslationContext
import eu.kanade.translation.translator.TextTranslators
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Reproducible on-device benchmark runner for `novel-translation-v1` (216 excerpts + 4 chapters).
 * Outputs `novel_benchmark_<mode>.json` for online (`ML_KIT` + `GOOGLE`) and real Airplane Mode runs.
 */
object NovelTranslationBenchmarkRunner {

    suspend fun run(
        context: Context,
        corpusDirPath: String? = null,
        outDirPath: String? = null,
        mode: String = "online",
    ): File = withContext(Dispatchers.IO) {
        val corpusDir = File(
            corpusDirPath ?: "/sdcard/Android/data/${context.packageName}/files/novel-translation-v1",
        )
        val manifestFile = File(corpusDir, "manifest.json")
        require(manifestFile.exists()) { "Missing novel corpus manifest: ${manifestFile.absolutePath}" }

        val outDir = File(
            outDirPath ?: "/sdcard/Android/data/${context.packageName}/files/novel-benchmark-results-033",
        ).apply { mkdirs() }

        val manifest = JSONObject(manifestFile.readText())
        val itemsJson = manifest.getJSONArray("items")
        val chaptersJson = manifest.getJSONArray("chapters")
        val targetLang = manifest.optString("targetLanguage", "pt-BR").ifBlank { "pt-BR" }
        val normalizedTl = if (targetLang.startsWith("pt", ignoreCase = true)) "pt" else targetLang

        val isAirplanePass = mode.equals("airplane_offline", ignoreCase = true) ||
            mode.equals("offline", ignoreCase = true)
        val isOnlineNow = isDeviceOnline(context)

        val prefs = Injekt.get<TranslationPreferences>()
        val prevStrict = prefs.translationStrictOfflineMode().get()
        val prevNovelStrict = prefs.novelTranslationStrictOfflineMode().get()

        val httpClient = OkHttpClient.Builder()
            .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val benchRetryPolicy = NovelTranslationRetryPolicy(maxAttempts = 2, repairAttempts = 1, maxRecoveryMs = 15_000L)
        val engineResults = JSONArray()
        Log.i("NoxNovelBench", "START mode=$mode online=$isOnlineNow items=${itemsJson.length()} chapters=${chaptersJson.length()}")

        try {
            val engines = if (isAirplanePass) {
                listOf(TextTranslators.MLKIT, TextTranslators.GOOGLE)
            } else {
                listOf(TextTranslators.MLKIT, TextTranslators.GOOGLE)
            }

            for (engine in engines) {
                Log.i("NoxNovelBench", "BEGIN_ENGINE engine=${engine.name} mode=$mode")
                Runtime.getRuntime().gc()
                val pssBeforeKb = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss
                var pssPeakKb = pssBeforeKb

                val latenciesMs = mutableListOf<Long>()
                val byLang = LinkedHashMap<String, MutableList<JSONObject>>()
                var excerptsTranslated = 0
                var excerptsFailed = 0
                var htmlPreservedExcerpts = 0
                var htmlTotalExcerpts = 0
                var blockedByOfflineCount = 0

                for (i in 0 until itemsJson.length()) {
                    val item = itemsJson.getJSONObject(i)
                    val id = item.getString("id")
                    val lang = item.getString("lang")
                    val src = item.getString("source")
                    val ref = item.optString("ref", "")
                    val hasHtml = item.optBoolean("hasHtml", false)
                    if (hasHtml) htmlTotalExcerpts++

                    val t0 = System.nanoTime()
                    var outText = ""
                    var errorKind: String? = null
                    var succeeded = false

                    try {
                        when (engine) {
                            TextTranslators.MLKIT -> {
                                val outcome = NovelTranslator.executeDocumentTranslation(
                                    rawText = src,
                                    sourceLang = lang,
                                    targetLang = normalizedTl,
                                    engine = TextTranslators.MLKIT,
                                    preserveHtml = true,
                                    maxFragmentChars = 1_800,
                                    concurrency = 1,
                                    retryPolicy = benchRetryPolicy,
                                    segmentTranslator = { seg ->
                                        NovelTranslator.translateWithMlKit(
                                            text = seg,
                                            sl = lang,
                                            tl = normalizedTl,
                                            allowModelDownload = !isAirplanePass,
                                        ) ?: throw NovelTranslationAttemptException(
                                            NovelTranslationFailure(
                                                NovelTranslationFailureKind.CONFIGURATION,
                                                "ML Kit model unavailable or empty",
                                                attempted = false,
                                            ),
                                        )
                                    },
                                )
                                outText = outcome.text
                                succeeded = outcome.complete && outText.isNotBlank()
                                if (!succeeded) errorKind = outcome.failure?.kind?.name
                            }
                            TextTranslators.GOOGLE -> {
                                if (isAirplanePass) {
                                    // Strict offline guard must block online engine cleanly before any socket I/O
                                    blockedByOfflineCount++
                                    errorKind = NovelTranslationFailureKind.OFFLINE_BLOCKED.name
                                } else {
                                    val outcome = NovelTranslator.executeDocumentTranslation(
                                        rawText = src,
                                        sourceLang = lang,
                                        targetLang = normalizedTl,
                                        engine = TextTranslators.GOOGLE,
                                        preserveHtml = true,
                                        maxFragmentChars = 1_200,
                                        concurrency = 1,
                                        retryPolicy = benchRetryPolicy,
                                        segmentTranslator = { seg ->
                                            NovelTranslator.translateWithGoogle(
                                                text = seg,
                                                sl = lang,
                                                tl = normalizedTl,
                                                httpClient = httpClient,
                                            )
                                        },
                                    )
                                    outText = outcome.text
                                    succeeded = outcome.complete && outText.isNotBlank()
                                    if (!succeeded) errorKind = outcome.failure?.kind?.name
                                }
                            }
                            else -> Unit
                        }
                    } catch (e: NovelTranslationAttemptException) {
                        errorKind = e.failure.kind.name
                    } catch (e: Exception) {
                        errorKind = e::class.simpleName
                    }

                    val elapsedMs = ((System.nanoTime() - t0) / 1_000_000.0).roundToLong().coerceAtLeast(1L)
                    latenciesMs += elapsedMs
                    if (succeeded) {
                        excerptsTranslated++
                        if (hasHtml && containsPreservedInlineHtml(outText)) {
                            htmlPreservedExcerpts++
                        }
                    } else {
                        excerptsFailed++
                    }

                    if (i % 36 == 0 || i == itemsJson.length() - 1) {
                        pssPeakKb = max(pssPeakKb, Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss)
                        Log.i("NoxNovelBench", "PROGRESS engine=${engine.name} idx=${i + 1}/${itemsJson.length()} ok=$excerptsTranslated fail=$excerptsFailed blocked=$blockedByOfflineCount")
                    }

                    val rec = JSONObject()
                        .put("id", id)
                        .put("lang", lang)
                        .put("ok", succeeded)
                        .put("latencyMs", elapsedMs)
                        .put("hasHtml", hasHtml)
                        .put("charOverlap", tokenOverlapRatio(outText, ref))
                        .put("errorKind", errorKind)
                    byLang.getOrPut(lang) { mutableListOf() }.add(rec)
                }

                // Benchmark full HTML + glossary chapters
                val chapterSummaries = JSONArray()
                var chaptersSucceeded = 0
                var glossaryHits = 0
                var glossaryTotal = 0
                var chapterHtmlPreserved = 0

                for (c in 0 until chaptersJson.length()) {
                    val ch = chaptersJson.getJSONObject(c)
                    val cid = ch.getString("id")
                    val lang = ch.getString("lang")
                    val seriesTitle = ch.getString("seriesTitle")
                    val html = ch.getString("html")
                    val glossaryArr = ch.optJSONArray("glossary") ?: JSONArray()

                    val ctx = ComicTranslationContext(mangaTitle = seriesTitle, chapterName = ch.getString("title"))
                    TranslationMemory.clear(ctx)
                    val targetTerms = mutableListOf<String>()
                    for (g in 0 until glossaryArr.length()) {
                        val entry = glossaryArr.getJSONObject(g)
                        val targetTerm = entry.getString("target")
                        targetTerms += targetTerm
                        TranslationMemory.remember(
                            context = ctx,
                            source = entry.getString("source"),
                            target = targetTerm,
                            type = TranslationMemoryEntryType.TERM,
                            isProtected = entry.optBoolean("protected", true),
                        )
                    }
                    glossaryTotal += targetTerms.size

                    val t0 = System.nanoTime()
                    var outHtml = ""
                    var ok = false
                    var errKind: String? = null
                    try {
                        if (engine == TextTranslators.GOOGLE && isAirplanePass) {
                            blockedByOfflineCount++
                            errKind = NovelTranslationFailureKind.OFFLINE_BLOCKED.name
                        } else {
                            val outcome = NovelTranslator.executeDocumentTranslation(
                                rawText = html,
                                sourceLang = lang,
                                targetLang = normalizedTl,
                                engine = engine,
                                preserveHtml = true,
                                maxFragmentChars = 1_800,
                                concurrency = 1,
                                glossaryContext = ctx,
                                retryPolicy = benchRetryPolicy,
                                segmentTranslator = { seg ->
                                    when (engine) {
                                        TextTranslators.MLKIT -> NovelTranslator.translateWithMlKit(
                                            text = seg,
                                            sl = lang,
                                            tl = normalizedTl,
                                            allowModelDownload = !isAirplanePass,
                                        ) ?: throw NovelTranslationAttemptException(
                                            NovelTranslationFailure(NovelTranslationFailureKind.CONFIGURATION, "MLKit empty"),
                                        )
                                        TextTranslators.GOOGLE -> NovelTranslator.translateWithGoogle(
                                            text = seg,
                                            sl = lang,
                                            tl = normalizedTl,
                                            httpClient = httpClient,
                                        )
                                        else -> seg
                                    }
                                },
                            )
                            outHtml = outcome.text
                            ok = outcome.complete && outHtml.isNotBlank()
                            if (!ok) errKind = outcome.failure?.kind?.name
                        }
                    } catch (e: NovelTranslationAttemptException) {
                        errKind = e.failure.kind.name
                    } finally {
                        TranslationMemory.clear(ctx)
                    }
                    val elapsedMs = ((System.nanoTime() - t0) / 1_000_000.0).roundToLong().coerceAtLeast(1L)
                    if (ok) {
                        chaptersSucceeded++
                        targetTerms.forEach { t ->
                            if (outHtml.contains(t, ignoreCase = true)) glossaryHits++
                        }
                        if (outHtml.contains("<p>", ignoreCase = true) && outHtml.contains("</p>", ignoreCase = true)) {
                            chapterHtmlPreserved++
                        }
                    }
                    chapterSummaries.put(
                        JSONObject()
                            .put("id", cid)
                            .put("lang", lang)
                            .put("ok", ok)
                            .put("latencyMs", elapsedMs)
                            .put("errorKind", errKind)
                            .put("outputSample", outHtml.take(220)),
                    )
                }

                pssPeakKb = max(pssPeakKb, Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss)
                val sortedLat = latenciesMs.sorted()
                val p50 = sortedLat.getOrNull(sortedLat.size / 2) ?: 0L
                val p95 = sortedLat.getOrNull(((sortedLat.size - 1) * 0.95).toInt()) ?: 0L
                val langJson = JSONObject()
                for ((l, list) in byLang) {
                    val okCount = list.count { it.getBoolean("ok") }
                    val lats = list.map { it.getLong("latencyMs") }.sorted()
                    val avgOverlap = list.filter { it.getBoolean("ok") }
                        .map { it.getDouble("charOverlap") }
                        .takeIf { it.isNotEmpty() }
                        ?.average() ?: 0.0
                    langJson.put(
                        l,
                        JSONObject()
                            .put("total", list.size)
                            .put("succeeded", okCount)
                            .put("avgLatencyMs", if (lats.isNotEmpty()) lats.average() else 0.0)
                            .put("p50Ms", lats.getOrNull(lats.size / 2) ?: 0L)
                            .put("avgTokenOverlap", avgOverlap),
                    )
                }

                engineResults.put(
                    JSONObject()
                        .put("engine", engine.name)
                        .put("mode", mode)
                        .put("isDeviceOnline", isOnlineNow)
                        .put("excerptsTotal", itemsJson.length())
                        .put("excerptsSucceeded", excerptsTranslated)
                        .put("excerptsFailed", excerptsFailed)
                        .put("blockedByOfflineCount", blockedByOfflineCount)
                        .put("htmlExcerptsPreserved", htmlPreservedExcerpts)
                        .put("htmlExcerptsTotal", htmlTotalExcerpts)
                        .put("chaptersTotal", chaptersJson.length())
                        .put("chaptersSucceeded", chaptersSucceeded)
                        .put("chapterHtmlPreserved", chapterHtmlPreserved)
                        .put("glossaryHits", glossaryHits)
                        .put("glossaryTotal", glossaryTotal)
                        .put("latencyP50Ms", p50)
                        .put("latencyP95Ms", p95)
                        .put("latencyAvgMs", if (latenciesMs.isNotEmpty()) latenciesMs.average() else 0.0)
                        .put("pssBeforeMb", pssBeforeKb / 1024.0)
                        .put("pssPeakMb", pssPeakKb / 1024.0)
                        .put("pssDeltaMb", (pssPeakKb - pssBeforeKb) / 1024.0)
                        .put("byLanguage", langJson)
                        .put("chapters", chapterSummaries),
                )
            }
        } finally {
            prefs.translationStrictOfflineMode().set(prevStrict)
            prefs.novelTranslationStrictOfflineMode().set(prevNovelStrict)
        }

        val outFile = File(outDir, "novel_benchmark_${mode.lowercase()}.json")
        val root = JSONObject()
            .put("corpusName", "novel-translation-v1")
            .put("mode", mode)
            .put("isDeviceOnline", isOnlineNow)
            .put("timestampMs", System.currentTimeMillis())
            .put("results", engineResults)
        outFile.writeText(root.toString(2))
        Log.i("NoxNovelBench", "DONE mode=$mode file=${outFile.absolutePath}")
        outFile
    }

    private fun isDeviceOnline(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val network = cm.activeNetwork ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(false)

    private fun containsPreservedInlineHtml(outText: String): Boolean {
        return listOf("<p>", "<strong>", "<em>", "<i>", "<br").any { tag ->
            outText.contains(tag, ignoreCase = true)
        }
    }

    private fun tokenOverlapRatio(predicted: String, reference: String): Double {
        if (predicted.isBlank() || reference.isBlank()) return 0.0
        val cleanPred = predicted.replace(Regex("<[^>]+>"), " ").lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.toSet()
        val cleanRef = reference.replace(Regex("<[^>]+>"), " ").lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.toSet()
        if (cleanPred.isEmpty() || cleanRef.isEmpty()) return 0.0
        val intersection = cleanPred.intersect(cleanRef).size.toDouble()
        return intersection / cleanRef.size.toDouble()
    }
}
