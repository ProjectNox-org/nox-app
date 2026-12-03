package eu.kanade.translation

import eu.kanade.tachiyomi.extension.novel.translation.NovelLanguageDetector
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslationAttemptException
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslationFailure
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslationFailureKind
import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslator
import eu.kanade.translation.presentation.BalloonTextShaper
import eu.kanade.translation.translator.TextTranslators
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.translation.TranslationPreferences
import java.nio.file.Path
import java.util.Locale

class NoxRodada034LayoutAndNovelAutoTest {

    @Test
    fun `balloon shaper computes weighted visual center away from narrow bottom tail and avoids orphan lines`() {
        // Top chamber wide (0.05..0.95), bottom third narrows sharply into tail (0.42..0.58)
        val topHeavyLeft = listOf(0.18f, 0.06f, 0.05f, 0.08f, 0.25f, 0.42f, 0.44f)
        val topHeavyRight = listOf(0.82f, 0.94f, 0.95f, 0.92f, 0.75f, 0.58f, 0.56f)

        val visualCenter = BalloonTextShaper.computeVisualCenterYFraction(topHeavyLeft, topHeavyRight)
        assertTrue(visualCenter < 0.46f, "Visual center ($visualCenter) should sit in the upper wider chamber")

        val shaped = BalloonTextShaper.solve(
            text = "Nós precisamos defender o portão leste antes que a horda chegue.",
            boxWidthPx = 260f,
            boxHeightPx = 300f,
            contourLeftFractions = topHeavyLeft,
            contourRightFractions = topHeavyRight,
            minFontSizePx = 14f,
            maxFontSizePx = 42f,
            measureWidth = { s, px -> s.length * px * 0.54f },
        )
        assertTrue(shaped.fitsInside)
        assertTrue(shaped.yOffsetPx + shaped.lines.size * shaped.lineHeightPx <= 300f)
        val lastWordCount = shaped.lines.last().split(' ').count { it.isNotBlank() }
        assertTrue(
            shaped.lines.size <= 1 || lastWordCount >= 2 || shaped.lines.last().length >= 5,
            "Balanced wrapping should avoid leaving tiny single-word orphans: ${shaped.lines}",
        )
    }

    @Test
    fun `balloon shaper keeps Portuguese diacritics and multiple balanced lines inside oval and rectangular narration boxes`() {
        val ovalLeft = listOf(0.24f, 0.12f, 0.06f, 0.04f, 0.06f, 0.12f, 0.24f)
        val ovalRight = listOf(0.76f, 0.88f, 0.94f, 0.96f, 0.94f, 0.88f, 0.76f)
        val diacriticResult = BalloonTextShaper.solve(
            text = "ATENÇÃO! ÁGUA, CORAÇÃO E AÇÃO RÁPIDA NA MISSÃO.",
            boxWidthPx = 220f,
            boxHeightPx = 190f,
            contourLeftFractions = ovalLeft,
            contourRightFractions = ovalRight,
            minFontSizePx = 14f,
            maxFontSizePx = 44f,
            measureLineHeight = { px, nominal -> maxOf(nominal, px * 1.18f) },
            measureWidth = { s, px -> s.length * px * 0.56f },
        )
        assertTrue(diacriticResult.fitsInside)
        assertTrue(diacriticResult.fontSizePx >= 14f)
        assertEquals(
            "ATENÇÃO! ÁGUA, CORAÇÃO E AÇÃO RÁPIDA NA MISSÃO.",
            diacriticResult.lines.joinToString(" "),
        )

        val narrationLeft = listOf(0.04f, 0.04f, 0.04f)
        val narrationRight = listOf(0.96f, 0.96f, 0.96f)
        assertEquals(0.5f, BalloonTextShaper.computeVisualCenterYFraction(narrationLeft, narrationRight), 0.02f)
        val narration = BalloonTextShaper.solve(
            text = "Enquanto o sol se punha atrás das ruínas, o grupo avançou em silêncio.",
            boxWidthPx = 320f,
            boxHeightPx = 120f,
            contourLeftFractions = narrationLeft,
            contourRightFractions = narrationRight,
            minFontSizePx = 14f,
            maxFontSizePx = 40f,
            measureWidth = { s, px -> s.length * px * 0.52f },
        )
        assertTrue(narration.fitsInside)
        assertEquals(
            "Enquanto o sol se punha atrás das ruínas, o grupo avançou em silêncio.",
            narration.lines.joinToString(" "),
        )
    }

