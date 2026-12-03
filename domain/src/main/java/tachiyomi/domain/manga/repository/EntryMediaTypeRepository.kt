package tachiyomi.domain.manga.repository

import tachiyomi.domain.merge.model.ContentType

/** Persists the media type of an entry so routing survives an uninstalled source. */
interface EntryMediaTypeRepository {
    suspend fun get(mangaId: Long): ContentType?
    suspend fun all(): Map<Long, ContentType>
    suspend fun set(mangaId: Long, contentType: ContentType)
    suspend fun setAll(entries: Map<Long, ContentType>)
    suspend fun delete(mangaId: Long)
}
