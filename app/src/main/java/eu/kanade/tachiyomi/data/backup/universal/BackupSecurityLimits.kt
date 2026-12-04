package eu.kanade.tachiyomi.data.backup.universal

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * Security bounds and traversal-safe archive readers for untrusted backup files.
 */
object BackupSecurityLimits {
    const val MAX_FILE_BYTES: Long = 256L * 1024L * 1024L
    const val MAX_DECOMPRESSED_BYTES: Long = 256L * 1024L * 1024L
    const val MAX_ZIP_ENTRIES: Int = 5_000
    const val MAX_SINGLE_ENTRY_BYTES: Long = 64L * 1024L * 1024L

    fun readBounded(
        input: InputStream,
        maxBytes: Long = MAX_FILE_BYTES,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IOException("Backup payload exceeds security size limit ($maxBytes bytes)")
            }
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    fun gunzipBounded(
        compressed: ByteArray,
        maxBytes: Long = MAX_DECOMPRESSED_BYTES,
    ): ByteArray {
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gz ->
            return readBounded(gz, maxBytes)
        }
    }

    fun validateZipEntryName(rawName: String): String {
        val normalized = rawName.replace('\\', '/')
        if (normalized.isEmpty() || normalized.startsWith("/")) {
            throw SecurityException("Blocked absolute ZIP entry path: $rawName")
        }
        val segments = normalized.split('/')
        if (segments.any { it == ".." }) {
            throw SecurityException("Blocked path traversal in ZIP entry: $rawName")
        }
        return normalized.trimEnd('/')
    }

    /**
     * Reads ZIP entries into memory safely under global entry count, per-entry, and total
     * uncompressed limits, rejecting any ZIP-slip traversal names.
     */
    fun readZipEntriesBounded(
        zipBytes: ByteArray,
        maxEntries: Int = MAX_ZIP_ENTRIES,
        maxSingleEntryBytes: Long = MAX_SINGLE_ENTRY_BYTES,
        maxTotalBytes: Long = MAX_DECOMPRESSED_BYTES,
    ): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        var totalBytes = 0L
        var count = 0
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                count++
                if (count > maxEntries) {
                    throw IOException("ZIP archive exceeds maximum entry limit ($maxEntries)")
                }
                val safeName = validateZipEntryName(entry.name)
                if (!entry.isDirectory) {
                    val data = readBounded(zis, minOf(maxSingleEntryBytes, maxTotalBytes - totalBytes))
                    totalBytes += data.size
                    if (totalBytes > maxTotalBytes) {
                        throw IOException("ZIP archive exceeds total decompressed limit ($maxTotalBytes bytes)")
                    }
                    result[safeName] = data
                }
                zis.closeEntry()
            }
        }
        return result
    }
}
