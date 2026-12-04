package eu.kanade.tachiyomi.data.backup.universal

import kotlinx.serialization.protobuf.ProtoBuf

class BackupFormatRegistry(
    proto: ProtoBuf = ProtoBuf,
) {
    private val adapters: Map<BackupSourceFormat, UniversalBackupAdapter> = listOf(
        TachibkDirectAdapter(proto),
        TachimangaAdapter(proto),
        AidokuAdapter(),
        PaperbackAdapter(),
        MangayomiAdapter(),
        KotatsuAdapter(),
        LNReaderAdapter(),
    ).associateBy { it.format }

    fun getAdapter(format: BackupSourceFormat): UniversalBackupAdapter? = adapters[format]

    fun supportedFormats(): List<BackupSourceFormat> = listOf(
        BackupSourceFormat.TACHIMANGA,
        BackupSourceFormat.AIDOKU,
        BackupSourceFormat.PAPERBACK,
        BackupSourceFormat.MANGAYOMI,
        BackupSourceFormat.KOTATSU,
        BackupSourceFormat.LNREADER,
        BackupSourceFormat.TACHIBK,
    )
}
