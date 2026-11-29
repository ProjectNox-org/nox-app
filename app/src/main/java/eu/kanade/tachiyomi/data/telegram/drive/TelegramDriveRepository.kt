package eu.kanade.tachiyomi.data.telegram.drive

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import tachiyomi.data.Database

/**
 * Local index of the files uploaded to the Telegram drive.
 *
 * The chat history is the source of truth; this table only caches what was already synchronized so
 * the screen opens instantly and offline.
 */
class TelegramDriveRepository(
    private val database: Database,
) {

    private val queries = database.telegram_drive_fileQueries

    suspend fun all(): List<TelegramDriveFile> =
        queries.getAll(::mapRow).awaitAsList()

    suspend fun byChat(chatId: Long): List<TelegramDriveFile> =
        queries.getByChatId(chatId, ::mapRow).awaitAsList()

    suspend fun byId(id: Long): TelegramDriveFile? =
        queries.getById(id, ::mapRow).awaitAsOneOrNull()

    suspend fun byName(chatId: Long, name: String): TelegramDriveFile? =
        queries.getByChatAndName(chatId, name, ::mapRow).awaitAsOneOrNull()

    suspend fun upsert(file: TelegramDriveFile) {
        queries.upsert(
            id = file.id.takeIf { it > 0 },
            chatId = file.chatId,
            messageId = file.messageId,
            fileId = file.fileId.toLong(),
            name = file.name,
            size = file.size,
            mimeType = file.mimeType,
            remoteUniqueId = file.remoteId,
            totalParts = 1,
            state = file.state.ordinal.toLong(),
            createdAt = file.updatedAt,
            updatedAt = file.updatedAt,
        )
    }

    suspend fun delete(id: Long) {
        queries.deleteById(id)
    }

    suspend fun deleteByMessage(chatId: Long, name: String) {
        queries.deleteByChatAndName(chatId, name)
    }

    private fun mapRow(
        id: Long,
        chatId: Long,
        messageId: Long,
        fileId: Long,
        name: String,
        size: Long,
        mimeType: String?,
        remoteUniqueId: String?,
        totalParts: Long,
        state: Long,
        createdAt: Long,
        updatedAt: Long,
    ): TelegramDriveFile = TelegramDriveFile(
        id = id,
        chatId = chatId,
        messageId = messageId,
        fileId = fileId.toInt(),
        name = name,
        size = size,
        mimeType = mimeType,
        remoteId = remoteUniqueId.orEmpty(),
        state = TelegramDriveFile.State.entries.getOrElse(state.toInt()) { TelegramDriveFile.State.READY },
        updatedAt = updatedAt,
    )
}
