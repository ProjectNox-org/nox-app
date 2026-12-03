package eu.kanade.translation

import eu.kanade.translation.memory.TranslationGlossary
import eu.kanade.translation.memory.TranslationMemoryEntry
import eu.kanade.translation.memory.TranslationMemoryEntryType
import eu.kanade.translation.recognizer.OcrEngine
import eu.kanade.translation.recognizer.OcrEngineManager
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.OcrImage
import eu.kanade.translation.recognizer.OcrPage
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.MLKitTranslator
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.postEditMachineTranslation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class NoxRodada032FinalClosureTest {

    @Test
    fun `mlkit repetition guard detects looping and collapses degenerate tokens`() {
        assertTrue(MLKitTranslator.hasRepetitiveLoop("待っ 待っ 待っ 待っ!!"))
        assertTrue(MLKitTranslator.hasRepetitiveLoop("剑气划破长空 剑气划破长空 剑气划破长空 剑气划破长空"))
        assertFalse(MLKitTranslator.hasRepetitiveLoop("Ei você! Pare aí mesmo!"))

        val collapsed = MLKitTranslator.collapseDegenerateRepetitions("待っ 待っ 待っ 待っ")
        assertEquals("待っ", collapsed)

        val punctNorm = MLKitTranslator.normalizeAsianPunctuationForMt("田中先輩！どうした…「今すぐ」！？")
        assertFalse(punctNorm.contains('！'))
        assertFalse(punctNorm.contains('…'))
        assertTrue(punctNorm.contains("?!"))
    }

    @Test
    fun `pt-br post editor normalizes asian punctuation while keeping honorifics intact`() {
        val out = postEditMachineTranslation(
            sourceText = "Tanaka-senpai！どうした。",
            translatedText = "Tanaka-senpai ！ O que houve 。 Estou a chegar de comboio .",
            targetLanguage = TextTranslatorLanguage.PORTUGUESE,
        )
        assertTrue(out.contains("Tanaka-senpai!"))
        assertTrue(out.contains("O que houve."))
        assertTrue(out.contains("Estou chegando de trem."))
        assertFalse(out.contains('！'))
        assertFalse(out.contains('。'))
    }

    @Test
    fun `glossary tolerant regex restores slightly mutated protected token`() {
        val entry = TranslationMemoryEntry(
            source = "五条悟",
            target = "Gojo Satoru",
            type = TranslationMemoryEntryType.NAME,
            isProtected = true,
        )
        val prepared = TranslationGlossary.prepare("五条悟が来た。", listOf(entry))
        val restored = TranslationGlossary.resolve(
            prepared = prepared,
            translatedText = "Yomotsu term 0000 Zxq chegou.",
            entries = listOf(entry),
        )
        assertEquals("Gojo Satoru chegou.", restored)

        val restoredWithoutSuffix = TranslationGlossary.resolve(
            prepared = prepared,
            translatedText = "Yomotsuterm 0 apareceu.",
            entries = listOf(entry),
        )
        assertEquals("Gojo Satoru apareceu.", restoredWithoutSuffix)
    }

    @Test
    fun `ocr engine manager releases engine under memory pressure`(): Unit = runBlocking {
        var releases = 0
        val manager = OcrEngineManager { type, lang ->
            object : OcrEngine {
                override val type: OcrEngineType = type
                override val language: TextRecognizerLanguage = lang
                override suspend fun recognize(image: OcrImage): OcrPage = OcrPage(100, 100, emptyList())
                override suspend fun release() {
                    releases++
                }
            }
        }
        manager.withEngine(OcrEngineType.AUTO_SMART, TextRecognizerLanguage.ENGLISH) { }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        manager.releaseAsyncOnMemoryPressure(scope)
        delay(50)
        assertEquals(1, releases)
    }

    @Test
    fun `manifest queries discord package and telegram manager uses concise toolbar title`() {
        val candidates = listOf(
            File("app/src/main/AndroidManifest.xml"),
            File("src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.exists() }
        if (manifest != null) {
            val content = manifest.readText()
            assertTrue(content.contains("com.discord"))
        }

        val screenCandidates = listOf(
            File("app/src/main/java/eu/kanade/presentation/more/settings/screen/TelegramCloudManagerScreen.kt"),
            File("src/main/java/eu/kanade/presentation/more/settings/screen/TelegramCloudManagerScreen.kt"),
        )
        val screen = screenCandidates.firstOrNull { it.exists() }
        if (screen != null) {
            assertTrue(screen.readText().contains("telegram_cloud_toolbar_title"))
        }
    }

    @Test
    fun `app display name is Project Nox while preserving Nox AutoTranslate and org_projectnox_nox`() {
        val baseStringsCandidates = listOf(
            File("i18n/src/commonMain/moko-resources/base/strings.xml"),
            File("../i18n/src/commonMain/moko-resources/base/strings.xml"),
        )
        val baseStrings = baseStringsCandidates.firstOrNull { it.exists() }
        if (baseStrings != null) {
            val xml = baseStrings.readText()
            assertTrue(xml.contains("<string name=\"app_name\" translatable=\"false\">Project Nox</string>"))
            assertTrue(xml.contains("Showcase"))
            assertTrue(xml.contains("bg_nox_cosmic"))
            assertTrue(xml.contains("theme_nox_obsidian_purple"))
        }

        val gradleCandidates = listOf(
            File("app/build.gradle.kts"),
            File("build.gradle.kts"),
        )
        val gradle = gradleCandidates.firstOrNull { it.exists() }
        if (gradle != null) {
            assertTrue(gradle.readText().contains("org.projectnox.nox"))
        }
    }
}
