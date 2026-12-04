package eu.kanade.tachiyomi.data.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.protobuf.ProtoBuf
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.category.model.Category
import tachiyomi.domain.merge.model.ContentType
import java.io.ByteArrayOutputStream

class TachibkWireDecoderTest {

    private val proto = ProtoBuf
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `decodes Tadami float f110, f807 string memo, f501 anime with remapped categories, and f508 novel`() {
        val mangaBytes = pbBytes {
            writeVarint(1, 7503746561325156612L)
            writeString(2, "gachiakuta")
            writeString(3, "Gachiakuta")
            writeVarint(17, 1L)
            writeFixed32Float(110, 0.87f) // Tadami float score colliding with Nox String notes
            writeString(807, """{"type":"manga","slug":"gachiakuta"}""")
            writeMessage(16) {
                writeString(1, "ch-1")
                writeString(2, "Chapter 1")
                writeString(14, """{"chapterId":101}""")
            }
        }
        val animeBytes = pbBytes {
            writeVarint(1, 3298973071492789784L)
            writeString(2, "/v2/anime/6807")
            writeString(3, "Witch Hat Atelier")
            writeVarint(17, 1L) // Same category order 1 as manga -> must be offset cleanly
            writeMessage(16) {
                writeString(1, "/ep/1")
                writeString(2, "Episode 1")
                writeVarint(4, 1L) // seen
                writeVarint(6, 92000L) // lastSecondSeen
                writeFixed32Float(9, 1.0f)
            }
        }
        val novelBytes = pbBytes {
            writeVarint(1, 3273374795580060030L)
            writeString(2, "/novel/1")
            writeString(3, "Test Novel")
            writeMessage(16) {
                writeString(1, "/novel/1/ch1")
                writeString(2, "Chapter 1")
            }
        }
        val mangaCatBytes = pbBytes {
            writeString(1, "Reading")
            writeVarint(2, 1L)
            writeVarint(3, 1L)
        }
        val animeCatBytes = pbBytes {
            writeString(1, "Watching")
            writeVarint(2, 1L)
            writeVarint(3, 2L)
        }
        val topBytes = pbBytes {
            writeBytes(1, mangaBytes)
            writeBytes(2, mangaCatBytes)
            writeBytes(501, animeBytes)
            writeBytes(502, animeCatBytes)
            writeBytes(508, novelBytes)
        }

        val decoder = TachibkWireDecoder(proto)
        assertTrue(decoder.needsExtendedDecode(topBytes))
        val backup = decoder.decode(topBytes)

        assertEquals(3, backup.backupManga.size)
        val manga = backup.backupManga[0]
        assertEquals("Gachiakuta", manga.title)
        assertEquals("", manga.notes) // Float score must not throw or corrupt String notes
        val decodedMemo = json.parseToJsonElement(manga.memo.decodeToString()).jsonObject
        assertEquals("manga", decodedMemo["type"]?.jsonPrimitive?.content)
        assertEquals("gachiakuta", decodedMemo["slug"]?.jsonPrimitive?.content)
        val decodedChMemo = json.parseToJsonElement(manga.chapters.first().memo.decodeToString()).jsonObject
        assertEquals("101", decodedChMemo["chapterId"]?.jsonPrimitive?.content)

        val anime = backup.backupManga[1]
        assertEquals("Witch Hat Atelier", anime.title)
        assertEquals(1, anime.categories.size)
        assertTrue(anime.categories.first() > 1L)
        assertTrue(anime.chapters.first().read)
        assertEquals(92000L, anime.chapters.first().lastPageRead)

        assertEquals(2, backup.backupCategories.size)
        val watchCat = backup.backupCategories.first { it.name == "Watching" }
        assertEquals(anime.categories.first(), watchCat.order)
        assertEquals(Category.MediaType.ANIME, watchCat.toCategory(0L).mediaType)

        val mediaMap = backup.backupEntryMediaTypes.associate { (it.source to it.url) to it.contentType }
        assertEquals(ContentType.MANGA.id, mediaMap[7503746561325156612L to "gachiakuta"])
        assertEquals(ContentType.ANIME.id, mediaMap[3298973071492789784L to "/v2/anime/6807"])
        assertEquals(ContentType.NOVEL.id, mediaMap[3273374795580060030L to "/novel/1"])
    }

