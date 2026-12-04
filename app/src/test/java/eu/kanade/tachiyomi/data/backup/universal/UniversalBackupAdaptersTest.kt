package eu.kanade.tachiyomi.data.backup.universal

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.merge.model.ContentType
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class UniversalBackupAdaptersTest {

    private val converter = UniversalBackupConverter(
        registry = BackupFormatRegistry(),
        sourceResolver = BackupSourceResolver(null),
    )

    @Test
    fun `detects and converts Tachimanga tmb archive`() {
        val item = pbManga(source = 42L, url = "/manga/tmb", title = "Tachimanga Title")
        val gz = gzip(item)
        val tmb = zipOf(
            "info.json" to """{"app":"Tachimanga"}""".toByteArray(),
            "backup.tachibk" to gz,
        )
        val preview = converter.convertBytes(tmb, "export.tmb")
        assertEquals(BackupSourceFormat.TACHIMANGA, preview.effectiveFormat)
        assertEquals(1, preview.mangaCount)
        assertEquals("Tachimanga Title", preview.backup.backupManga.first().title)
    }

    @Test
    fun `detects and converts Aidoku aib binary plist bplist00`() {
        val plist = buildSimpleAidokuBinaryPlist()
        val preview = converter.convertBytes(plist, "aidoku.aib")
        assertEquals(BackupSourceFormat.AIDOKU, preview.effectiveFormat)
        assertEquals(1, preview.mangaCount)
        assertEquals("Aidoku Sample", preview.backup.backupManga.first().title)
        assertEquals(1, preview.categoriesCount)
    }

    @Test
    fun `detects and converts Paperback pas4 archive`() {
        val pas4 = zipOf(
            "tabs.json" to """[{"id":"t1","name":"Favorites"}]""".toByteArray(),
            "mangaInfo.json" to """[{"id":"m1","titles":["Paperback Title"],"author":"Author A"}]""".toByteArray(),
            "sourceMangas.json" to """[{"sourceId":"mangadex","mangaId":"m1","mangaInfo":"m1","slug":"/m1","libraryTabs":["t1"]}]""".toByteArray(),
            "chapters.json" to """[{"id":"c1","mangaId":"m1","name":"Ch 1","chapNum":1.0}]""".toByteArray(),
            "chapterProgress.json" to """[{"chapterId":"c1","completed":true,"lastPage":15}]""".toByteArray(),
        )
        val preview = converter.convertBytes(pas4, "library.pas4")
        assertEquals(BackupSourceFormat.PAPERBACK, preview.effectiveFormat)
        assertEquals(1, preview.mangaCount)
        assertEquals(1, preview.chaptersOrEpisodesCount)
        assertTrue(preview.backup.backupManga.first().chapters.first().read)
    }

    @Test
    fun `detects and converts Mangayomi backup with manga anime and novel itemTypes`() {
        val json = """
            {
              "version": "2",
              "categories": [{"id": 10, "name": "Mixed"}],
              "manga": [
                {"id": 1, "name": "My Manga", "link": "/m/1", "source": "Mangadex", "itemType": 0, "categories": [10]},
                {"id": 2, "name": "My Anime", "link": "/a/2", "source": "AnimePahe", "itemType": 1, "categories": [10]},
                {"id": 3, "name": "My Novel", "link": "/n/3", "source": "NovelUpdates", "itemType": 2, "categories": [10]}
              ],
              "chapters": [
                {"id": 11, "mangaId": 1, "name": "Ch 1", "url": "/c/1", "isRead": true}
              ],
              "history": []
            }
        """.trimIndent().toByteArray()
        val preview = converter.convertBytes(gzip(json), "mangayomi.backup")
        assertEquals(BackupSourceFormat.MANGAYOMI, preview.effectiveFormat)
        assertEquals(1, preview.mangaCount)
        assertEquals(1, preview.animeCount)
        assertEquals(1, preview.novelCount)
        assertEquals(1, preview.chaptersOrEpisodesCount)
    }

    @Test
    fun `detects and converts Kotatsu zip backup deduplicating duplicates`() {
        val kotatsu = zipOf(
            "categories" to """[{"category_id":5,"title":"Action"}]""".toByteArray(),
            "favourites" to """[
                {"manga_id":100,"category_id":5,"manga":{"id":100,"url":"/k/1","title":"Kotatsu Title","source":"MANGADEX"}},
                {"manga_id":100,"category_id":5,"manga":{"id":100,"url":"/k/1","title":"Kotatsu Duplicate","source":"MANGADEX"}}
            ]""".toByteArray(),
            "history" to """[{"manga_id":100,"chapter_id":"ch-1","page":12,"updated_at":1700000000000}]""".toByteArray(),
            "bookmarks" to """[]""".toByteArray(),
        )
        val preview = converter.convertBytes(kotatsu, "kotatsu_backup.zip")
        assertEquals(BackupSourceFormat.KOTATSU, preview.effectiveFormat)
        assertEquals(1, preview.mangaCount)
        assertEquals(1, preview.chaptersOrEpisodesCount)
    }

    @Test
    fun `detects and converts LNReader json with NOVEL content type`() {
        val ln = """
            {
              "categories": [{"id": 1, "name": "Novels"}],
              "novels": [
                {"id": 7, "name": "Novel X", "path": "/novel-x", "pluginId": "allnovelfull", "inLibrary": true, "categoryIds": [1]}
              ],
              "chapters": [
                {"novelId": 7, "name": "Chapter 1", "path": "/novel-x/1", "unread": false}
              ]
            }
        """.trimIndent().toByteArray()
        val preview = converter.convertBytes(ln, "lnreader-backup.json")
        assertEquals(BackupSourceFormat.LNREADER, preview.effectiveFormat)
        assertEquals(1, preview.novelCount)
        assertEquals(0, preview.mangaCount)
        assertEquals(ContentType.NOVEL.id, preview.backup.backupEntryMediaTypes.first().contentType)
    }

    @Test
    fun `Scenario A detects native tachibk cleanly and Scenario C rejects unknown corrupted payloads`() {
        val pb = pbManga(source = 1L, url = "/m", title = "Native")
        val detectedTachibk = BackupFormatDetector.detectBytes(gzip(pb), "mihon.tachibk")
        assertEquals(BackupSourceFormat.TACHIBK, detectedTachibk.format)

        val unknown = BackupFormatDetector.detectBytes("not a valid backup".toByteArray(), "weird.dat")
        assertEquals(BackupSourceFormat.UNKNOWN, unknown.format)
        assertThrows(IllegalArgumentException::class.java) {
            converter.convertBytes("not a valid backup".toByteArray(), "weird.dat")
        }
    }

    @Test
    fun `security guards reject zip slip traversal and oversized gzip payloads`() {
        assertThrows(SecurityException::class.java) {
            BackupSecurityLimits.validateZipEntryName("../../etc/passwd")
        }
        assertThrows(SecurityException::class.java) {
            BackupSecurityLimits.validateZipEntryName("/abs/path")
        }
        val huge = ByteArray(1024 * 64) { 0x41 }
        val gz = gzip(huge)
        assertThrows(java.io.IOException::class.java) {
            BackupSecurityLimits.gunzipBounded(gz, maxBytes = 1024)
        }
    }

    private fun pbManga(source: Long, url: String, title: String): ByteArray {
        val inner = ByteArrayOutputStream().apply {
            write(0x08); write(source.toInt())
            write(0x12); write(url.length); write(url.toByteArray())
            write(0x1A); write(title.length); write(title.toByteArray())
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write(0x0A); write(inner.size); write(inner)
        }.toByteArray()
    }

    private fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(bytes) }
        return out.toByteArray()
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (k, v) ->
                zos.putNextEntry(ZipEntry(k))
                zos.write(v)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun buildSimpleAidokuBinaryPlist(): ByteArray {
        // Minimal valid bplist00 encoding root dict:
        // { "categories": ["Fav"], "library": [ { "sourceId": "aidoku.test", "mangaId": "m1", "title": "Aidoku Sample", "categories": ["Fav"] } ] }
        val objects = mutableListOf<ByteArray>()
        val offsets = mutableListOf<Int>()
        val body = ByteArrayOutputStream()
        body.write("bplist00".toByteArray(Charsets.US_ASCII))

        fun ascii(s: String): Int {
            val b = s.toByteArray(Charsets.US_ASCII)
            val obj = ByteArray(1 + b.size)
            if (b.size < 15) {
                obj[0] = (0x50 or b.size).toByte()
                System.arraycopy(b, 0, obj, 1, b.size)
                objects.add(obj)
                return objects.lastIndex
            }
            val full = ByteArray(3 + b.size)
            full[0] = 0x5F; full[1] = 0x10; full[2] = b.size.toByte()
            System.arraycopy(b, 0, full, 3, b.size)
            objects.add(full)
            return objects.lastIndex
        }

        fun array(vararg refs: Int): Int {
            val b = ByteArray(1 + refs.size)
            b[0] = (0xA0 or refs.size).toByte()
            refs.forEachIndexed { idx, r -> b[1 + idx] = r.toByte() }
            objects.add(b)
            return objects.lastIndex
        }

        fun dict(vararg pairs: Pair<Int, Int>): Int {
            val b = ByteArray(1 + pairs.size * 2)
            b[0] = (0xD0 or pairs.size).toByte()
            pairs.forEachIndexed { idx, (k, _) -> b[1 + idx] = k.toByte() }
            pairs.forEachIndexed { idx, (_, v) -> b[1 + pairs.size + idx] = v.toByte() }
            objects.add(b)
            return objects.lastIndex
        }

        val kCategories = ascii("categories")
        val kLibrary = ascii("library")
        val kSourceId = ascii("sourceId")
        val kMangaId = ascii("mangaId")
        val kTitle = ascii("title")
        val vFav = ascii("Fav")
        val vSrc = ascii("aidoku.test")
        val vMid = ascii("m1")
        val vTitle = ascii("Aidoku Sample")
        val catsArr = array(vFav)
        val entryDict = dict(kSourceId to vSrc, kMangaId to vMid, kTitle to vTitle, kCategories to catsArr)
        val libArr = array(entryDict)
        val rootDict = dict(kCategories to catsArr, kLibrary to libArr)

        for (obj in objects) {
            offsets.add(body.size())
            body.write(obj)
        }
        val offsetTableOffset = body.size()
        offsets.forEach { off ->
            body.write(off ushr 8)
            body.write(off and 0xFF)
        }
        val trailer = ByteBuffer.allocate(32).order(ByteOrder.BIG_ENDIAN).apply {
            put(ByteArray(6))
            put(2.toByte()) // offsetIntSize = 2
            put(1.toByte()) // objectRefSize = 1
            putLong(objects.size.toLong())
            putLong(rootDict.toLong())
            putLong(offsetTableOffset.toLong())
        }.array()
        body.write(trailer)
        return body.toByteArray()
    }
}
