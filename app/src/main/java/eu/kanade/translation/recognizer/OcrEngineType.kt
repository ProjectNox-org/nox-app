package eu.kanade.translation.recognizer

import tachiyomi.core.common.preference.Preference

enum class OcrEngineType(val preferenceValue: Int) {
    ML_KIT(0),
    PADDLE_OCR(1),
    ;

    fun supports(language: TextRecognizerLanguage): Boolean = true

    companion object {
        // PaddleOCR is not shipped in Nox; any stored value falls back to the ML Kit engine.
        fun fromPreferenceValue(@Suppress("UNUSED_PARAMETER") value: Int): OcrEngineType = ML_KIT

        fun fromPref(preference: Preference<Int>): OcrEngineType {
            val storedValue = preference.get()
            val type = fromPreferenceValue(storedValue)
            if (type.preferenceValue != storedValue) {
                preference.set(ML_KIT.preferenceValue)
            }
            return type
        }
    }
}
