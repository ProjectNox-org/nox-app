package tachiyomi.data.manga

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import tachiyomi.data.Database
import tachiyomi.domain.manga.repository.EntryMediaTypeRepository
import tachiyomi.domain.merge.model.ContentType

class EntryMediaTypeRepositoryImpl(
    private val database: Database,
) : EntryMediaTypeRepository {

    private val queries = database.entry_media_typeQueries

    override suspend fun get(mangaId: Long): ContentType? =
        queries.get(mangaId).awaitAsOneOrNull()?.let(ContentType::fromId)

    override suspend fun all(): Map<Long, ContentType> =
        queries.all { id, type -> id to ContentType.fromId(type) }.awaitAsList().toMap()

    override suspend fun set(mangaId: Long, contentType: ContentType) {
        queries.upsert(mangaId, contentType.id)
    }

    override suspend fun setAll(entries: Map<Long, ContentType>) {
        database.transaction {
            entries.forEach { (id, type) -> queries.upsert(id, type.id) }
        }
    }

    override suspend fun delete(mangaId: Long) {
        queries.delete(mangaId)
    }
}
