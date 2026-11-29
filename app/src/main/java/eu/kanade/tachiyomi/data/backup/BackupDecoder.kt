package eu.kanade.tachiyomi.data.backup

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.data.backup.models.Backup
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import okio.buffer
import okio.gzip
import okio.source
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException

class BackupDecoder(
    private val context: Context,
    private val parser: ProtoBuf = Injekt.get(),
) {
    /**
     * Decode a potentially-gzipped backup.
     */
    fun decode(uri: Uri): Backup {
        return context.contentResolver.openInputStream(uri)!!.use { inputStream ->
            val source = inputStream.source().buffer()

            val peeked = source.peek().apply {
                require(2)
            }
            val id1id2 = peeked.readShort()
            val isGzip = id1id2.toInt() == 0x1f8b
            val bytes = (if (isGzip) source.gzip().buffer() else source)
                .use { it.readByteArray() }
            val jsonLike = bytes.isNotEmpty() &&
                (bytes[0] == '{'.code.toByte() || bytes[0] == '['.code.toByte())

            // JSON backups (Mihon/Aniyomi forks and older Nox exports) use the same model shape.
            if (jsonLike) {
                runCatching {
                    json.decodeFromString(Backup.serializer(), bytes.decodeToString())
                }.onSuccess { return@use it }
            }

            try {
                parser.decodeFromByteArray(Backup.serializer(), bytes)
            } catch (_: SerializationException) {
                if (jsonLike) {
                    throw IOException(context.stringResource(MR.strings.invalid_backup_file_json))
                }
                throw IOException(context.stringResource(MR.strings.invalid_backup_file_unknown))
            }
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    companion object {
        private const val MAGIC_JSON_SIGNATURE1 = 0x7b7d // `{}`
        private const val MAGIC_JSON_SIGNATURE2 = 0x7b22 // `{"`
        private const val MAGIC_JSON_SIGNATURE3 = 0x7b0a // `{\n`
    }
}
