package mihon.core.archive

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

/**
 * Abstraction over EPUB container reading so both Android `ArchiveReader` (libarchive)
 * and pure JVM ZIP streams (e.g. content pipes or unit tests) share one hardened parser.
 */
interface EpubEntrySource : Closeable {
    fun openEntry(path: String): InputStream?
    fun listEntries(): List<String>
}

class ArchiveEpubEntrySource(
    private val reader: ArchiveReader,
    private val closeReaderOnClose: Boolean = false,
) : EpubEntrySource {
    override fun openEntry(path: String): InputStream? {
        val clean = EpubReader.sanitizeZipEntryPath(path, "/")
        return reader.getInputStream(clean)
            ?: reader.getInputStream(clean.replace('/', '\\'))
    }

    override fun listEntries(): List<String> {
        return reader.useEntries { seq -> seq.map { it.name }.toList() }
    }

    override fun close() {
        if (closeReaderOnClose) {
            reader.close()
        }
    }
}

class ZipBytesEpubEntrySource(
    private val entries: Map<String, ByteArray>,
) : EpubEntrySource {
    override fun openEntry(path: String): InputStream? {
        val clean = EpubReader.sanitizeZipEntryPath(path, "/").replace('\\', '/')
        val bytes = entries[clean]
            ?: entries.entries.firstOrNull { it.key.equals(clean, ignoreCase = true) }?.value
            ?: return null
        return ByteArrayInputStream(bytes)
    }

    override fun listEntries(): List<String> = entries.keys.toList()

    override fun close() = Unit

    companion object {
        fun fromStream(
            input: InputStream,
            maxEntryBytes: Long = EpubReader.MAX_ENTRY_BYTES,
            maxTotalBytes: Long = EpubBookParser.MAX_TOTAL_BOOK_BYTES,
        ): ZipBytesEpubEntrySource {
            val map = LinkedHashMap<String, ByteArray>()
            var total = 0L
            ZipInputStream(input).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    val cleanName = EpubReader.sanitizeZipEntryPath(entry.name, "/")
                    if (cleanName.isEmpty()) {
                        zis.closeEntry()
                        continue
                    }
                    val bytes = EpubReader.readBoundedBytes(zis, maxEntryBytes)
                    total += bytes.size
                    if (total > maxTotalBytes) {
                        throw IOException("EPUB archive exceeds uncompressed limit of $maxTotalBytes bytes")
                    }
                    map[cleanName] = bytes
                    zis.closeEntry()
                }
            }
            if (map.isEmpty()) {
                throw IllegalArgumentException("EPUB archive is empty or corrupted")
            }
            return ZipBytesEpubEntrySource(map)
        }
    }
}

data class EpubMetadata(
    val title: String? = null,
    val author: String? = null,
    val description: String? = null,
    val coverEntryPath: String? = null,
)

data class EpubTocEntry(
    val title: String,
    val href: String,
    val spineIndex: Int?,
)

data class EpubChapterContent(
    val spineIndex: Int,
    val href: String,
    val title: String,
    val text: String,
    val blocks: List<String>,
)

data class EpubBook(
    val metadata: EpubMetadata,
    val toc: List<EpubTocEntry>,
    val chapters: List<EpubChapterContent>,
    val hasReflowableText: Boolean,
)

/**
 * Hardened parser for EPUB 2 & EPUB 3 books:
 * - Blocks ZIP Slip path traversal (`../`) and unbounded decompression
 * - Strips `<script>`, `<iframe>`, event handlers, and unsafe `javascript:` URLs
 * - Extracts metadata, cover path, EPUB3 nav / EPUB2 NCX table of contents, and reflowable chapters
 * - Detects image-only comic EPUBs (`hasReflowableText == false`) to preserve page-based comic fallback
 */
object EpubBookParser {
    const val MAX_TOTAL_BOOK_BYTES = 128L * 1024L * 1024L
    private const val MAX_SPINE_ITEMS = 2000
    private const val MIN_REFLOWABLE_TEXT_CHARS = 16

    fun parse(reader: EpubReader, fallbackTitle: String? = null): EpubBook {
        return ArchiveEpubEntrySource(reader.getArchiveReader(), closeReaderOnClose = false).use { source ->
            parse(source, fallbackTitle)
        }
    }