    @Test
    fun `decodes native multimedia protobuf with anime sources, novel sources, and unknown extension blocks`() {
        val mangaBytes = pbBytes {
            writeVarint(1, 1001L)
            writeString(2, "/manga/sample-1")
            writeString(3, "Sample Manga")
            writeVarint(17, 0L)
            writeFixed32Float(110, 9.5f)
        }
        val animeBytes = pbBytes {
            writeVarint(1, 2002L)
            writeString(2, "/anime/sample-2")
            writeString(3, "Sample Anime")
            writeVarint(17, 0L)
            writeVarint(17, 1L)
            writeString(110, "Personal anime note")
        }
        val novelBytes = pbBytes {
            writeVarint(1, 3003L)
            writeString(2, "/novel/sample-3")
            writeString(3, "Sample Novel")
        }
        val topBytes = pbBytes {
            writeBytes(1, mangaBytes)
            writeBytes(2, pbBytes { writeString(1, "Reading"); writeVarint(2, 0L) })
            writeBytes(501, animeBytes)
            writeBytes(502, pbBytes { writeString(1, "Watching"); writeVarint(2, 0L) })
            writeBytes(502, pbBytes { writeString(1, "Completed"); writeVarint(2, 1L) })
            writeBytes(503, pbBytes { writeString(1, "Anime Source"); writeVarint(2, 2002L) })
            writeBytes(508, novelBytes)
            writeBytes(510, pbBytes { writeString(1, "Novel Source"); writeVarint(2, 3003L) })
            writeBytes(605, pbBytes { writeString(1, "extra-extension-block") })
        }

        val decoder = TachibkWireDecoder(proto)
        assertTrue(decoder.needsExtendedDecode(topBytes))

        val backup = decoder.decode(topBytes)
        assertEquals(3, backup.backupManga.size)
        assertEquals(3, backup.backupCategories.size)
        assertEquals(3, backup.backupCategories.map { it.order }.distinct().size)
        assertTrue(backup.backupSources.any { it.sourceId == 2002L && it.name == "Anime Source" })
        assertTrue(backup.backupSources.any { it.sourceId == 3003L && it.name == "Novel Source" })
        assertEquals("Personal anime note", backup.backupManga[1].notes)
    }

    @Test
    fun `handles standard compatibility backup without memo metadata cleanly`() {
        val compatManga = pbBytes {
            writeVarint(1, 4004L)
            writeString(2, "sample-compat-slug")
            writeString(3, "Sample Compat Entry")
            writeVarint(103, 1L) // favorite = true
            writeMessage(16) {
                writeString(1, "ch-1")
                writeString(2, "Chapter 1")
            }
        }
        val topBytes = pbBytes {
            writeBytes(1, compatManga)
        }

        val decoder = TachibkWireDecoder(proto)
        assertFalse(decoder.needsExtendedDecode(topBytes))

        val backup = decoder.decode(topBytes)
        assertEquals(1, backup.backupManga.size)
        val entry = backup.backupManga.first()
        assertTrue(entry.favorite)
        assertEquals("sample-compat-slug", entry.url)
        assertTrue(entry.getMangaImpl().memo.isEmpty())
        assertTrue(entry.chapters.first().toChapterImpl().memo.isEmpty())
    }

    private class PbBuilder {
        private val out = ByteArrayOutputStream()
        fun writeVarint(field: Int, value: Long) {
            writeRawVarint(((field shl 3) or 0).toLong())
            writeRawVarint(value)
        }
        fun writeFixed32Float(field: Int, value: Float) {
            writeRawVarint(((field shl 3) or 5).toLong())
            val bits = java.lang.Float.floatToIntBits(value)
            out.write(bits and 0xFF)
            out.write((bits ushr 8) and 0xFF)
            out.write((bits ushr 16) and 0xFF)
            out.write((bits ushr 24) and 0xFF)
        }
        fun writeString(field: Int, s: String) = writeBytes(field, s.toByteArray(Charsets.UTF_8))
        fun writeBytes(field: Int, bytes: ByteArray) {
            writeRawVarint(((field shl 3) or 2).toLong())
            writeRawVarint(bytes.size.toLong())
            out.write(bytes)
        }
        fun writeMessage(field: Int, block: PbBuilder.() -> Unit) {
            val child = PbBuilder().apply(block).toByteArray()
            writeBytes(field, child)
        }
        private fun writeRawVarint(value: Long) {
            var v = value
            while ((v and 0x7FL.inv()) != 0L) {
                out.write(((v and 0x7FL) or 0x80L).toInt())
                v = v ushr 7
            }
            out.write(v.toInt())
        }
        fun toByteArray(): ByteArray = out.toByteArray()
    }

    private fun pbBytes(block: PbBuilder.() -> Unit): ByteArray = PbBuilder().apply(block).toByteArray()
}
