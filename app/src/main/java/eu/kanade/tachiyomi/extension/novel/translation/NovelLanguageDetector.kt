package eu.kanade.tachiyomi.extension.novel.translation

import java.util.Collections

/**
 * Fast, zero-network local language detector for novel chapters. Runs once per chapter on a
 * stripped text sample and caches the detected ISO code by [chapterId] so scrolling or paragraph
 * rendering never repeats language detection work.
 */
internal object NovelLanguageDetector {

    private const val MAX_SAMPLE_CHARS = 1_800
    private const val MAX_CACHE_ENTRIES = 128

    private val HTML_STRIP_SCRIPT_STYLE = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
    private val HTML_TAG = Regex("<[^>]+>")
    private val IMAGE_TOKEN = Regex("""\[\[IMG:[^\]]+\]\]""")
    private val WORD_SPLIT = Regex("""[^\p{L}]+""")

    private val detectedByChapterId: MutableMap<Long, String> = Collections.synchronizedMap(
        object : LinkedHashMap<Long, String>(MAX_CACHE_ENTRIES, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, String>?): Boolean {
                return size > MAX_CACHE_ENTRIES
            }
        },
    )

    private val STOPWORDS: Map<String, Set<String>> = mapOf(
        "pt" to setOf(
            "os", "as", "um", "uma", "em", "no", "na", "nos", "nas", "do", "da", "dos", "das",
            "ao", "aos", "que", "não", "nao", "para", "com", "como", "mais", "mas", "por", "seu",
            "sua", "foi", "era", "havia", "ele", "ela", "isso", "esta", "está", "você", "voce",
            "muito", "quando", "sobre", "entre", "ainda", "então", "entao", "também", "tambem",
            "são", "daquela", "daquele", "disse", "tudo", "porque",
        ),
        "es" to setOf(
            "el", "la", "lo", "los", "las", "un", "una", "en", "al", "del", "es", "que", "los",
            "para", "con", "sin", "como", "más", "pero", "por", "sus", "fue", "era", "él", "ella",
            "esto", "está", "muy", "cuando", "mientras", "entre", "sobre", "había", "habia",
            "también", "tambien", "donde", "entonces", "todo", "aunque", "quien", "dijo",
        ),
        "en" to setOf(
            "the", "and", "that", "have", "for", "not", "with", "you", "this", "but", "his", "her",
            "from", "they", "she", "which", "would", "there", "their", "what", "about", "when", "were",
            "said", "could", "into", "your", "only", "been", "before",
        ),
        "fr" to setOf(
            "les", "des", "une", "que", "est", "pour", "dans", "qui", "pas", "sur", "avec", "plus",
            "mais", "elle", "nous", "vous", "tout", "comme", "était", "etait", "aussi", "cette",
            "fait", "leurs", "entre", "sans", "donc",
        ),
        "de" to setOf(
            "der", "die", "und", "den", "von", "zu", "das", "mit", "sich", "des", "auf", "für",
            "ist", "nicht", "ein", "eine", "als", "auch", "nach", "wie", "bei", "aus", "noch",
            "aber", "wenn", "man", "war", "werden",
        ),
        "it" to setOf(
            "che", "non", "per", "una", "con", "sono", "della", "delle", "degli", "nella", "come",
            "più", "piu", "anche", "questo", "questa", "stato", "stata", "era", "loro", "quando",
            "tutto", "sempre", "quello", "dove",
        ),
    )

    fun detectChapterLanguage(
        chapterId: Long,
        rawText: String,
        sourceHint: String? = null,
    ): String {
        if (chapterId > 0L) {
            detectedByChapterId[chapterId]?.let { return it }
        }
        val detected = detectFromText(rawText, sourceHint)
        if (chapterId > 0L && detected.isNotBlank()) {
            detectedByChapterId[chapterId] = detected
        }
        return detected
    }

    fun clearCache(chapterId: Long? = null) {
        if (chapterId == null) {
            detectedByChapterId.clear()
        } else {
            detectedByChapterId.remove(chapterId)
        }
    }

    fun normalizeCode(code: String?): String {
        val clean = code?.trim()?.lowercase().orEmpty()
        if (clean.isBlank() || clean == "all" || clean == "multi") return ""
        return when {
            clean == "in" || clean.startsWith("id") -> "id"
            clean.startsWith("zh") -> "zh"
            clean.startsWith("pt") -> "pt"
            clean.startsWith("es") -> "es"
            clean.startsWith("en") -> "en"
            clean.startsWith("ja") || clean == "jp" -> "ja"
            clean.startsWith("ko") || clean == "kr" -> "ko"
            else -> clean.substringBefore('-').substringBefore('_')
        }
    }

    fun isSameLanguage(sourceCode: String?, targetCode: String?): Boolean {
        val s = normalizeCode(sourceCode)
        val t = normalizeCode(targetCode)
        return s.isNotEmpty() && t.isNotEmpty() && s == t
    }

    fun detectFromText(rawText: String, sourceHint: String? = null): String {
        val sample = IMAGE_TOKEN.replace(
            HTML_TAG.replace(HTML_STRIP_SCRIPT_STYLE.replace(rawText, " "), " "),
            " ",
        ).replace(Regex("\\s+"), " ").trim().take(MAX_SAMPLE_CHARS)

        val fallbackHint = normalizeCode(sourceHint).ifEmpty { "en" }
        if (sample.isEmpty()) return fallbackHint

        var jaKana = 0
        var koHangul = 0
        var cjkIdeographs = 0
        var cyrillic = 0
        var arabic = 0
        var latin = 0

        for (ch in sample) {
            when {
                ch in '\u3040'..'\u30FF' -> jaKana++
                ch in '\uAC00'..'\uD7AF' || ch in '\u1100'..'\u11FF' -> koHangul++
                ch in '\u4E00'..'\u9FFF' -> cjkIdeographs++
                ch in '\u0400'..'\u04FF' -> cyrillic++
                ch in '\u0600'..'\u06FF' -> arabic++
                ch in 'A'..'Z' || ch in 'a'..'z' || ch in '\u00C0'..'\u024F' -> latin++
            }
        }

        if (jaKana >= 6 || (jaKana >= 2 && cjkIdeographs > 0 && jaKana * 4 >= latin)) return "ja"
        if (koHangul >= 6 || (koHangul >= 2 && koHangul >= latin)) return "ko"
        if (cjkIdeographs >= 12 && jaKana == 0 && koHangul == 0 && cjkIdeographs * 2 >= latin) return "zh"
        if (cyrillic >= 10 && cyrillic >= latin) return "ru"
        if (arabic >= 10 && arabic >= latin) return "ar"

        val words = WORD_SPLIT.split(sample.lowercase()).filter { it.length >= 2 }
        if (words.size < 4) {
            return fallbackHint
        }

        val scores = HashMap<String, Int>(STOPWORDS.size)
        STOPWORDS.forEach { (lang, sw) ->
            var score = 0
            words.forEach { w -> if (w in sw) score += 3 }
            scores[lang] = score
        }

        // Diacritic fingerprints strongly separate Romance / Germanic scripts
        for (ch in sample) {
            when (ch) {
                'ã', 'õ', 'Ã', 'Õ', 'ê', 'Ê' -> scores["pt"] = (scores["pt"] ?: 0) + 4
                'ç', 'Ç' -> {
                    scores["pt"] = (scores["pt"] ?: 0) + 2
                    scores["fr"] = (scores["fr"] ?: 0) + 2
                }
                'ñ', 'Ñ', '¿', '¡' -> scores["es"] = (scores["es"] ?: 0) + 5
                'ß', 'ä', 'ö', 'ü', 'Ä', 'Ö', 'Ü' -> scores["de"] = (scores["de"] ?: 0) + 4
                'è', 'à', 'ù', 'œ' -> scores["fr"] = (scores["fr"] ?: 0) + 2
                'ì', 'ò' -> scores["it"] = (scores["it"] ?: 0) + 2
            }
        }

        val ranked = scores.entries.sortedByDescending { it.value }
        val top = ranked.firstOrNull()
        val second = ranked.getOrNull(1)
        if (top == null || top.value < 6) {
            return fallbackHint
        }
        if (second != null && top.value - second.value <= 2 && top.value < 12) {
            // Tie-breaker honors reliable source language tag if close
            if (fallbackHint == top.key || fallbackHint == second.key) {
                return fallbackHint
            }
        }
        return top.key
    }
}