    fun parse(source: EpubEntrySource, fallbackTitle: String? = null): EpubBook {
        val packageHref = findPackageHref(source)
        val packageBase = parentDir(packageHref)
        val opfText = readEntryUtf8(source, packageHref)
            ?: throw IOException("EPUB package document not found: $packageHref")
        val opfDoc = Jsoup.parse(opfText, "", Parser.xmlParser())

        val metadata = parseMetadata(opfDoc, packageBase, source)
        val manifestItems = parseManifest(opfDoc, packageBase)
        val spineIds = opfDoc.select("spine > itemref")
            .map { it.attr("idref").trim() }
            .filter { it.isNotEmpty() }
            .take(MAX_SPINE_ITEMS)

        val spineEntries = spineIds.mapNotNull { manifestItems[it] }
            .filter { item ->
                val media = item.mediaType.lowercase()
                media.contains("html") || media.contains("xml") || item.href.endsWith(".html", true) ||
                    item.href.endsWith(".xhtml", true) || item.href.endsWith(".htm", true)
            }

        val spineIndexByHref = spineEntries.mapIndexed { idx, item ->
            item.resolvedPath to idx
        }.toMap()

        val tocEntries = parseToc(opfDoc, manifestItems, packageBase, source, spineIndexByHref)
        val tocTitleBySpineIndex = tocEntries
            .filter { it.spineIndex != null && it.title.isNotBlank() }
            .groupBy { it.spineIndex!! }
            .mapValues { (_, list) -> list.first().title }

        var totalBytesRead = opfText.length.toLong()
        var totalTextChars = 0
        val parsedChapters = mutableListOf<EpubChapterContent>()

        for ((index, spineItem) in spineEntries.withIndex()) {
            val chapterHtml = readEntryUtf8(source, spineItem.resolvedPath) ?: continue
            totalBytesRead += chapterHtml.length
            if (totalBytesRead > MAX_TOTAL_BOOK_BYTES) {
                throw IOException("EPUB total uncompressed content exceeded limit")
            }

            val chapterBase = parentDir(spineItem.resolvedPath)
            val doc = Jsoup.parse(chapterHtml, "", Parser.htmlParser())
            sanitizeDocument(doc)

            val docHeading = doc.selectFirst("h1, h2, h3, title")?.text()?.trim()?.takeIf { it.isNotBlank() }
            val resolvedTitle = tocTitleBySpineIndex[index]
                ?: docHeading
                ?: fallbackTitle?.let { if (spineEntries.size == 1) it else "Capítulo ${index + 1}" }
                ?: "Capítulo ${index + 1}"

            val formattedText = extractReflowableText(doc, chapterBase)
            val blocks = formattedText.split("\n\n").map { it.trim() }.filter { it.isNotEmpty() }
            val nonImageCharCount = blocks
                .filterNot { it.startsWith("[[EPUBIMG:") && it.endsWith("]]") }
                .sumOf { it.length }
            totalTextChars += nonImageCharCount

            if (blocks.isNotEmpty()) {
                parsedChapters += EpubChapterContent(
                    spineIndex = index,
                    href = spineItem.resolvedPath,
                    title = resolvedTitle,
                    text = formattedText,
                    blocks = blocks,
                )
            }
        }

        val hasText = totalTextChars >= MIN_REFLOWABLE_TEXT_CHARS
        return EpubBook(
            metadata = metadata,
            toc = tocEntries,
            chapters = parsedChapters,
            hasReflowableText = hasText,
        )
    }

    private data class ManifestItem(
        val id: String,
        val href: String,
        val resolvedPath: String,
        val mediaType: String,
        val properties: String,
    )

    private fun parseManifest(opfDoc: Document, packageBase: String): Map<String, ManifestItem> {
        val result = LinkedHashMap<String, ManifestItem>()
        for (item in opfDoc.select("manifest > item")) {
            val id = item.attr("id").trim()
            val href = item.attr("href").trim()
            if (id.isEmpty() || href.isEmpty()) continue
            val resolved = runCatching {
                EpubReader.resolveSafeZipPath(packageBase, href, "/")
            }.getOrNull() ?: throw SecurityException("Unsafe EPUB manifest path: $href")

            result[id] = ManifestItem(
                id = id,
                href = href,
                resolvedPath = resolved,
                mediaType = item.attr("media-type").trim(),
                properties = item.attr("properties").trim(),
            )
        }
        return result
    }

