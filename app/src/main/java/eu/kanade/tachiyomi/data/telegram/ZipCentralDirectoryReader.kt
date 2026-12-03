package eu.kanade.tachiyomi.data.telegram

import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Lightweight, zero-copy ZIP32 / ZIP64 Central Directory reader.
 * Allows inspecting the table of contents (internal CBZ/ZIP chapters or chapter directories)
 * using only the trailing End-of-Central-Directory (~66 KB) and Central Directory slice,
 * enabling partial TDLib range downloads for multi-gigabyte archives without reading the full file.
 */
object ZipCentralDirectoryReader {

    private const val EOCD_SIGNATURE = 0x06054b50
    private const val ZIP64_EOCD_LOCATOR_SIGNATURE = 0x07064b50
    private const val ZIP64_EOCD_SIGNATURE = 0x06064b50
    private const val CEN_SIGNATURE = 0x02014b50
    const val DEFAULT_TAIL_READ_BYTES = 66_000L

    private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "bmp")

    data class CentralDirectoryLocation(
        val offset: Long,
        val size: Long,
        val entryCount: Long,
        val isZip64: Boolean = false,
    )

    data class ZipCdEntry(
        val name: String,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val compressionMethod: Int,
        val localHeaderOffset: Long,
        val isDirectory: Boolean,
    )

    /**
     * Scans [tailBytes] (representing bytes starting at [tailStartOffset] up to [fileSize])
     * to locate the ZIP Central Directory.
     */
    fun locateCentralDirectory(
        tailBytes: ByteArray,
        tailStartOffset: Long,
        fileSize: Long,
    ): CentralDirectoryLocation? {
        if (tailBytes.size < 22 || fileSize < 22L) return null
        val buf = ByteBuffer.wrap(tailBytes).order(ByteOrder.LITTLE_ENDIAN)

        var eocdPos = -1
        val minPos = 0
        for (pos in (tailBytes.size - 22) downTo minPos) {
            if (buf.getInt(pos) == EOCD_SIGNATURE) {
                val commentLen = buf.getShort(pos + 20).toInt() and 0xFFFF
                if (pos + 22 + commentLen <= tailBytes.size) {
                    eocdPos = pos
                    break
                }
            }
        }
        if (eocdPos < 0) return null

        val diskEntries = (buf.getShort(eocdPos + 10).toInt() and 0xFFFF).toLong()
        val cdSize = (buf.getInt(eocdPos + 12).toLong() and 0xFFFFFFFFL)
        val cdOffset = (buf.getInt(eocdPos + 16).toLong() and 0xFFFFFFFFL)

        // Check for ZIP64 locator immediately preceding EOCD (20 bytes before eocdPos)
        val needsZip64 = cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL || diskEntries == 0xFFFFL
        if (eocdPos >= 20 && buf.getInt(eocdPos - 20) == ZIP64_EOCD_LOCATOR_SIGNATURE) {
            val z64Offset = buf.getLong(eocdPos - 12)
            val z64LocalIdx = (z64Offset - tailStartOffset).toInt()
            if (z64Offset >= tailStartOffset && z64LocalIdx >= 0 && z64LocalIdx + 56 <= tailBytes.size) {
                if (buf.getInt(z64LocalIdx) == ZIP64_EOCD_SIGNATURE) {
                    val z64Entries = buf.getLong(z64LocalIdx + 32)
                    val z64CdSize = buf.getLong(z64LocalIdx + 40)
                    val z64CdOffset = buf.getLong(z64LocalIdx + 48)
                    if (z64CdOffset >= 0L && z64CdSize > 0L && z64CdOffset + z64CdSize <= fileSize) {
                        return CentralDirectoryLocation(
                            offset = z64CdOffset,
                            size = z64CdSize,
                            entryCount = z64Entries,
                            isZip64 = true,
                        )
                    }
                }
            }
            if (needsZip64) return null
        }

        if (needsZip64) return null
        if (cdOffset < 0L || cdSize <= 0L || cdOffset + cdSize > fileSize) return null
        return CentralDirectoryLocation(
            offset = cdOffset,
            size = cdSize,
            entryCount = diskEntries,
            isZip64 = false,
        )
    }

    /**
     * Parses raw Central Directory bytes into [ZipCdEntry] records without touching payload bytes.
     */
    fun parseCentralDirectory(
        cdBytes: ByteArray,
        maxEntries: Int = TelegramDocumentClassifier.MAX_ARCHIVE_ENTRIES,
    ): List<ZipCdEntry> {
        val entries = ArrayList<ZipCdEntry>(minOf(maxEntries, 512))
        val buf = ByteBuffer.wrap(cdBytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 0
        while (pos + 46 <= cdBytes.size) {
            val sig = buf.getInt(pos)
            if (sig != CEN_SIGNATURE) break
            if (entries.size >= maxEntries) {
                throw IllegalStateException("ARCHIVE_TOO_MANY_ENTRIES")
            }

            val flags = buf.getShort(pos + 8).toInt() and 0xFFFF
            val method = buf.getShort(pos + 10).toInt() and 0xFFFF
            var compSize = buf.getInt(pos + 20).toLong() and 0xFFFFFFFFL
            var uncompSize = buf.getInt(pos + 24).toLong() and 0xFFFFFFFFL
            val nameLen = buf.getShort(pos + 28).toInt() and 0xFFFF
            val extraLen = buf.getShort(pos + 30).toInt() and 0xFFFF
            val commentLen = buf.getShort(pos + 32).toInt() and 0xFFFF
            var localOff = buf.getInt(pos + 42).toLong() and 0xFFFFFFFFL

            val headerEnd = pos + 46 + nameLen + extraLen + commentLen
            if (headerEnd > cdBytes.size) break

            val charset = if ((flags and 0x0800) != 0) StandardCharsets.UTF_8 else StandardCharsets.ISO_8859_1
            val name = String(cdBytes, pos + 46, nameLen, charset)

            // Parse ZIP64 extended extra field (tag 0x0001) if any field is 0xFFFFFFFF
            if ((compSize == 0xFFFFFFFFL || uncompSize == 0xFFFFFFFFL || localOff == 0xFFFFFFFFL) && extraLen >= 4) {
                var exPos = pos + 46 + nameLen
                val exEnd = exPos + extraLen
                while (exPos + 4 <= exEnd) {
                    val headerId = buf.getShort(exPos).toInt() and 0xFFFF
                    val dataSize = buf.getShort(exPos + 2).toInt() and 0xFFFF
                    if (exPos + 4 + dataSize > exEnd) break
                    if (headerId == 0x0001) {
                        var cursor = exPos + 4
                        if (uncompSize == 0xFFFFFFFFL && cursor + 8 <= exPos + 4 + dataSize) {
                            uncompSize = buf.getLong(cursor)
                            cursor += 8
                        }
                        if (compSize == 0xFFFFFFFFL && cursor + 8 <= exPos + 4 + dataSize) {
                            compSize = buf.getLong(cursor)
                            cursor += 8
                        }
                        if (localOff == 0xFFFFFFFFL && cursor + 8 <= exPos + 4 + dataSize) {
                            localOff = buf.getLong(cursor)
                        }
                        break
                    }
                    exPos += 4 + dataSize
                }
            }

            entries.add(
                ZipCdEntry(
                    name = name,
                    compressedSize = compSize,
                    uncompressedSize = uncompSize,
                    compressionMethod = method,
                    localHeaderOffset = localOff,
                    isDirectory = name.endsWith('/'),
                ),
            )
            pos = headerEnd
        }
        return entries
    }

    /**
     * Reads Central Directory directly from a local (potentially sparse!) file via [RandomAccessFile].
     */
    fun readEntriesFromFile(file: File): List<ZipCdEntry>? = runCatching {
        if (!file.exists() || file.length() < 22L) return@runCatching null
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val tailLen = minOf(len, DEFAULT_TAIL_READ_BYTES).toInt()
            val tailStart = len - tailLen
            val tailBytes = ByteArray(tailLen)
            raf.seek(tailStart)
            raf.readFully(tailBytes)
            val loc = locateCentralDirectory(tailBytes, tailStart, len) ?: return@use null
            if (loc.size > 32L * 1024L * 1024L) return@use null
            val cdBytes = ByteArray(loc.size.toInt())
            raf.seek(loc.offset)
            raf.readFully(cdBytes)
            parseCentralDirectory(cdBytes)
        }
    }.getOrNull()

    /**
     * Inspects parsed entries using the exact same ZipSlip, ZipBomb, and subchapter-grouping rules
     * as full [TelegramDocumentClassifier.inspectZipArchiveSafely], without reading page bytes.
     */
    fun buildInspectionFromEntries(entries: List<ZipCdEntry>): ArchiveInspectionResult {
        if (entries.size > TelegramDocumentClassifier.MAX_ARCHIVE_ENTRIES) {
            return ArchiveInspectionResult(
                isValid = false,
                hasInternalChapterSplit = false,
                errorReason = "ARCHIVE_TOO_MANY_ENTRIES",
            )
        }

        val imageEntries = mutableListOf<String>()
        val nestedArchives = mutableListOf<String>()
        var totalUncompressed = 0L

        for (entry in entries) {
            if (!TelegramDocumentClassifier.isSafeArchiveEntryPath(entry.name)) {
                return ArchiveInspectionResult(
                    isValid = false,
                    hasInternalChapterSplit = false,
                    errorReason = "UNSAFE_ENTRY_PATH",
                )
            }
            if (entry.isDirectory || entry.name.contains("__MACOSX")) continue

            val size = entry.uncompressedSize
            if (size > TelegramDocumentClassifier.MAX_SINGLE_ENTRY_BYTES) {
                return ArchiveInspectionResult(
                    isValid = false,
                    hasInternalChapterSplit = false,
                    errorReason = "ENTRY_TOO_LARGE",
                )
            }
            if (entry.compressedSize > 0L && size > 10_000_000L && size / entry.compressedSize > TelegramDocumentClassifier.MAX_COMPRESSION_RATIO) {
                return ArchiveInspectionResult(
                    isValid = false,
                    hasInternalChapterSplit = false,
                    errorReason = "ZIP_BOMB_DETECTED",
                )
            }
            if (size > 0L) {
                totalUncompressed += size
                if (totalUncompressed > TelegramDocumentClassifier.MAX_UNCOMPRESSED_BYTES) {
                    return ArchiveInspectionResult(
                        isValid = false,
                        hasInternalChapterSplit = false,
                        errorReason = "ZIP_BOMB_DETECTED",
                    )
                }
            }

            val ext = entry.name.substringAfterLast('.', "").lowercase()
            when {
                ext in IMAGE_EXT -> imageEntries.add(entry.name)
                ext == "cbz" || ext == "zip" -> nestedArchives.add(entry.name)
            }
        }

        val subChapters = mutableListOf<InternalSubChapter>()
        if (nestedArchives.size >= 2) {
            nestedArchives.sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                .forEachIndexed { idx, path ->
                    val parsed = TelegramDocumentClassifier.extractDocInfo(path.substringAfterLast('/'))
                    subChapters.add(
                        InternalSubChapter(
                            title = parsed.displayChapterTitle.ifBlank { path.substringAfterLast('/').substringBeforeLast('.') },
                            chapterNumber = if (parsed.chapterStart >= 0f) parsed.chapterStart else (idx + 1).toFloat(),
                            internalPath = path,
                            isNestedArchive = true,
                        ),
                    )
                }
        } else {
            val groupedByDir = imageEntries
                .filter { '/' in it }
                .groupBy { it.substringBeforeLast('/') }
            if (groupedByDir.size >= 2) {
                groupedByDir.keys
                    .sortedWith { a, b -> a.compareToCaseInsensitiveNaturalOrder(b) }
                    .forEachIndexed { idx, dirPath ->
                        val folderName = dirPath.substringAfterLast('/')
                        val parsed = TelegramDocumentClassifier.extractDocInfo("$folderName.cbz")
                        val cleanTitle = if (parsed.chapterStart >= 0f) {
                            val numStr = if (parsed.chapterStart % 1f == 0f) {
                                parsed.chapterStart.toInt().toString()
                            } else {
                                parsed.chapterStart.toString().trimEnd('0').trimEnd('.')
                            }
                            "Capítulo $numStr"
                        } else {
                            folderName
                        }
                        subChapters.add(
                            InternalSubChapter(
                                title = cleanTitle,
                                chapterNumber = if (parsed.chapterStart >= 0f) parsed.chapterStart else (idx + 1).toFloat(),
                                internalPath = dirPath,
                                isNestedArchive = false,
                            ),
                        )
                    }
            }
        }

        return ArchiveInspectionResult(
            isValid = true,
            hasInternalChapterSplit = subChapters.size >= 2,
            subChapters = subChapters,
            loosePageCount = imageEntries.size,
        )
    }

    /**
     * Checks whether a byte range [localHeaderOffset, localHeaderOffset + 30 + extra + compressedSize)
     * would cover a given entry inside the archive.
     */
    fun computeEntrySpan(entry: ZipCdEntry, nextEntryOffset: Long?, fileSize: Long): Pair<Long, Long> {
        val start = entry.localHeaderOffset.coerceAtLeast(0L)
        val end = when {
            nextEntryOffset != null && nextEntryOffset > start -> minOf(nextEntryOffset, fileSize)
            else -> minOf(start + 1024L + entry.compressedSize + 1024L, fileSize)
        }
        return start to (end - start).coerceAtLeast(1L)
    }
}
