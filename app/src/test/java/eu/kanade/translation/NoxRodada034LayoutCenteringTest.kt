package eu.kanade.translation

import android.graphics.Bitmap
import android.graphics.Color
import eu.kanade.translation.model.CURRENT_TRANSLATION_GEOMETRY_VERSION
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.TranslationBlockGrouper
import eu.kanade.translation.model.TranslationLayoutCollisionResolver
import eu.kanade.translation.model.TranslationRegion
import eu.kanade.translation.model.resolvedLayoutRegion
import eu.kanade.translation.model.sourceRegion
import eu.kanade.translation.recognizer.SpeechBubbleAnalyzer
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.math.abs

class NoxRodada034LayoutCenteringTest {

    @BeforeEach
    fun setUpAndroidColors() {
        mockkStatic(Color::class)
        every { Color.alpha(any()) } answers { firstArg<Int>() ushr 24 and 0xff }
        every { Color.red(any()) } answers { firstArg<Int>() ushr 16 and 0xff }
        every { Color.green(any()) } answers { firstArg<Int>() ushr 8 and 0xff }
        every { Color.blue(any()) } answers { firstArg<Int>() and 0xff }
        every { Color.rgb(any<Int>(), any<Int>(), any<Int>()) } answers {
            0xff000000.toInt() or (firstArg<Int>() shl 16) or (secondArg<Int>() shl 8) or thirdArg<Int>()
        }
    }

    @AfterEach
    fun tearDownAndroidColors() = unmockkStatic(Color::class)

    private fun mockBitmap(pageW: Int, pageH: Int, pixels: IntArray): Bitmap = mockk {
        every { width } returns pageW
        every { height } returns pageH
        every { getPixel(any(), any()) } answers {
            val x = firstArg<Int>().coerceIn(0, pageW - 1)
            val y = secondArg<Int>().coerceIn(0, pageH - 1)
            pixels[y * pageW + x]
        }
        every { getPixels(any(), any(), any(), any(), any(), any(), any()) } answers {
            val out = firstArg<IntArray>()
            val offset = secondArg<Int>()
            val stride = thirdArg<Int>()
            val x0 = arg<Int>(3)
            val y0 = arg<Int>(4)
            val w = arg<Int>(5)
            val h = arg<Int>(6)
            for (row in 0 until h) {
                for (col in 0 until w) {
                    out[offset + row * stride + col] = pixels[(y0 + row) * pageW + (x0 + col)]
                }
            }
        }
    }

    @Test
    fun `horizontal balloon tail does not pull detected layout center outside main oval body`() {
        val pageW = 600
        val pageH = 600
        val pixels = IntArray(pageW * pageH) { 0xFF1E1E1E.toInt() }

        // Oval centered at (240, 300), rx=110, ry=130 (x: 130..350) + long horizontal tail to x=510
        for (y in 0 until pageH) {
            for (x in 0 until pageW) {
                val dx = (x - 240f) / 110f
                val dy = (y - 300f) / 130f
                val inOval = dx * dx + dy * dy <= 1f
                val inHorizontalTail = x in 340..510 && abs(y - 300) <= 10
                if (inOval || inHorizontalTail) {
                    pixels[y * pageW + x] = 0xFFFFFFFF.toInt()
                }
            }
        }
        for (y in 275..325) {
            for (x in 210..270 step 6) {
                pixels[y * pageW + x] = 0xFF000000.toInt()
            }
        }

        val block = TranslationBlock(
            text = "Hold it right there!",
            x = 205f,
            y = 270f,
            width = 70f,
            height = 60f,
            symWidth = 14f,
            symHeight = 20f,
            angle = 0f,
        )
        val analyzer = SpeechBubbleAnalyzer(
            bitmap = mockBitmap(pageW, pageH, pixels),
            pageWidth = pageW,
            pageHeight = pageH,
            textRegions = listOf(block.sourceRegion()),
        )
        val analysis = analyzer.analyze(block)
        assertTrue(analysis.balloonDetected)
        val layout = analysis.layoutRegion
        val layoutCx = layout.x + layout.width * 0.5f
        assertTrue(layoutCx in 185f..295f, "Expected centered layout inside oval body around 240, got $layoutCx ($layout)")
        assertTrue(layout.x + layout.width <= 375f, "Horizontal tail should be trimmed cleanly, got right=${layout.x + layout.width}")
    }