    private fun findPackageHref(source: EpubEntrySource): String {
        val containerXml = readEntryUtf8(source, "META-INF/container.xml")
        if (containerXml != null) {
            val containerDoc = Jsoup.parse(containerXml, "", Parser.xmlParser())
            val fullPath = containerDoc.selectFirst("rootfile")?.attr("full-path")?.trim()
            if (!fullPath.isNullOrBlank()) {
                return EpubReader.sanitizeZipEntryPath(fullPath, "/")
            }
        }
        val candidates = listOf("OEBPS/content.opf", "OPS/content.opf", "content.opf", "package.opf")
        for (candidate in candidates) {
            if (source.openEntry(candidate)?.use { true } == true) {
                return candidate
            }
        }
        val discovered = source.listEntries().firstOrNull { it.endsWith(".opf", ignoreCase = true) }
        return discovered?.let { EpubReader.sanitizeZipEntryPath(it, "/") }
            ?: throw IllegalArgumentException("EPUB does not contain container.xml or OPF package")
    }

    private fun parseMetadata(
        opfDoc: Document,
        packageBase: String,
        source: EpubEntrySource,
    ): EpubMetadata {
        val title = opfDoc.getElementsByTag("dc:title").firstOrNull()?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: opfDoc.selectFirst("metadata title")?.text()?.trim()?.takeIf { it.isNotEmpty() }
        val creators = opfDoc.getElementsByTag("dc:creator")
            .mapNotNull { it.text().trim().takeIf { t -> t.isNotEmpty() } }
        val author = creators.takeIf { it.isNotEmpty() }?.joinToString(", ")
        val rawDesc = opfDoc.getElementsByTag("dc:description").firstOrNull()?.text()?.trim()?.takeIf { it.isNotEmpty() }
        val description = rawDesc?.let { Jsoup.parse(it).text().trim() }?.takeIf { it.isNotEmpty() }

        var coverPath: String? = null
        val manifestItems = opfDoc.select("manifest > item")

        // EPUB 3 cover-image property
        val epub3Cover = manifestItems.firstOrNull {
            it.attr("properties").split(' ').any { prop -> prop.equals("cover-image", ignoreCase = true) }
        }
        if (epub3Cover != null) {
            coverPath = runCatching {
                EpubReader.resolveSafeZipPath(packageBase, epub3Cover.attr("href"), "/")
            }.getOrNull()
        }

        // EPUB 2 <meta name="cover" content="id" />
        if (coverPath == null) {
            val coverId = opfDoc.selectFirst("metadata > meta[name=cover]")?.attr("content")?.trim()
            if (!coverId.isNullOrEmpty()) {
                val item = manifestItems.firstOrNull { it.attr("id") == coverId }
                if (item != null) {
                    val candidate = runCatching {
                        EpubReader.resolveSafeZipPath(packageBase, item.attr("href"), "/")
                    }.getOrNull()
                    if (candidate != null && item.attr("media-type").startsWith("image/", ignoreCase = true)) {
                        coverPath = candidate
                    }
                }
            }
        }

        // Fallback manifest item with "cover" in id and image media-type
        if (coverPath == null) {
            val fallbackItem = manifestItems.firstOrNull {
                it.attr("media-type").startsWith("image/", ignoreCase = true) &&
                    it.attr("id").contains("cover", ignoreCase = true)
            }
            if (fallbackItem != null) {
                coverPath = runCatching {
                    EpubReader.resolveSafeZipPath(packageBase, fallbackItem.attr("href"), "/")
                }.getOrNull()
            }
        }

        // Verify cover entry actually exists
        if (coverPath != null && source.openEntry(coverPath)?.use { true } != true) {
            coverPath = null
        }

        return EpubMetadata(
            title = title,
            author = author,
            description = description,
            coverEntryPath = coverPath,
        )
    }