    @Test
    fun `novel language detector accurately identifies chapters across scripts and latin stopwords`() {
        NovelLanguageDetector.clearCache()

        val enSample = "<p>The hunter stepped into the dungeon and raised his blade before the gate closed.</p>"
        val jaSample = "<p>彼は静かに剣を抜き、暗い迷宮の奥へと歩き出した。</p>"
        val koSample = "<p>그 헌터는 붉은 게이트 앞에서 조용히 마력을 끌어올렸다.</p>"
        val zhSample = "<p>剑修站在山巅之上，望着远方翻涌的云海。</p>"
        val esSample = "<p>El guerrero caminó por el puente mientras la lluvia caía sobre la ciudad.</p>"
        val ptSample = "<p>Não havia mais tempo para esperar por reforços dentro daquela masmorra.</p>"

        assertEquals("en", NovelLanguageDetector.detectChapterLanguage(1001L, enSample, "en"))
        assertEquals("ja", NovelLanguageDetector.detectChapterLanguage(1002L, jaSample, "all"))
        assertEquals("ko", NovelLanguageDetector.detectChapterLanguage(1003L, koSample, "all"))
        assertEquals("zh", NovelLanguageDetector.detectChapterLanguage(1004L, zhSample, "all"))
        assertEquals("es", NovelLanguageDetector.detectChapterLanguage(1005L, esSample, "en"))
        assertEquals("pt", NovelLanguageDetector.detectChapterLanguage(1006L, ptSample, "en"))

        assertTrue(NovelLanguageDetector.isSameLanguage("pt", "PT-BR"))
        assertTrue(NovelLanguageDetector.isSameLanguage("zh-Hans", "zh"))
        assertFalse(NovelLanguageDetector.isSameLanguage("en", "pt"))
    }

    @Test
    fun `novel auto target language follows app locale and preserves explicit user override`() {
        assertEquals(
            "pt",
            NovelTranslator.resolveTargetLanguageCodeFromConfig(
                TranslationPreferences.AUTO_TARGET_LANGUAGE,
                Locale("pt", "BR"),
            ),
        )
        assertEquals(
            "en",
            NovelTranslator.resolveTargetLanguageCodeFromConfig(
                TranslationPreferences.AUTO_TARGET_LANGUAGE,
                Locale.US,
            ),
        )
        assertEquals(
            "es",
            NovelTranslator.resolveTargetLanguageCodeFromConfig(
                TranslationPreferences.AUTO_TARGET_LANGUAGE,
                Locale("es", "ES"),
            ),
        )
        assertEquals(
            "ja",
            NovelTranslator.resolveTargetLanguageCodeFromConfig(
                TranslationPreferences.AUTO_TARGET_LANGUAGE,
                Locale.JAPAN,
            ),
        )
        assertEquals(
            "ko",
            NovelTranslator.resolveTargetLanguageCodeFromConfig(
                TranslationPreferences.AUTO_TARGET_LANGUAGE,
                Locale.KOREA,
            ),
        )
        // Explicit override takes precedence regardless of app locale
        assertEquals(
            "fr",
            NovelTranslator.resolveTargetLanguageCodeFromConfig(
                "FRENCH",
                Locale("pt", "BR"),
            ),
        )
    }

    @Test
    fun `novel chunk checkpoint resumes partially translated document without repeating completed chunks`(@TempDir tempDir: Path) = runBlocking {
        val ckptFile = tempDir.resolve("novel_ckpt_resume.json").toFile()
        val htmlChapter = "<p>First <b>bold</b> dialogue.</p><p>Second <i>italic</i> passage.</p><p>Third final scene.</p>"
        val callsFirstPass = mutableListOf<String>()

        val firstOutcome = NovelTranslator.executeDocumentTranslation(
            rawText = htmlChapter,
            sourceLang = "en",
            targetLang = "pt",
            engine = TextTranslators.MLKIT,
            preserveHtml = true,
            maxFragmentChars = 32,
            concurrency = 1,
            checkpointFile = ckptFile,
        ) { chunk ->
            callsFirstPass += chunk
            if (callsFirstPass.size >= 2) {
                throw NovelTranslationAttemptException(
                    NovelTranslationFailure(
                        kind = NovelTranslationFailureKind.OFFLINE_BLOCKED,
                        message = "Simulated stop after chunk 1",
                        attempted = false,
                    ),
                )
            }
            "TRAD: $chunk"
        }
        assertFalse(firstOutcome.complete)
        assertTrue(ckptFile.isFile, "Chunk checkpoint must remain on disk after incomplete pass")

        val callsSecondPass = mutableListOf<String>()
        val secondOutcome = NovelTranslator.executeDocumentTranslation(
            rawText = htmlChapter,
            sourceLang = "en",
            targetLang = "pt",
            engine = TextTranslators.MLKIT,
            preserveHtml = true,
            maxFragmentChars = 32,
            concurrency = 1,
            checkpointFile = ckptFile,
        ) { chunk ->
            callsSecondPass += chunk
            "TRAD: $chunk"
        }
        assertTrue(secondOutcome.complete)
        assertFalse(ckptFile.exists(), "Chunk checkpoint must be deleted once completed")
        assertTrue(callsSecondPass.none { it.contains("First") }, "Already completed chunk must not be re-translated: $callsSecondPass")
        assertTrue(secondOutcome.text.contains("<b>") && secondOutcome.text.contains("<i>"))
    }
}
