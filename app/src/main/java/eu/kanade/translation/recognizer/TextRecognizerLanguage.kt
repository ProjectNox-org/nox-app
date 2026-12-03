package eu.kanade.translation.recognizer

import com.google.mlkit.nl.translate.TranslateLanguage
import tachiyomi.core.common.preference.Preference

enum class TextRecognizerLanguage(var code: String, val label: String) {
    CHINESE(TranslateLanguage.CHINESE, "Chinese (trad/sim)"),
    JAPANESE(TranslateLanguage.JAPANESE, "Japanese"),
    KOREAN(TranslateLanguage.KOREAN, "Korean"),
    ENGLISH(TranslateLanguage.ENGLISH, "English"),
    ;

    companion object {
        const val AUTO_PREF_VALUE = "AUTO"

        fun fromPref(
            pref: Preference<String>,
            sourceLangCode: String? = null,
        ): TextRecognizerLanguage = resolveSourceLanguage(pref, sourceLangCode)

        fun resolveSourceLanguage(
            pref: Preference<String>,
            sourceLangCode: String? = null,
        ): TextRecognizerLanguage {
            val raw = pref.get().trim()
            if (raw.isEmpty() || raw.equals(AUTO_PREF_VALUE, ignoreCase = true)) {
                return forSourceLangCode(sourceLangCode)
            }
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: forSourceLangCode(sourceLangCode)
        }

        fun forSourceLangCode(langCode: String?): TextRecognizerLanguage {
            val clean = langCode?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
            return when (clean) {
                "ja", "jp", "japanese" -> JAPANESE
                "ko", "kr", "korean" -> KOREAN
                "zh", "cn", "chinese" -> CHINESE
                else -> ENGLISH
            }
        }
    }
}