    private fun parseToc(
        opfDoc: Document,
        manifest: Map<String, ManifestItem>,
        packageBase: String,
        source: EpubEntrySource,
        spineIndexByHref: Map<String, Int>,
    ): List<EpubTocEntry> {
        // Prefer EPUB 3 nav document
        val navItem = manifest.values.firstOrNull {
            it.properties.split(' ').any { prop -> prop.equals("nav", ignoreCase = true) }
        }
        if (navItem != null) {
            val navHtml = readEntryUtf8(source, navItem.resolvedPath)
            if (navHtml != null) {
                val navDoc = Jsoup.parse(navHtml, "", Parser.htmlParser())
                val navBase = parentDir(navItem.resolvedPath)
                val tocNav = navDoc.select("nav[epub|type=toc], nav[role=doc-toc], nav#toc, nav").firstOrNull()
                val links = tocNav?.select("a[href]").orEmpty()
                val entries = links.mapNotNull { link ->
                    val label = link.text().trim()
                    val href = link.attr("href").trim()
                    if (label.isEmpty() || href.isEmpty()) return@mapNotNull null
                    val target = runCatching { EpubReader.resolveSafeZipPath(navBase, href, "/") }.getOrNull()
                        ?: return@mapNotNull null
                    EpubTocEntry(
                        title = label,
                        href = target,
                        spineIndex = spineIndexByHref[target],
                    )
                }
                if (entries.isNotEmpty()) return entries
            }
        }

        // Fallback to EPUB 2 NCX
        val ncxId = opfDoc.selectFirst("spine")?.attr("toc")?.trim()
        val ncxItem = ncxId?.let { manifest[it] }
            ?: manifest.values.firstOrNull { it.mediaType.equals("application/x-dtbncx+xml", ignoreCase = true) || it.href.endsWith(".ncx", true) }
        if (ncxItem != null) {
            val ncxXml = readEntryUtf8(source, ncxItem.resolvedPath)
            if (ncxXml != null) {
                val ncxDoc = Jsoup.parse(ncxXml, "", Parser.xmlParser())
                val ncxBase = parentDir(ncxItem.resolvedPath)
                val entries = ncxDoc.select("navPoint").mapNotNull { np ->
                    val label = np.selectFirst("> navLabel > text")?.text()?.trim().orEmpty()
                    val src = np.selectFirst("> content")?.attr("src")?.trim().orEmpty()
                    if (label.isEmpty() || src.isEmpty()) return@mapNotNull null
                    val target = runCatching { EpubReader.resolveSafeZipPath(ncxBase, src, "/") }.getOrNull()
                        ?: return@mapNotNull null
                    EpubTocEntry(
                        title = label,
                        href = target,
                        spineIndex = spineIndexByHref[target],
                    )
                }
                if (entries.isNotEmpty()) return entries
            }
        }

        // Synthesize ToC from spine if neither nav nor ncx existed
        val entries = mutableListOf<EpubTocEntry>()
        for ((path, idx) in spineIndexByHref) {
            entries += EpubTocEntry(
                title = "Capítulo ${idx + 1}",
                href = path,
                spineIndex = idx,
            )
        }
        return entries
    }

    private fun sanitizeDocument(doc: Document) {
        doc.outputSettings().prettyPrint(false)
        doc.select(
            "script, style, noscript, iframe, object, embed, applet, form, button, input, select, textarea, " +
                "[style*='display:none'], [style*='display: none'], [hidden]",
        ).remove()

        // Remove inline JS event handlers and javascript: URIs
        for (el: Element in doc.allElements) {
            val toRemove = el.attributes().asList()
                .filter { attr ->
                    attr.key.startsWith("on", ignoreCase = true) ||
                        attr.value.trim().startsWith("javascript:", ignoreCase = true)
                }
                .map { it.key }
            for (key in toRemove) {
                el.removeAttr(key)
            }
        }
    }

    private fun extractReflowableText(doc: Document, chapterBase: String): String {
        doc.select("img, image").forEach { img ->
            val rawSrc = img.attr("src")
                .ifBlank { img.attr("xlink:href") }
                .ifBlank { img.attr("href") }
                .trim()
            if (rawSrc.isNotEmpty() && !rawSrc.startsWith("http", ignoreCase = true) && !rawSrc.startsWith("data:", ignoreCase = true)) {
                val resolved = runCatching {
                    EpubReader.resolveSafeZipPath(chapterBase, rawSrc, "/")
                }.getOrNull()
                if (!resolved.isNullOrBlank()) {
                    img.before("\n\n[[EPUBIMG:$resolved]]\n\n")
                }
            }
            img.remove()
        }

        doc.select("li").forEach { li ->
            li.prependText("• ")
        }

        val html = doc.body().html()
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</(p|div|h[1-6]|li|blockquote|tr|section|article|pre|figure|figcaption|dt|dd)>"), "\n\n")
            .replace(Regex("(?i)<hr\\s*/?>"), "\n\n* * *\n\n")
            .replace(Regex("(?i)<(p|div)[^>]*>"), "")
            .replace(Regex("<[^>]+>"), "")

        val unescaped = Parser.unescapeEntities(html, false)
        return unescaped
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ')
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n\n")
            .trim()
    }

    private fun readEntryUtf8(source: EpubEntrySource, path: String): String? {
        return source.openEntry(path)?.use { stream ->
            EpubReader.readBoundedBytes(stream, EpubReader.MAX_ENTRY_BYTES).toString(StandardCharsets.UTF_8)
        }
    }

    private fun parentDir(path: String): String {
        val clean = path.replace('\\', '/')
        val idx = clean.lastIndexOf('/')
        return if (idx >= 0) clean.substring(0, idx) else ""
    }
}
