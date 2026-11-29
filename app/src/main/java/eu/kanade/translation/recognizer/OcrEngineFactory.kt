package eu.kanade.translation.recognizer

import android.content.Context

object OcrEngineFactory {

    fun create(
        context: Context,
        type: OcrEngineType,
        language: TextRecognizerLanguage,
    ): OcrEngine {
        require(type.supports(language)) { "PaddleOCR does not support $language" }
        return when (type) {
            OcrEngineType.ML_KIT -> MlKitOcrEngine(context, language)
            // PaddleOCR is not shipped in Nox; stored preferences already fall back to ML Kit.
            OcrEngineType.PADDLE_OCR -> MlKitOcrEngine(context, language)
        }
    }
}
