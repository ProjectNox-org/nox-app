package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.translation.data.TranslationFont
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TextTranslators
import eu.kanade.translation.translator.TranslationFallbackEngine
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableMap
import tachiyomi.domain.translation.TranslationLlmProvider
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import tachiyomi.core.common.preference.Preference as PreferenceData

internal enum class TranslationEngineSetting {
    LLM_API_KEY,
    LLM_MODEL,
    DEEPL_API_KEY,
}

internal fun translationEngineSettings(engine: TextTranslators): List<TranslationEngineSetting> {
    return when (engine) {
        TextTranslators.GEMINI,
        TextTranslators.GROQ,
        -> listOf(
            TranslationEngineSetting.LLM_API_KEY,
            TranslationEngineSetting.LLM_MODEL,
        )
        TextTranslators.DEEPL -> listOf(TranslationEngineSetting.DEEPL_API_KEY)
        TextTranslators.MLKIT,
        TextTranslators.GOOGLE,
        -> emptyList()
    }
}

object SettingsTranslationScreen : SearchableSettings {
    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = ATMR.strings.pref_category_translations

    @Composable
    override fun getPreferences(): List<Preference> {
        val translationPreferences = remember { Injekt.get<TranslationPreferences>() }
        var llmModelPickerTarget by remember {
            mutableStateOf<Pair<TranslationLlmProvider, PreferenceData<String>>?>(null)
        }

        llmModelPickerTarget?.let { (provider, targetPreference) ->
            val apiKey by translationPreferences.llmApiKey(provider).collectAsState()
            when (provider) {
                TranslationLlmProvider.GROQ -> GroqModelsDialog(
                    preference = targetPreference,
                    apiKey = apiKey,
                    onDismissRequest = { llmModelPickerTarget = null },
                )
                TranslationLlmProvider.GEMINI -> GeminiModelsDialog(
                    preference = targetPreference,
                    apiKey = apiKey,
                    onDismissRequest = { llmModelPickerTarget = null },
                )
            }
        }

        return listOf(
            Preference.PreferenceItem.SwitchPreference(
                preference = translationPreferences.translateSoundEffects(),
                title = stringResource(ATMR.strings.pref_translate_sound_effects),
                subtitle = stringResource(ATMR.strings.pref_translate_sound_effects_summary),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = translationPreferences.translationFont(),
                title = stringResource(ATMR.strings.pref_reader_font),
                entries = TranslationFont.selectableEntries
                    .associate { it.preferenceValue to it.label }
                    .toImmutableMap(),
            ),
            getTranslationLangGroup(translationPreferences),
            getTranslatioEngineGroup(
                translationPreferences = translationPreferences,
                onLlmModelPicker = { provider, pref -> llmModelPickerTarget = provider to pref },
            ),
            getNovelTranslationGroup(
                translationPreferences = translationPreferences,
                onLlmModelPicker = { provider, pref -> llmModelPickerTarget = provider to pref },
            ),
            getTranslatioAdvancedGroup(translationPreferences),
        )
    }

