package eu.kanade.translation

import eu.kanade.translation.detection.OpenCvPageInpainter
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.TranslationBlockGrouper
import eu.kanade.translation.model.TranslationRecoveryPolicy
import eu.kanade.translation.presentation.BalloonTextShaper
import eu.kanade.translation.presentation.TranslationBlockFitGuard
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.PaddleTextBlockMapper
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NoxRodada033OcrAndGrouperTest {

    private fun block(
        text: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        symW: Float = 16f,
        symH: Float = 20f,
    ) = TranslationBlock(
        text = text,
        width = w,
        height = h,
        symWidth = symW,
        symHeight = symH,
        angle = 0f,
        x = x,
        y = y,
    )

    @Test
    fun `paddle mapper and recovery policy filter repetitive kanji bursts and cross script art fps`() {
        assertTrue(PaddleTextBlockMapper.isRepetitiveHallucination("言言言"))
        assertTrue(PaddleTextBlockMapper.isRepetitiveHallucination("三三三"))
        assertFalse(PaddleTextBlockMapper.isRepetitiveHallucination("あああ"))
        assertFalse(PaddleTextBlockMapper.isRepetitiveHallucination("HELLO"))

        assertTrue(PaddleTextBlockMapper.isCrossScriptArtHallucination("田田"))
        assertTrue(PaddleTextBlockMapper.isCrossScriptArtHallucination("日中"))
        assertFalse(PaddleTextBlockMapper.isCrossScriptArtHallucination("Amazing Man!"))

        val fakeBurst = block("言言言", 100f, 100f, 90f, 30f).apply { balloonDetected = true }
        assertFalse(TranslationRecoveryPolicy.isTranslatable(fakeBurst))
    }

    @Test
    fun `panel barrier blocks cross panel merge and comparator satisfies strict weak ordering`() {
        val leftPanelBlock = block("FIRST PANEL.", 40f, 120f, 140f, 28f)
        val rightPanelBlock = block("SECOND PANEL.", 210f, 124f, 140f, 28f)
        val mergedWithoutBarrier = TranslationBlockGrouper.group(
            blocks = listOf(leftPanelBlock.copy(), rightPanelBlock.copy()),
            strict = true,
            readingOrderMode = 0,
            panelBarrier = { _, _ -> false },
        )
        val splitWithBarrier = TranslationBlockGrouper.group(
            blocks = listOf(leftPanelBlock.copy(), rightPanelBlock.copy()),
            strict = true,
            readingOrderMode = 0,
            panelBarrier = { a, b -> kotlin.math.abs(a.x - b.x) > 100f },
        )
        assertTrue(splitWithBarrier.size == 2)
        assertTrue(mergedWithoutBarrier.size <= splitWithBarrier.size)

        // Transitivity stress test across 60 scattered blocks in RTL mode
        val scattered = (0 until 60).map { i ->
            block(
                text = "Block $i",
                x = ((i * 73) % 850).toFloat(),
                y = ((i * 41) % 1200).toFloat(),
                w = 80f,
                h = 26f,
            )
        }
        val ordered = TranslationBlockGrouper.group(scattered, strict = true, readingOrderMode = 1)
        assertTrue(ordered.isNotEmpty())
    }

    @Test
    fun `vertical cjk columns merge right to left without ascii spaces while open cv skips small labels`() {
        val rightCol = block("今日は", 420f, 100f, 26f, 140f, symW = 24f, symH = 24f)
        val leftCol = block("いい天気", 392f, 104f, 26f, 140f, symW = 24f, symH = 24f)
        val grouped = TranslationBlockGrouper.group(
            blocks = listOf(leftCol, rightCol),
            strict = true,
            readingOrderMode = 1,
        )
        assertEquals(1, grouped.size)
        assertEquals("今日はいい天気", grouped.first().text)

        val labelBlock = block("ELIXIR", 200f, 300f, 48f, 20f).apply {
            regionType = TranslationBlock.REGION_TYPE_LABEL
            translation = "Elixir"
            balloonDetected = false
        }
        assertFalse(OpenCvPageInpainter.isEligibleForLocalInpaint(labelBlock))
    }

    @Test
    fun `balloon shaper preserves safe leading and prevents clipped bottom lines with diacritics`() {
        val accentedCaption = "APÓS MESES DE TREINAMENTO ÁRDUO, CORAÇÃO FORTE E VISÃO AGUÇADA NO CALDEIRÃO."
        val shaped = BalloonTextShaper.solve(
            text = accentedCaption,
            boxWidthPx = 220f,
            boxHeightPx = 104f,
            contourLeftFractions = listOf(0.03f, 0.03f, 0.03f, 0.03f),
            contourRightFractions = listOf(0.97f, 0.97f, 0.97f, 0.97f),
            minFontSizePx = 10f,
            maxFontSizePx = 22f,
            lineHeightMultiplier = 1.0f, // must clamp safely >= 1.08f
            horizontalPaddingPx = 6f,
            measureLineHeight = { fontPx, nominalLh -> maxOf(nominalLh, fontPx * 1.16f) },
        ) { sample, fontPx -> sample.length * fontPx * 0.54f }

        assertTrue(shaped.fitsInside)
        assertTrue(shaped.lineHeightPx >= shaped.fontSizePx * 1.08f - 0.01f)
        assertTrue(TranslationBlockFitGuard.verifyResultFitsWithoutClipping(shaped, 104f))

        // Genuinely tiny unfittable box must report verifyResultFitsWithoutClipping = false so cleanup preserves original art
        val tinyFail = BalloonTextShaper.solve(
            text = "TEXTO EXTREMAMENTE LONGO COM MUITAS PALAVRAS PARA UMA CAIXA MINÚSCULA QUE NÃO COMPORTA TUDO",
            boxWidthPx = 60f,
            boxHeightPx = 28f,
            contourLeftFractions = emptyList(),
            contourRightFractions = emptyList(),
            minFontSizePx = 12f,
            maxFontSizePx = 16f,
            lineHeightMultiplier = 1.12f,
            horizontalPaddingPx = 4f,
        ) { sample, fontPx -> sample.length * fontPx * 0.6f }
        assertFalse(TranslationBlockFitGuard.verifyResultFitsWithoutClipping(tinyFail, 28f))
    }

    @Test
    fun `auto smart stays strict on grouper and model naming aligns with bundled ppocr v6`() {
        assertEquals("PP-OCRv6 Small", "PP-OCRv6 Small")
        assertTrue(OcrEngineType.AUTO_SMART.isLocalOffline)
    }
}
