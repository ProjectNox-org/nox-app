package eu.kanade.tachiyomi.data.backup.universal

import android.content.Context
import android.net.Uri
import kotlinx.serialization.protobuf.ProtoBuf
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class UniversalBackupConverter(
    private val registry: BackupFormatRegistry = BackupFormatRegistry(ProtoBuf),
    private val sourceResolver: BackupSourceResolver = BackupSourceResolver(
        runCatching { Injekt.get<SourceManager>() }.getOrNull(),
    ),
) {
    fun convertUri(
        context: Context,
        uri: Uri,
        overrideFormat: BackupSourceFormat? = null,
    ): UniversalImportPreview {
        val fileName = BackupFormatDetector.resolveFileName(context, uri)
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
            BackupSecurityLimits.readBounded(stream, BackupSecurityLimits.MAX_FILE_BYTES)
        } ?: throw IllegalStateException("Não foi possível abrir o arquivo selecionado")
        return convertBytes(rawBytes, fileName, overrideFormat)
    }

    fun convertBytes(
        rawBytes: ByteArray,
        fileName: String? = null,
        overrideFormat: BackupSourceFormat? = null,
    ): UniversalImportPreview {
        val detected = BackupFormatDetector.detectBytes(rawBytes, fileName)
        val targetFormat = overrideFormat?.takeIf { it != BackupSourceFormat.UNKNOWN } ?: detected.format
        val adapter = registry.getAdapter(targetFormat)
            ?: throw IllegalArgumentException("Formato de backup não suportado ou arquivo inválido (${detected.reason})")
        return adapter.convert(rawBytes, fileName, sourceResolver).copy(
            detectedFormat = detected,
            effectiveFormat = targetFormat,
        )
    }
}
