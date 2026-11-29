package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

/**
 * Media type (manga/novel/anime) of a library entry, keyed by source + url so it can be restored
 * before the source is installed.
 */
@Serializable
data class BackupEntryMediaType(
    @ProtoNumber(1) var source: Long,
    @ProtoNumber(2) var url: String,
    @ProtoNumber(3) var contentType: Long = 0,
)
