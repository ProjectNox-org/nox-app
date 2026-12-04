package eu.kanade.tachiyomi.data.backup.universal

import eu.kanade.tachiyomi.data.backup.models.Backup

enum class BackupSourceFormat(
    val id: String,
    val displayName: String,
    val extensions: List<String>,
) {
    TACHIBK("tachibk", "Tachiyomi / Mihon / Forks (.tachibk)", listOf("tachibk", "proto.gz", "pb")),
    TACHIMANGA("tachimanga", "Tachimanga (.tmb)", listOf("tmb")),
    AIDOKU("aidoku", "Aidoku (.aib)", listOf("aib")),
    PAPERBACK("paperback", "Paperback (.pas4)", listOf("pas4")),
    MANGAYOMI("mangayomi", "Mangayomi (.backup)", listOf("backup")),
    KOTATSU("kotatsu", "Kotatsu / Usagi (.zip / JSON)", listOf("zip", "bk", "json")),
    LNREADER("lnreader", "LNReader (.zip / JSON)", listOf("zip", "json")),
    UNKNOWN("unknown", "Desconhecido", emptyList()),
}

enum class DetectionConfidence {
    HIGH,
    MEDIUM,
    LOW,
    NONE,
}

data class FormatDetectionResult(
    val format: BackupSourceFormat,
    val confidence: DetectionConfidence,
    val reason: String,
    val suggestedName: String? = null,
)

data class UniversalImportPreview(
    val detectedFormat: FormatDetectionResult,
    val effectiveFormat: BackupSourceFormat,
    val backup: Backup,
    val mangaCount: Int,
    val animeCount: Int,
    val novelCount: Int,
    val chaptersOrEpisodesCount: Int,
    val categoriesCount: Int,
    val warnings: List<String> = emptyList(),
)

data class UniversalRestoreSummary(
    val restoredEntries: Int,
    val categoriesCount: Int,
    val errorsCount: Int,
    val durationMs: Long,
    val logFilePath: String?,
)

interface UniversalBackupAdapter {
    val format: BackupSourceFormat

    fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview
}
