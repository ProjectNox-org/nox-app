package eu.kanade.tachiyomi.data.backup.universal

import eu.kanade.tachiyomi.data.backup.TachibkWireDecoder
import kotlinx.serialization.protobuf.ProtoBuf

/**
 * Adapter for Tachimanga `.tmb` archives (ZIP containing a Tachiyomi/Mihon `.tachibk` / `data.pb`
 * payload alongside metadata files).
 */
class TachimangaAdapter(
    private val proto: ProtoBuf = ProtoBuf,
) : UniversalBackupAdapter {
    override val format = BackupSourceFormat.TACHIMANGA

    override fun convert(
        rawBytes: ByteArray,
        fileName: String?,
        sourceResolver: BackupSourceResolver,
    ): UniversalImportPreview {
        val entries = BackupSecurityLimits.readZipEntriesBounded(rawBytes)
        val protoEntry = entries.entries.firstOrNull { (name, _) ->
            val lower = name.lowercase()
            lower.endsWith(".tachibk") || lower == "data.pb" || lower.endsWith("/data.pb") || lower == "backup.proto.gz"
        } ?: entries.entries.firstOrNull { (_, bytes) ->
            bytes.size >= 4 && ((bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) || bytes[0].toInt() == 0x0A)
        } ?: throw IllegalArgumentException("Arquivo .tmb não contém payload .tachibk/protobuf válido")

        val data = protoEntry.value
        val isGzip = data.size >= 2 && data[0] == 0x1F.toByte() && data[1] == 0x8B.toByte()
        val payload = if (isGzip) BackupSecurityLimits.gunzipBounded(data) else data
        val backup = TachibkWireDecoder(proto).decode(payload)

        return TachibkDirectAdapter.buildPreview(
            detected = FormatDetectionResult(BackupSourceFormat.TACHIMANGA, DetectionConfidence.HIGH, "Tachimanga (.tmb)", fileName),
            effective = format,
            backup = backup,
        )
    }
}
