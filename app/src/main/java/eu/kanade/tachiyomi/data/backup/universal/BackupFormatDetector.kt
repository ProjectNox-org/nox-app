package eu.kanade.tachiyomi.data.backup.universal

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Classifies native `.tachibk` vs external multi-app backup containers without executing
 * untrusted code and within [BackupSecurityLimits].
 */
object BackupFormatDetector {

    private val json = Json { ignoreUnknownKeys = true }

    fun detect(context: Context, uri: Uri): FormatDetectionResult {
        val fileName = resolveFileName(context, uri)
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            BackupSecurityLimits.readBounded(stream, BackupSecurityLimits.MAX_FILE_BYTES)
        } ?: throw IllegalStateException("Não foi possível ler o arquivo selecionado")
        return detectBytes(rawBytes, fileName)
    }

    fun resolveFileName(context: Context, uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx)
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    fun detectBytes(rawBytes: ByteArray, fileName: String?): FormatDetectionResult {
        val lowerName = fileName?.lowercase().orEmpty()
        if (rawBytes.isEmpty()) {
            return FormatDetectionResult(BackupSourceFormat.UNKNOWN, DetectionConfidence.NONE, "Arquivo vazio", fileName)
        }

        val isZip = rawBytes.size >= 4 &&
            rawBytes[0] == 0x50.toByte() && rawBytes[1] == 0x4B.toByte() &&
            rawBytes[2] == 0x03.toByte() && rawBytes[3] == 0x04.toByte()

        if (isZip) {
            return detectZip(rawBytes, lowerName, fileName)
        }

        if (BinaryPlistParser.isBinaryPlist(rawBytes) || BinaryPlistParser.isXmlPlist(rawBytes)) {
            return FormatDetectionResult(BackupSourceFormat.AIDOKU, DetectionConfidence.HIGH, "Assinatura plist Aidoku (.aib)", fileName)
        }

        val isGzip = rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()
        val payload = if (isGzip) {
            runCatching { BackupSecurityLimits.gunzipBounded(rawBytes) }.getOrElse {
                return FormatDetectionResult(BackupSourceFormat.UNKNOWN, DetectionConfidence.NONE, "GZIP corrompido ou acima do limite", fileName)
            }
        } else {
            rawBytes
        }

        val firstNonWs = payload.firstOrNull { b ->
            b != ' '.code.toByte() && b != '\n'.code.toByte() && b != '\r'.code.toByte() && b != '\t'.code.toByte()
        }

        if (firstNonWs == '{'.code.toByte() || firstNonWs == '['.code.toByte()) {
            return detectJson(payload, lowerName, fileName)
        }

        if (BinaryPlistParser.isBinaryPlist(payload) || BinaryPlistParser.isXmlPlist(payload)) {
            return FormatDetectionResult(BackupSourceFormat.AIDOKU, DetectionConfidence.HIGH, "Plist comprimido Aidoku (.aib)", fileName)
        }

        if (looksLikeProtobufBackup(payload)) {
            return FormatDetectionResult(BackupSourceFormat.TACHIBK, DetectionConfidence.HIGH, "Backup Protobuf Mihon / Tachiyomi / Tadami (.tachibk)", fileName)
        }

        return FormatDetectionResult(BackupSourceFormat.UNKNOWN, DetectionConfidence.NONE, "Formato binário não reconhecido", fileName)
    }

    private fun detectZip(rawBytes: ByteArray, lowerName: String, fileName: String?): FormatDetectionResult {
        val entries = runCatching { BackupSecurityLimits.readZipEntriesBounded(rawBytes) }.getOrElse { e ->
            return FormatDetectionResult(BackupSourceFormat.UNKNOWN, DetectionConfidence.NONE, e.message ?: "ZIP inválido", fileName)
        }
        val names = entries.keys.map { it.lowercase() }

        if (lowerName.endsWith(".tmb") || names.any { it.endsWith(".tachibk") || it == "data.pb" || it == "info.json" }) {
            return FormatDetectionResult(BackupSourceFormat.TACHIMANGA, DetectionConfidence.HIGH, "Contêiner Tachimanga (.tmb)", fileName)
        }
        if (lowerName.endsWith(".pas4") || names.any { it.contains("library.json") || it.contains("source_manga") || it.startsWith("pass4") || it == "manifest.json" && names.any { n -> n.endsWith(".json") && n != "manifest.json" && n.contains("manga") } }) {
            return FormatDetectionResult(BackupSourceFormat.PAPERBACK, DetectionConfidence.HIGH, "Pacote Paperback (.pas4)", fileName)
        }
        if (names.any { it == "favourites" || it == "favourites.json" || it == "categories" || it == "categories.json" } &&
            names.any { it == "manga" || it == "manga.json" || it == "history" || it == "history.json" || it == "index" }
        ) {
            return FormatDetectionResult(BackupSourceFormat.KOTATSU, DetectionConfidence.HIGH, "Backup ZIP Kotatsu / Usagi", fileName)
        }
        if (names.any { it == "novels" || it == "novels.json" || it.startsWith("novel/") || it.contains("lnreader") || (it == "backup.json" && entries[it]?.decodeToString()?.contains("\"chapters\"") == true) }) {
            if (lowerName.contains("kotatsu")) {
                return FormatDetectionResult(BackupSourceFormat.KOTATSU, DetectionConfidence.MEDIUM, "Backup ZIP Kotatsu", fileName)
            }
            return FormatDetectionResult(BackupSourceFormat.LNREADER, DetectionConfidence.HIGH, "Backup ZIP LNReader", fileName)
        }
        if (names.any { it.endsWith(".json") }) {
            entries.entries.firstOrNull { it.key.lowercase().endsWith(".json") }?.let { (name, bytes) ->
                val sub = detectJson(bytes, lowerName, name)
                if (sub.format != BackupSourceFormat.UNKNOWN) return sub.copy(suggestedName = fileName)
            }
        }
        return FormatDetectionResult(BackupSourceFormat.UNKNOWN, DetectionConfidence.LOW, "Arquivo ZIP sem assinatura conhecida", fileName)
    }

    private fun detectJson(payload: ByteArray, lowerName: String, fileName: String?): FormatDetectionResult {
        val text = payload.decodeToString()
        val element = runCatching { json.parseToJsonElement(text) }.getOrNull()
            ?: return FormatDetectionResult(BackupSourceFormat.UNKNOWN, DetectionConfidence.NONE, "JSON inválido", fileName)

        if (element is JsonArray) {
            val first = element.firstOrNull() as? JsonObject
            if (first != null && (first.containsKey("novelId") || first.containsKey("inLibrary") || first.containsKey("pluginId"))) {
                return FormatDetectionResult(BackupSourceFormat.LNREADER, DetectionConfidence.HIGH, "Lista JSON LNReader", fileName)
            }
            if (first != null && (first.containsKey("manga") && first.containsKey("categories") || first.containsKey("pinned"))) {
                return FormatDetectionResult(BackupSourceFormat.KOTATSU, DetectionConfidence.HIGH, "Lista JSON Kotatsu / Usagi", fileName)
            }
        }

        if (element is JsonObject) {
            when {
                element.containsKey("backupManga") || element.containsKey("backupSources") ->
                    return FormatDetectionResult(BackupSourceFormat.TACHIBK, DetectionConfidence.HIGH, "JSON compatível com Tachiyomi/Mihon", fileName)
                element.containsKey("version") && (element.containsKey("manga") || element.containsKey("anime") || element.containsKey("track")) && !element.containsKey("sourceMangas") ->
                    return FormatDetectionResult(BackupSourceFormat.MANGAYOMI, DetectionConfidence.HIGH, "Backup JSON Mangayomi", fileName)
                lowerName.endsWith(".aib") || ((element.containsKey("library") || (element.containsKey("manga") && element.containsKey("chapters"))) && !element.containsKey("sourceMangas") && !element.containsKey("favourites")) ->
                    return FormatDetectionResult(BackupSourceFormat.AIDOKU, DetectionConfidence.HIGH, "JSON Aidoku (.aib)", fileName)
                element.containsKey("sourceMangas") || element.containsKey("mangaInfo") || element.containsKey("tabs") ->
                    return FormatDetectionResult(BackupSourceFormat.PAPERBACK, DetectionConfidence.HIGH, "JSON Paperback (.pas4)", fileName)
                element.containsKey("novels") || element.containsKey("novel") || lowerName.contains("lnreader") ->
                    return FormatDetectionResult(BackupSourceFormat.LNREADER, DetectionConfidence.HIGH, "JSON LNReader", fileName)
                element.containsKey("favourites") || element.containsKey("categories") && element.containsKey("history") ->
                    return FormatDetectionResult(BackupSourceFormat.KOTATSU, DetectionConfidence.HIGH, "JSON Kotatsu / Usagi", fileName)
            }
        }

        return when {
            lowerName.endsWith(".backup") -> FormatDetectionResult(BackupSourceFormat.MANGAYOMI, DetectionConfidence.MEDIUM, "Extensão .backup (Mangayomi)", fileName)
            lowerName.endsWith(".aib") -> FormatDetectionResult(BackupSourceFormat.AIDOKU, DetectionConfidence.MEDIUM, "Extensão .aib (Aidoku)", fileName)
            lowerName.endsWith(".pas4") -> FormatDetectionResult(BackupSourceFormat.PAPERBACK, DetectionConfidence.MEDIUM, "Extensão .pas4 (Paperback)", fileName)
            else -> FormatDetectionResult(BackupSourceFormat.UNKNOWN, DetectionConfidence.LOW, "JSON sem esquema conhecido", fileName)
        }
    }

    private fun looksLikeProtobufBackup(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        var pos = 0
        var knownTopFields = 0
        while (pos < minOf(bytes.size, 64)) {
            val b = bytes[pos].toInt() and 0xFF
            if (b == 0) break
            var tag = 0
            var shift = 0
            while (pos < bytes.size && shift < 32) {
                val cur = bytes[pos++].toInt() and 0xFF
                tag = tag or ((cur and 0x7F) shl shift)
                if ((cur and 0x80) == 0) break
                shift += 7
            }
            val fn = tag ushr 3
            val wt = tag and 0x7
            if (fn in setOf(1, 2, 101, 104, 105, 500, 501, 502, 503, 508, 510) && (wt == 2 || wt == 0)) {
                knownTopFields++
                if (knownTopFields >= 1) return true
            } else {
                break
            }
        }
        return false
    }
}
