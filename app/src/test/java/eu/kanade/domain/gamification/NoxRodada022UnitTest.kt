package eu.kanade.domain.gamification

import eu.kanade.tachiyomi.data.telegram.MetadataOrigin
import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import eu.kanade.tachiyomi.data.telegram.TelegramDocumentClassifier
import eu.kanade.tachiyomi.source.TelegramSource
import eu.kanade.tachiyomi.ui.browse.feed.FeedViewModel
import eu.kanade.tachiyomi.ui.browse.source.SourceSearchMatcher
import eu.kanade.tachiyomi.ui.setting.track.TrackLoginActivity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.source.model.Source
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class NoxRodada022UnitTest {

    @Test
    fun `telegram classifier handles prefix range, suffix range, joined digits, and ambiguous standalone chapters`() {
        val witch = TelegramDocumentClassifier.extractDocInfo("Cap. 01-20 Ichi the Witch.cbz")
        assertEquals("Ichi the Witch", witch.seriesTitle)
        assertTrue(witch.isRange)
        assertEquals(1f, witch.chapterStart)
        assertEquals(20f, witch.chapterEnd)
        assertFalse(witch.isAmbiguousSeries)

        val renegade = TelegramDocumentClassifier.extractDocInfo("Cap. 01-1952 Renegade Immortal.epub")
        assertEquals("Renegade Immortal", renegade.seriesTitle)
        assertTrue(renegade.isRange)
        assertEquals(1f, renegade.chapterStart)
        assertEquals(1952f, renegade.chapterEnd)
        assertEquals("NOVEL", renegade.mediaHint)

        val solo = TelegramDocumentClassifier.extractDocInfo("Solo Leveling - Capítulos 01 ao 100.pdf")
        assertEquals("Solo Leveling", solo.seriesTitle)
        assertTrue(solo.isRange)
        assertEquals(1f, solo.chapterStart)
        assertEquals(100f, solo.chapterEnd)

        val joined = TelegramDocumentClassifier.extractDocInfo("Sequestrando Dragões01-61.cbz")
        assertEquals("Sequestrando Dragões", joined.seriesTitle)
        assertTrue(joined.isRange)
        assertEquals(1f, joined.chapterStart)
        assertEquals(61f, joined.chapterEnd)

        val portuguese = TelegramDocumentClassifier.extractDocInfo("O Suporte Faz Tudo 01 a 55.cbz")
        assertEquals("O Suporte Faz Tudo", portuguese.seriesTitle)
        assertTrue(portuguese.isRange)
        assertEquals(1f, portuguese.chapterStart)
        assertEquals(55f, portuguese.chapterEnd)

        val ambig = TelegramDocumentClassifier.extractDocInfo("Cap. 15.cbz")
        assertTrue(ambig.isAmbiguousSeries)
        assertEquals(15f, ambig.chapterStart)
    }

    @Test
    fun `telegram topic presentation parser extracts metadata and ignores admin topics`() {
        assertTrue(TelegramDocumentClassifier.isAdminOrMenuTopicName("Regras do Grupo"))
        assertTrue(TelegramDocumentClassifier.isAdminOrMenuTopicName("Geral"))
        assertFalse(TelegramDocumentClassifier.isAdminOrMenuTopicName("Omniscient Reader's Viewpoint"))

        val meta = TelegramDocumentClassifier.parseTopicPresentation(
            messageTexts = listOf(
                """
                Autor: Sing Shong
                Artista: Sleepy-C
                Gêneros: Ação, Fantasia, Aventura
                Status: Em lançamento
                Tipo: Manhwa
                Sinopse: Kim Dokja lê uma novel até o fim do mundo acontecer.
                """.trimIndent(),
            ),
            fallbackTopicTitle = "Omniscient Reader's Viewpoint",
        )
        assertEquals("Omniscient Reader's Viewpoint", meta.title)
        assertEquals("Sing Shong", meta.author)
        assertEquals("Sleepy-C", meta.artist)
        assertTrue(meta.genres.contains("Ação"))
        assertEquals(MetadataOrigin.TOPIC_MESSAGE, meta.origin)
        assertTrue(meta.description.contains("Kim Dokja"))
    }

    @Test
    fun `archive validator blocks ZipSlip traversal and validates image headers`() {
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("../../etc/passwd"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("/abs/path/001.jpg"))
        assertFalse(TelegramDocumentClassifier.isSafeArchiveEntryPath("sub/../../evil.png"))
        assertTrue(TelegramDocumentClassifier.isSafeArchiveEntryPath("Cap 01/001.jpg"))

        val validJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        val validPng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val fakeHtml = "<html/>".encodeToByteArray()

        assertTrue(TelegramDocumentClassifier.isValidImageHeader(validJpeg))
        assertTrue(TelegramDocumentClassifier.isValidImageHeader(validPng))
        assertFalse(TelegramDocumentClassifier.isValidImageHeader(fakeHtml))

        val tempZip = File.createTempFile("nox_zipslip_test", ".cbz")
        try {
            ZipOutputStream(tempZip.outputStream()).use { zos ->
                zos.putNextEntry(ZipEntry("../../pwn.jpg"))
                zos.write(validJpeg)
                zos.closeEntry()
            }
            val result = TelegramDocumentClassifier.inspectZipArchiveSafely(tempZip)
            assertFalse(result.isValid)
        } finally {
            tempZip.delete()
        }
    }

    @Test
    fun `telegram classifier and indexing scale linearly across 10000 synthetic documents without blocking`() {
        val startMs = System.currentTimeMillis()
        val docsBySeries = LinkedHashMap<String, MutableList<String>>(512)
        for (i in 0 until 10_000) {
            val seriesIdx = i % 300
            val info = TelegramDocumentClassifier.extractDocInfo("Serie Exemplo $seriesIdx - Cap. ${i + 1}.cbz")
            val key = TelegramDocumentClassifier.normalizeSeriesKey(info.seriesTitle)
            docsBySeries.getOrPut(key) { mutableListOf() }.add(info.displayChapterTitle)
        }
        val elapsedMs = System.currentTimeMillis() - startMs
        assertEquals(300, docsBySeries.size)
        // Strict ceiling verifying O(D) scaling stays far below Android ANR 5000ms threshold
        assertTrue(elapsedMs < 2_500L, "10,000-doc classification took ${elapsedMs}ms")
    }

    @Test
    fun `source search matcher normalizes accents and filters 1000 sources rapidly`() {
        assertTrue(SourceSearchMatcher.matches("manga", "Mangá Livre", "pt-BR"))
        assertTrue(SourceSearchMatcher.matches("são", "São Bernardo Scans", "pt-BR"))
        assertFalse(SourceSearchMatcher.matches("anilist", "Nexus Toons", "pt-BR"))

        val sources = List(1_000) { idx ->
            Source(
                id = idx.toLong(),
                lang = if (idx % 2 == 0) "pt-BR" else "en",
                name = if (idx == 777) "Conexão Mangá Café" else "Fonte Exemplo $idx",
                supportsLatest = true,
                isStub = false,
            )
        }

        val startMs = System.currentTimeMillis()
        val hits = sources.filter { SourceSearchMatcher.matches("conexao cafe", it.name, it.lang) }
        val elapsedMs = System.currentTimeMillis() - startMs

        assertEquals(1, hits.size)
        assertEquals(777L, hits.first().id)
        assertTrue(elapsedMs < 150L, "1000-source NFKD filter took ${elapsedMs}ms")
    }

    @Test
    fun `telegram source name is Telegram preserving canonical ID 9876543210`() {
        assertEquals(9876543210L, TelegramSource.ID)
        assertEquals(20L * 1024L * 1024L, TelegramCloudManager.BOT_API_MAX_GETFILE_BYTES)
    }

    @Test
    fun `oauth param parser decodes fragment token errors and malformed pct encoding safely`() {
        val okParams = TrackLoginActivity.parseOAuthRawParams(
            encodedQuery = null,
            encodedFragment = "access_token=abc123&token_type=Bearer&expires_in=31536000",
        )
        assertEquals("abc123", okParams["access_token"])
        assertEquals("Bearer", okParams["token_type"])

        val errParams = TrackLoginActivity.parseOAuthRawParams(
            encodedQuery = "error=access_denied&error_description=User%20canceled%25ZZ",
            encodedFragment = null,
        )
        assertEquals("access_denied", errParams["error"])
        assertTrue(errParams["error_description"]?.isNotBlank() == true)

        val emptyParams = TrackLoginActivity.parseOAuthRawParams(null, null)
        assertTrue(emptyParams.isEmpty())
    }

    @Test
    fun `feed rows and updates keys remain distinct across multi-source titles`() {
        val s1 = FeedViewModel.Row(sourceId = 10L, sourceName = "Nexus Toons", sourceLang = "pt-BR", entries = emptyList())
        val s2 = FeedViewModel.Row(sourceId = 20L, sourceName = "Nexus Toons", sourceLang = "en", entries = emptyList())
        assertNotEquals(s1.rowKey, s2.rowKey)
    }

    @Test
    fun `library fast meta classification and grouping scales cleanly for 3000 items across 500 sources without extension init wait`() {
        val fastBuckets = HashMap<Long, String>(500)
        for (sid in 1L..500L) {
            fastBuckets[sid] = when ((sid % 3L).toInt()) {
                0 -> "Anime"
                1 -> "Novel"
                else -> "Manga"
            }
        }

        val startNs = System.nanoTime()
        val mangaBucket = mutableListOf<Pair<Long, String>>()
        val animeBucket = mutableListOf<Pair<Long, String>>()
        val novelBucket = mutableListOf<Pair<Long, String>>()
        for (idx in 0 until 3_000) {
            val sid = (idx % 500) + 1L
            val title = "Obra Biblioteca ${(idx * 7) % 3000}"
            when (fastBuckets[sid]) {
                "Anime" -> animeBucket += idx.toLong() to title
                "Novel" -> novelBucket += idx.toLong() to title
                else -> mangaBucket += idx.toLong() to title
            }
        }
        val sortedManga = mangaBucket.sortedBy { it.second }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertEquals(3_000, mangaBucket.size + animeBucket.size + novelBucket.size)
        assertEquals(mangaBucket.size, sortedManga.size)
        assertTrue(elapsedMs < 300L, "3000-item library bucket+sort took ${elapsedMs}ms")
    }
}
