package mihon.core.archive

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Wrapper over ArchiveReader to load files in epub format.
 */
class EpubReader(private val reader: ArchiveReader) : Closeable by reader {

    /**
     * Path separator used by this epub.
     */
    private val pathSeparator = getPathSeparator()

    /**
     * Returns an input stream for reading the contents of the specified zip file entry.
     */
    fun getInputStream(entryName: String): InputStream? {
        val clean = sanitizeZipEntryPath(entryName)
        return reader.getInputStream(clean)
            ?: if (pathSeparator != "/") {
                reader.getInputStream(clean.replace(pathSeparator, "/"))
            } else {
                null
            }
    }

    fun getArchiveReader(): ArchiveReader = reader

    fun readBoundedText(entryName: String, maxBytes: Long = MAX_ENTRY_BYTES): String? {
        return getInputStream(entryName)?.use { stream ->
            readBoundedBytes(stream, maxBytes).toString(StandardCharsets.UTF_8)
        }
    }

    /**
     * Returns the path of all the images found in the epub file.
     */
    fun getImagesFromPages(): List<String> {
        val ref = getPackageHref()
        val doc = getPackageDocument(ref)
        val pages = getPagesFromDocument(doc)
        return getImagesFromPages(pages, ref)
    }

    /**
     * Returns the path to the package document.
     */
    fun getPackageHref(): String {
        val meta = getInputStream(resolveZipPath("META-INF", "container.xml"))
        if (meta != null) {
            val metaDoc = meta.use { Jsoup.parse(it, null, "", Parser.xmlParser()) }
            val path = metaDoc.getElementsByTag("rootfile").first()?.attr("full-path")
            if (path != null) {
                return sanitizeZipEntryPath(path)
            }
        }
        return resolveZipPath("OEBPS", "content.opf")
    }

    /**
     * Returns the package document where all the files are listed.
     *
     * Missing/malformed OPF entries yield an empty document instead of crashing.
     */
    fun getPackageDocument(ref: String): Document {
        val stream = getInputStream(ref)
            ?: throw IOException("Missing EPUB OPF package document: $ref")
        return stream.use { Jsoup.parse(readBoundedBytes(it, MAX_ENTRY_BYTES).toString(StandardCharsets.UTF_8), "", Parser.xmlParser()) }
    }

    /**
     * Returns all the pages from the epub.
     */
    private fun getPagesFromDocument(document: Document): List<String> {
        val pages = document.select("manifest > item")
            .filter { node -> "application/xhtml+xml" == node.attr("media-type") }
            .associateBy { it.attr("id") }

        val spine = document.select("spine > itemref").map { it.attr("idref") }
        return spine
            .mapNotNull { pages[it] }
            .map { it.attr("href") }
            .filter { it.isNotBlank() && isSafeEntryPath(it) }
    }

    /**
     * Returns all the images contained in every page from the epub.
     */
    private fun getImagesFromPages(pages: List<String>, packageHref: String): List<String> {
        val result = mutableListOf<String>()
        val basePath = getParentDirectory(packageHref)
        pages.forEach { page ->
            val entryPath = resolveZipPath(basePath, page)
            if (!isSafeEntryPath(entryPath)) return@forEach
            val stream = getInputStream(entryPath) ?: return@forEach
            val document = stream.use { Jsoup.parse(it, null, "") }
            val imageBasePath = getParentDirectory(entryPath)

            document.allElements.forEach {
                when (it.tagName()) {
                    "img" -> resolveZipPath(imageBasePath, it.attr("src"))
                        .takeIf(::isSafeEntryPath)
                        ?.let(result::add)
                    "image" -> resolveZipPath(imageBasePath, it.attr("xlink:href"))
                        .takeIf(::isSafeEntryPath)
                        ?.let(result::add)
                }
            }
        }

        return result
    }

    /**
     * Rejects entry paths that escape the archive root or are otherwise unusable.
     */
    private fun isSafeEntryPath(path: String): Boolean {
        if (path.isBlank()) return false
        val normalized = path.replace('\\', '/')
        if (normalized.startsWith("/")) return false
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) return false
        return segments.none { it.isEmpty() || it == "." }
    }

    /**
     * Returns the path separator used by the epub file.
     */
    private fun getPathSeparator(): String {
        val meta = getInputStream("META-INF\\container.xml")
        return if (meta != null) {
            meta.close()
            "\\"
        } else {
            "/"
        }
    }

    /**
     * Resolves a zip path safely from base and relative components, blocking ZIP path traversal.
     */
    private fun resolveZipPath(basePath: String, relativePath: String): String {
        return resolveSafeZipPath(basePath, relativePath, pathSeparator)
    }

    /**
     * Gets the parent directory of a path.
     */
    private fun getParentDirectory(path: String): String {
        val normalized = path.replace('\\', pathSeparator[0]).replace('/', pathSeparator[0])
        val separatorIndex = normalized.lastIndexOf(pathSeparator)
        return if (separatorIndex >= 0) {
            normalized.substring(0, separatorIndex)
        } else {
            ""
        }
    }

    companion object {
        const val MAX_ENTRY_BYTES = 16L * 1024L * 1024L

        internal fun readBoundedBytes(stream: InputStream, maxBytes: Long = MAX_ENTRY_BYTES): ByteArray {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IOException("EPUB entry exceeds size limit of $maxBytes bytes")
                }
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }

        fun resolveSafeZipPath(
            basePath: String,
            relativePath: String,
            separator: String = "/",
        ): String {
            val stripped = relativePath
                .substringBefore('#')
                .substringBefore('?')
                .trim()
            val decoded = runCatching {
                URLDecoder.decode(stripped, StandardCharsets.UTF_8.name())
            }.getOrDefault(stripped)

            if (decoded.contains('\u0000')) {
                throw SecurityException("Null byte in EPUB entry path")
            }

            val isRootRelative = decoded.startsWith("/") || decoded.startsWith("\\")
            val stack = ArrayDeque<String>()
            if (!isRootRelative && basePath.isNotBlank()) {
                for (seg in basePath.split('/', '\\')) {
                    when (seg) {
                        "", "." -> Unit
                        ".." -> {
                            if (stack.isNotEmpty()) stack.removeLast()
                        }
                        else -> stack.addLast(seg)
                    }
                }
            }

            for (seg in decoded.split('/', '\\')) {
                when (seg) {
                    "", "." -> Unit
                    ".." -> {
                        if (stack.isEmpty()) {
                            throw SecurityException("EPUB path traversal blocked: $relativePath")
                        }
                        stack.removeLast()
                    }
                    else -> stack.addLast(seg)
                }
            }

            return stack.joinToString(separator)
        }

        internal fun sanitizeZipEntryPath(rawPath: String, separator: String = "/"): String {
            return resolveSafeZipPath("", rawPath, separator)
        }
    }
}
