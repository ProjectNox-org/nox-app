package eu.kanade.tachiyomi.data.backup.universal

import eu.kanade.tachiyomi.data.backup.TachibkWireDecoder
import eu.kanade.tachiyomi.data.backup.models.Backup
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import tachiyomi.domain.merge.model.ContentType

class TachibkDirectAdapter(
    private val proto: ProtoBuf = ProtoBuf,
) : UniversalBackupAdapter {
    override val format = BackupSourceFormat.TACHIBK

    private val json = Json { ignoreUnknownKeys = true }

    override fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview {
        val isGzip = rawBytes.size >= 2 && rawBytes[0] == 0x1F.toByte() && rawBytes[1] == 0x8B.toByte()
        val payload = if (isGzip) BackupSecurityLimits.gunzipBounded(rawBytes) else rawBytes
        val firstNonWs = payload.firstOrNull {
            it != ' '.code.toByte() && it != '\n'.code.toByte() && it != '\r'.code.toByte() && it != '\t'.code.toByte()
        }
        val backup = if (firstNonWs == '{'.code.toByte()) {
            json.decodeFromString(Backup.serializer(), payload.decodeToString())
        } else {
            TachibkWireDecoder(proto).decode(payload)
        }
        return buildPreview(
            detected = FormatDetectionResult(BackupSourceFormat.TACHIBK, DetectionConfidence.HIGH, "Nativo .tachibk", fileName),
            effective = format,
            backup = backup,
        )
    }

    companion object {
        fun buildPreview(
            detected: FormatDetectionResult,
            effective: BackupSourceFormat,
            backup: Backup,
            warnings: List<String> = emptyList(),
        ): UniversalImportPreview {
            val typeByKey = backup.backupEntryMediaTypes.associate { (it.source to it.url) to it.contentType }
            var animeCount = 0
            var novelCount = 0
            var mangaCount = 0
            var chapterSum = 0
            for (m in backup.backupManga) {
                chapterSum += m.chapters.size
                when (typeByKey[m.source to m.url]) {
                    ContentType.ANIME.id -> animeCount++
                    ContentType.NOVEL.id -> novelCount++
                    else -> mangaCount++
                }
            }
            return UniversalImportPreview(
                detectedFormat = detected,
                effectiveFormat = effective,
                backup = backup,
                mangaCount = mangaCount,
                animeCount = animeCount,
                novelCount = novelCount,
                chaptersOrEpisodesCount = chapterSum,
                categoriesCount = backup.backupCategories.size,
                warnings = warnings,
            )
        }
    }
}
