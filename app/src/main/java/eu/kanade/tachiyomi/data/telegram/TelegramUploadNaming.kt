package eu.kanade.tachiyomi.data.telegram

import tachiyomi.domain.telegram.TelegramPreferences
import java.util.Locale

enum class TelegramUploadNamingMode {
    PRESERVE_ORIGINAL,
    AUTO_ORGANIZED,
    CUSTOM_TEMPLATE,
    ;

    companion object {
        fun fromPref(raw: String): TelegramUploadNamingMode =
            entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: PRESERVE_ORIGINAL
    }
}

/**
 * Generates clean, Unicode/PT-BR-preserving, path-traversal-safe filenames (`<= 180` chars) for
 * Telegram Cloud uploads so internal staging tokens such as `tg_upload_*` or `tg_local_upload_*`
 * never appear as the visible document filename inside Telegram.
 */
object TelegramUploadNaming {

    private const val MAX_FILENAME_CHARS = 180
    private val INTERNAL_PREFIX_REGEX = Regex("""^(?:tg_local_upload|tg_upload)(?:_\d+)+_?""", RegexOption.IGNORE_CASE)
    private val CONTROL_OR_INVALID_CHARS = Regex("""[\u0000-\u001F\u007F<>:"/\\|?*]""")
    private val MULTI_SPACE = Regex("""\s+""")

    fun buildCleanFilename(
        mode: TelegramUploadNamingMode,
        customTemplate: String,
        originalName: String?,
        mangaTitle: String,
        chapterName: String,
        volume: String = "",
        lang: String = "",
        fallbackExtension: String = "cbz",
    ): String {
        val rawOriginal = sanitizeComponent(stripInternalPrefix(originalName.orEmpty()))
        val detectedExt = extractExtension(rawOriginal).ifBlank {
            normalizeExtension(fallbackExtension).ifBlank { "cbz" }
        }
        val origStem = stripExtension(rawOriginal, detectedExt)

        val cleanTitle = sanitizeComponent(mangaTitle).ifBlank { "Obra" }
        val cleanChapter = sanitizeComponent(chapterName).ifBlank { origStem.ifBlank { "Capitulo" } }
        val cleanVolume = sanitizeComponent(volume)
        val cleanLang = sanitizeComponent(lang)

        val candidateStem = when (mode) {
            TelegramUploadNamingMode.PRESERVE_ORIGINAL -> {
                origStem.ifBlank { "$cleanTitle - $cleanChapter" }
            }
            TelegramUploadNamingMode.AUTO_ORGANIZED -> {
                if (cleanTitle.equals(cleanChapter, ignoreCase = true) ||
                    cleanChapter.startsWith(cleanTitle, ignoreCase = true)
                ) {
                    cleanChapter
                } else {
                    "$cleanTitle - $cleanChapter"
                }
            }
            TelegramUploadNamingMode.CUSTOM_TEMPLATE -> {
                val tpl = customTemplate.trim().ifBlank { "{title} - {chapter}.{ext}" }
                val expanded = tpl
                    .replace("{title}", cleanTitle)
                    .replace("{chapter}", cleanChapter)
                    .replace("{volume}", cleanVolume)
                    .replace("{lang}", cleanLang)
                    .replace("{ext}", detectedExt)
                val stripped = stripInternalPrefix(expanded)
                val maybeStem = stripExtension(sanitizeComponent(stripped), detectedExt)
                maybeStem.ifBlank { "$cleanTitle - $cleanChapter" }
            }
        }

        val finalStem = trimStemToFit(sanitizeStem(candidateStem), detectedExt)
        return "$finalStem.$detectedExt"
    }

    fun buildCleanFilename(
        preferences: TelegramPreferences,
        originalName: String?,
        mangaTitle: String,
        chapterName: String,
        volume: String = "",
        lang: String = "",
        fallbackExtension: String = "cbz",
    ): String {
        return buildCleanFilename(
            mode = TelegramUploadNamingMode.fromPref(preferences.cloudUploadNamingMode.get()),
            customTemplate = preferences.cloudUploadNamingTemplate.get(),
            originalName = originalName,
            mangaTitle = mangaTitle,
            chapterName = chapterName,
            volume = volume,
            lang = lang,
            fallbackExtension = fallbackExtension,
        )
    }

    fun stripInternalPrefix(name: String): String {
        var s = name.trim()
        while (INTERNAL_PREFIX_REGEX.containsMatchIn(s)) {
            val next = INTERNAL_PREFIX_REGEX.replaceFirst(s, "")
            if (next == s) break
            s = next.trimStart('_', '-', ' ')
        }
        return s
    }

    private fun extractExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot >= name.length - 1) return ""
        val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
        return if (ext.length in 2..6 && ext.all { it.isLetterOrDigit() }) ext else ""
    }

    private fun normalizeExtension(raw: String): String {
        val clean = raw.trim().trimStart('.').lowercase(Locale.ROOT)
        return if (clean.length in 2..6 && clean.all { it.isLetterOrDigit() }) clean else ""
    }

    private fun stripExtension(name: String, ext: String): String {
        if (ext.isEmpty()) return name
        val suffix = ".$ext"
        return if (name.endsWith(suffix, ignoreCase = true)) {
            name.dropLast(suffix.length).trim()
        } else {
            name
        }
    }

    private fun sanitizeComponent(raw: String): String {
        var s = raw
            .replace("../", " ")
            .replace("..\\", " ")
            .replace("..", " ")
        s = CONTROL_OR_INVALID_CHARS.replace(s, " ")
        s = MULTI_SPACE.replace(s, " ").trim().trim('.', ' ')
        return s
    }

    private fun sanitizeStem(raw: String): String {
        val clean = sanitizeComponent(stripInternalPrefix(raw))
            .replace(" - - ", " - ")
            .trim('-', '.', ' ')
        return clean.ifBlank { "capitulo" }
    }

    private fun trimStemToFit(stem: String, ext: String): String {
        val maxStemLen = (MAX_FILENAME_CHARS - ext.length - 1).coerceAtLeast(16)
        return if (stem.length <= maxStemLen) stem else stem.take(maxStemLen).trimEnd('.', '-', ' ')
    }
}