    @Composable
    private fun getNovelTranslationGroup(
        translationPreferences: TranslationPreferences,
        onLlmModelPicker: (TranslationLlmProvider, PreferenceData<String>) -> Unit,
    ): Preference.PreferenceGroup {
        val engines = TextTranslators.entries
        val novelEnginePref = translationPreferences.novelTranslationEngine()
        val selectedNovelEngineValue by novelEnginePref.collectAsState()
        val selectedNovelEngine = engines.getOrNull(selectedNovelEngineValue) ?: TextTranslators.GOOGLE
        val engineSettings = translationEngineSettings(selectedNovelEngine)
        val llmProvider = selectedNovelEngine.llmProvider
        androidx.compose.runtime.LaunchedEffect(llmProvider) {
            llmProvider?.let(translationPreferences::migrateLegacyLlmSettings)
        }

        val items = buildList<Preference.PreferenceItem<out Any, out Any>> {
            add(
                Preference.PreferenceItem.SwitchPreference(
                    preference = translationPreferences.autoTranslateNovels(),
                    title = stringResource(ATMR.strings.pref_auto_translate_novels),
                    subtitle = stringResource(ATMR.strings.pref_auto_translate_novels_summary),
                ),
            )
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = novelEnginePref,
                    title = stringResource(ATMR.strings.pref_translator_engine),
                    entries = mapOf(
                        TextTranslators.GOOGLE.ordinal to getTranslatorLabel(TextTranslators.GOOGLE),
                        TextTranslators.GEMINI.ordinal to getTranslatorLabel(TextTranslators.GEMINI),
                        TextTranslators.GROQ.ordinal to getTranslatorLabel(TextTranslators.GROQ),
                        TextTranslators.DEEPL.ordinal to getTranslatorLabel(TextTranslators.DEEPL),
                    ).toImmutableMap(),
                ),
            )
            if (TranslationEngineSetting.LLM_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.llmApiKey(requireNotNull(llmProvider)),
                        subtitle = stringResource(ATMR.strings.pref_sub_engine_api_key),
                        title = stringResource(ATMR.strings.pref_engine_api_key),
                    ),
                )
            }
            if (TranslationEngineSetting.LLM_MODEL in engineSettings) {
                val provider = requireNotNull(llmProvider)
                val modelPreference = translationPreferences.novelLlmModel(provider)
                val pickerLabel = getLlmModelsActionLabel(provider)
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = modelPreference,
                        title = "${stringResource(ATMR.strings.pref_engine_model)} (Novel)",
                        secondaryActionLabel = pickerLabel,
                        onSecondaryAction = { onLlmModelPicker(provider, modelPreference) },
                    ),
                )
            }
            if (TranslationEngineSetting.DEEPL_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.deepLApiKey(),
                        subtitle = stringResource(ATMR.strings.pref_sub_deepl_api_key),
                        title = stringResource(ATMR.strings.pref_deepl_api_key),
                    ),
                )
            }
        }

        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.novels),
            preferenceItems = items,
        )
    }

    @Composable
    private fun getOcrEngineGroup(
        translationPreferences: TranslationPreferences,
    ): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_ocr),
            // The PaddleOCR/DBNet engine (and its ~100 MB native payload) is not shipped in Nox;
            // translation always uses ML Kit.
            preferenceItems = persistentListOf(),
        )
    }

    @Composable
    private fun getTranslationLangGroup(
        translationPreferences: TranslationPreferences,
    ): Preference.PreferenceGroup {
        val fromLangs = TextRecognizerLanguage.entries
        val toLangs = TextTranslatorLanguage.entries
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_setup),
            preferenceItems = persistentListOf(
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.translateFromLanguage(),
                    title = stringResource(ATMR.strings.pref_translate_from),
                    entries = fromLangs.associate { it.name to getSourceLanguageLabel(it) }.toImmutableMap(),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.translateToLanguage(),
                    title = stringResource(ATMR.strings.pref_translate_to),
                    entries = toLangs.associate { it.name to it.label }.toImmutableMap(),
                ),
            ),
        )
    }

    @Composable
    private fun getTranslatioEngineGroup(
        translationPreferences: TranslationPreferences,
        onLlmModelPicker: (TranslationLlmProvider, PreferenceData<String>) -> Unit,
    ): Preference.PreferenceGroup {
        val engines = TextTranslators.entries
        val enginePreference = translationPreferences.translationEngine()
        val selectedEngineValue by enginePreference.collectAsState()
        val selectedEngine = engines.getOrNull(selectedEngineValue) ?: TextTranslators.MLKIT
        val engineSettings = translationEngineSettings(selectedEngine)
        val llmProvider = selectedEngine.llmProvider
        androidx.compose.runtime.LaunchedEffect(llmProvider) {
            llmProvider?.let(translationPreferences::migrateLegacyLlmSettings)
        }
        val items = buildList<Preference.PreferenceItem<out Any, out Any>> {
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = enginePreference,
                    title = stringResource(ATMR.strings.pref_translator_engine),
                    entries = engines.withIndex()
                        .associate { it.index to getTranslatorLabel(it.value) }
                        .toImmutableMap(),
                ),
            )
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.translationFallbackEngine(),
                    title = stringResource(ATMR.strings.pref_translation_fallback),
                    entries = TranslationFallbackEngine.entries
                        .associate { it.preferenceValue to getFallbackLabel(it) }
                        .toImmutableMap(),
                ),
            )
            if (TranslationEngineSetting.LLM_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.llmApiKey(requireNotNull(llmProvider)),
                        subtitle = stringResource(ATMR.strings.pref_sub_engine_api_key),
                        title = stringResource(ATMR.strings.pref_engine_api_key),
                    ),
                )
            }
            if (TranslationEngineSetting.LLM_MODEL in engineSettings) {
                val provider = requireNotNull(llmProvider)
                val modelPreference = translationPreferences.llmModel(provider)
                val pickerLabel = getLlmModelsActionLabel(provider)
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = modelPreference,
                        title = stringResource(ATMR.strings.pref_engine_model),
                        secondaryActionLabel = pickerLabel,
                        onSecondaryAction = { onLlmModelPicker(provider, modelPreference) },
                    ),
                )
            }
            if (TranslationEngineSetting.DEEPL_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.deepLApiKey(),
                        subtitle = stringResource(ATMR.strings.pref_sub_deepl_api_key),
                        title = stringResource(ATMR.strings.pref_deepl_api_key),
                    ),
                )
            }
        }
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_engine),
            preferenceItems = items,
        )
    }

    @Composable
    private fun getTranslatioAdvancedGroup(
        translationPreferences: TranslationPreferences,
    ): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_advanced),
            preferenceItems = persistentListOf(
                Preference.PreferenceItem.EditTextPreference(
                    preference = translationPreferences.translationEngineTemperature(),
                    title = stringResource(ATMR.strings.pref_engine_temperature),
                ),
                Preference.PreferenceItem.EditTextPreference(
                    preference = translationPreferences.translationEngineMaxOutputTokens(),
                    title = stringResource(ATMR.strings.pref_engine_max_output),
                ),
            ),
        )
    }

    @Composable
    private fun getSourceLanguageLabel(language: TextRecognizerLanguage): String {
        return when (language) {
            TextRecognizerLanguage.CHINESE -> stringResource(ATMR.strings.language_chinese)
            TextRecognizerLanguage.JAPANESE -> stringResource(ATMR.strings.language_japanese)
            TextRecognizerLanguage.KOREAN -> stringResource(ATMR.strings.language_korean)
            TextRecognizerLanguage.ENGLISH -> stringResource(ATMR.strings.language_english)
        }
    }

    @Composable
    private fun getTranslatorLabel(translator: TextTranslators): String {
        return when (translator) {
            TextTranslators.MLKIT -> stringResource(ATMR.strings.translator_mlkit)
            TextTranslators.GOOGLE -> stringResource(ATMR.strings.translator_google)
            TextTranslators.GEMINI -> stringResource(ATMR.strings.translator_gemini)
            TextTranslators.GROQ -> stringResource(ATMR.strings.translator_groq)
            TextTranslators.DEEPL -> "DeepL"
        }
    }

    @Composable
    private fun getFallbackLabel(fallback: TranslationFallbackEngine): String {
        return when (fallback) {
            TranslationFallbackEngine.NONE -> stringResource(ATMR.strings.translation_fallback_none)
            TranslationFallbackEngine.ML_KIT -> stringResource(ATMR.strings.translator_mlkit)
            TranslationFallbackEngine.GOOGLE -> stringResource(ATMR.strings.translator_google)
        }
    }

    @Composable
    private fun getOcrEngineLabel(engine: OcrEngineType): String {
        return when (engine) {
            OcrEngineType.ML_KIT -> stringResource(ATMR.strings.ocr_mlkit)
            OcrEngineType.PADDLE_OCR -> stringResource(ATMR.strings.ocr_paddle_english)
        }
    }

    @Composable
    private fun getLlmModelsActionLabel(provider: TranslationLlmProvider): String {
        return when (provider) {
            TranslationLlmProvider.GROQ -> stringResource(ATMR.strings.pref_groq_models)
            TranslationLlmProvider.GEMINI -> stringResource(ATMR.strings.pref_gemini_models)
        }
    }
}
