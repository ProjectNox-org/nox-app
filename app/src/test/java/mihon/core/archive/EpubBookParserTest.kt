package mihon.core.archive

import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.reader.ChapterReaderRouter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.source.local.io.PdfCoverHelper
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubBookParserTest {

    private fun buildEpubBytes(entries: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun sampleEpub(
        includeScriptAndIframe: Boolean = false,
        imageOnlyComic: Boolean = false,
        useEpub3Nav: Boolean = true,
    ): ByteArray {
        val containerXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val opfXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>As Crônicas de Nox</dc:title>
                <dc:creator>Project Nox Author</dc:creator>
                <dc:description>&lt;p&gt;Descrição oficial.&lt;/p&gt;</dc:description>
                <meta name="cover" content="cover-img"/>
              </metadata>
              <manifest>
                ${if (useEpub3Nav) """<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""" else """<item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>"""}
                <item id="cover-img" href="images/cover.png" media-type="image/png" properties="cover-image"/>
                <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
                <item id="ch2" href="text/ch2.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine ${if (!useEpub3Nav) """toc="ncx"""" else ""}>
                <itemref idref="ch1"/>
                <itemref idref="ch2"/>
              </spine>
            </package>
        """.trimIndent()

        val navXhtml = """
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
              <body>
                <nav epub:type="toc">
                  <ol>
                    <li><a href="text/ch1.xhtml#top">Capítulo 1: O Início</a></li>
                    <li><a href="text/ch2.xhtml">Capítulo 2: A Jornada</a></li>
                  </ol>
                </nav>
              </body>
            </html>
        """.trimIndent()

        val tocNcx = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
              <navMap>
                <navPoint id="p1" playOrder="1">
                  <navLabel><text>Prólogo NCX</text></navLabel>
                  <content src="text/ch1.xhtml"/>
                </navPoint>
                <navPoint id="p2" playOrder="2">
                  <navLabel><text>Capítulo 2 NCX</text></navLabel>
                  <content src="text/ch2.xhtml"/>
                </navPoint>
              </navMap>
            </ncx>
        """.trimIndent()

        val maliciousBlock = if (includeScriptAndIframe) {
            """<script>alert('xss')</script><iframe src="https://evil.test"></iframe><a href="javascript:steal()" onclick="evil()">link</a>"""
        } else {
            ""
        }

        val ch1Body = if (imageOnlyComic) {
            """<img src="../images/cover.png"/>"""
        } else {
            """
            <h1>Capítulo Um</h1>
            $maliciousBlock
            <p>A luz púrpura iluminava a biblioteca inteira enquanto a tempestade caía lá fora.</p>
            <img src="../images/cover.png"/>
            <p>Segundo parágrafo com pontuação preservada.</p>
            """.trimIndent()
        }

        val ch2Body = if (imageOnlyComic) {
            """<img src="../images/cover.png"/>"""
        } else {
            """
            <p>No capítulo seguinte, novos horizontes surgiram no céu estrelado.</p>
            <ul><li>Primeiro item</li><li>Segundo item</li></ul>
            """.trimIndent()
        }

        val entries = linkedMapOf(
            "META-INF/container.xml" to containerXml.toByteArray(StandardCharsets.UTF_8),
            "OEBPS/content.opf" to opfXml.toByteArray(StandardCharsets.UTF_8),
            "OEBPS/images/cover.png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A),
            "OEBPS/text/ch1.xhtml" to "<html><body>$ch1Body</body></html>".toByteArray(StandardCharsets.UTF_8),
            "OEBPS/text/ch2.xhtml" to "<html><body>$ch2Body</body></html>".toByteArray(StandardCharsets.UTF_8),
        )
        if (useEpub3Nav) {
            entries["OEBPS/nav.xhtml"] = navXhtml.toByteArray(StandardCharsets.UTF_8)
        } else {
            entries["OEBPS/toc.ncx"] = tocNcx.toByteArray(StandardCharsets.UTF_8)
        }
        return buildEpubBytes(entries)
    }

    @Test
    fun `parses epub3 metadata toc cover images and reflowable chapters while stripping scripts`() {
        val bytes = sampleEpub(includeScriptAndIframe = true, imageOnlyComic = false, useEpub3Nav = true)
        val book = ZipBytesEpubEntrySource.fromStream(ByteArrayInputStream(bytes)).use { src ->
            EpubBookParser.parse(src)
        }

        assertTrue(book.hasReflowableText)
        assertEquals("As Crônicas de Nox", book.metadata.title)
        assertEquals("Project Nox Author", book.metadata.author)
        assertEquals("Descrição oficial.", book.metadata.description)
        assertEquals("OEBPS/images/cover.png", book.metadata.coverEntryPath)

        assertEquals(2, book.toc.size)
        assertEquals("Capítulo 1: O Início", book.toc[0].title)
        assertEquals("Capítulo 2: A Jornada", book.toc[1].title)

        assertEquals(2, book.chapters.size)
        val ch1 = book.chapters[0]
        assertEquals("Capítulo 1: O Início", ch1.title)
        assertTrue(ch1.text.contains("A luz púrpura iluminava a biblioteca inteira"))
        assertTrue(ch1.text.contains("[[EPUBIMG:OEBPS/images/cover.png]]"))
        assertFalse(ch1.text.contains("alert('xss')"))
        assertFalse(ch1.text.contains("evil.test"))

        val ch2 = book.chapters[1]
        assertTrue(ch2.text.contains("• Primeiro item"))
    }

    @Test
    fun `parses epub2 ncx toc and distinguishes image-only comic epub`() {
        val ncxBytes = sampleEpub(imageOnlyComic = false, useEpub3Nav = false)
        val ncxBook = ZipBytesEpubEntrySource.fromStream(ByteArrayInputStream(ncxBytes)).use {
            EpubBookParser.parse(it)
        }
        assertEquals("Prólogo NCX", ncxBook.chapters[0].title)
        assertEquals("Capítulo 2 NCX", ncxBook.chapters[1].title)

        val comicBytes = sampleEpub(imageOnlyComic = true, useEpub3Nav = true)
        val comicBook = ZipBytesEpubEntrySource.fromStream(ByteArrayInputStream(comicBytes)).use {
            EpubBookParser.parse(it)
        }
        assertFalse(comicBook.hasReflowableText)
    }

    @Test
    fun `blocks zip slip traversal and corrupt archives`() {
        assertThrows(SecurityException::class.java) {
            EpubReader.resolveSafeZipPath("OEBPS/text", "../../../etc/passwd")
        }

        val evilZip = buildEpubBytes(
            mapOf("../../etc/passwd" to "root:x:0:0".toByteArray()),
        )
        assertThrows(SecurityException::class.java) {
            ZipBytesEpubEntrySource.fromStream(ByteArrayInputStream(evilZip))
        }

        assertThrows(IllegalArgumentException::class.java) {
            ZipBytesEpubEntrySource.fromStream(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)))
        }
    }

    @Test
    fun `validates pdf header magic and chapter routing for reflowable epub vs comic pdf`() {
        assertTrue(PdfCoverHelper.isValidPdfHeader("%PDF-1.7\n".toByteArray()))
        assertFalse(PdfCoverHelper.isValidPdfHeader("PK\u0003\u0004".toByteArray()))
        assertFalse(PdfCoverHelper.isValidPdfHeader("<html>".toByteArray()))

        assertTrue(ChapterReaderRouter.isLocalReflowableEpub("MyBook/MyBook.epub#epub_ch=0"))
        assertFalse(ChapterReaderRouter.isLocalReflowableEpub("MyComic/vol1.epub"))
        assertFalse(ChapterReaderRouter.isLocalReflowableEpub("MyDoc/manual.pdf"))
        assertTrue(ChapterReaderRouter.isNovelOrReflowableEpub(null as Source?, "book.epub#epub_ch=2"))
        assertFalse(ChapterReaderRouter.isNovelOrReflowableEpub(null as Source?, "manga/ch1.pdf"))
        val dummyNovelSource = io.mockk.mockk<INovelSource>()
        assertTrue(ChapterReaderRouter.isNovelOrReflowableEpub(dummyNovelSource, "ch1"))
    }
}