    @Test
    fun `connected double balloon pinch keeps both regions strictly separated`() {
        val pageW = 600
        val pageH = 800
        val pixels = IntArray(pageW * pageH) { 0xFF1E1E1E.toInt() }

        for (y in 0 until pageH) {
            for (x in 0 until pageW) {
                val d1 = ((x - 300f) / 140f).let { it * it } + ((y - 220f) / 120f).let { it * it }
                val d2 = ((x - 300f) / 140f).let { it * it } + ((y - 540f) / 120f).let { it * it }
                val inPinchBridge = x in 285..315 && y in 330..430
                if (d1 <= 1f || d2 <= 1f || inPinchBridge) {
                    pixels[y * pageW + x] = 0xFFFFFFFF.toInt()
                }
            }
        }
        val bTop = TranslationBlock("Top dialogue", x = 240f, y = 195f, width = 120f, height = 50f, symWidth = 14f, symHeight = 20f, angle = 0f)
        val bBot = TranslationBlock("Bottom dialogue", x = 240f, y = 515f, width = 120f, height = 50f, symWidth = 14f, symHeight = 20f, angle = 0f)
        val analyzer = SpeechBubbleAnalyzer(
            bitmap = mockBitmap(pageW, pageH, pixels),
            pageWidth = pageW,
            pageHeight = pageH,
            textRegions = listOf(bTop.sourceRegion(), bBot.sourceRegion()),
        )

        val resTop = analyzer.analyze(bTop)
        val resBot = analyzer.analyze(bBot)
        assertTrue(resTop.balloonDetected && resBot.balloonDetected)
        val topLayout = resTop.layoutRegion
        val botLayout = resBot.layoutRegion
        assertTrue(topLayout.y + topLayout.height < botLayout.y, "Connected balloons must not merge: top=$topLayout bot=$botLayout")
    }

    @Test
    fun `collision resolver remaps contours when vertical trimming occurs and symmetric expansion shifts up`() {
        val orig = TranslationRegion(100f, 100f, 200f, 200f)
        val topTrimmed = TranslationRegion(100f, 100f, 200f, 100f)
        val leftF = listOf(0.30f, 0.15f, 0.05f, 0.15f, 0.30f)
        val rightF = listOf(0.70f, 0.85f, 0.95f, 0.85f, 0.70f)

        val (remappedL, remappedR) = TranslationLayoutCollisionResolver.remapContourForTrimmedRegion(leftF, rightF, orig, topTrimmed)
        assertEquals(5, remappedL.size)
        assertTrue(remappedR.last() - remappedL.last() > remappedR.first() - remappedL.first())

        val narration = TranslationBlock(
            text = "Look",
            translation = "Veja com muita atenção tudo o que aconteceu agora!",
            x = 120f,
            y = 300f,
            width = 160f,
            height = 40f,
            symWidth = 14f,
            symHeight = 20f,
            angle = 0f,
            balloonDetected = false,
            backgroundColor = null,
            layoutRegion = TranslationRegion(120f, 300f, 160f, 40f),
            geometryVersion = CURRENT_TRANSLATION_GEOMETRY_VERSION,
        )
        val expanded = narration.resolvedLayoutRegion(800f, 1000f)
        assertTrue(expanded.y < 300f, "Expected symmetric expansion above y=300, got ${expanded.y}")
        assertTrue(expanded.y + expanded.height > 340f)

        val shoutA = TranslationBlock("WAIT A", x = 100f, y = 100f, width = 80f, height = 24f, symWidth = 14f, symHeight = 20f, angle = 0f, regionType = TranslationBlock.REGION_TYPE_SHOUT, balloonDetected = true)
        val shoutB = TranslationBlock("SECOND!", x = 100f, y = 128f, width = 80f, height = 24f, symWidth = 14f, symHeight = 20f, angle = 0f, regionType = TranslationBlock.REGION_TYPE_DIALOGUE, balloonDetected = true)
        val grouped = TranslationBlockGrouper.group(mutableListOf(shoutA, shoutB), strict = true)
        assertEquals(1, grouped.size)
        assertEquals(TranslationBlock.REGION_TYPE_SHOUT, grouped.first().regionType)
        assertFalse(grouped.first().layoutCustomized)
    }
}
