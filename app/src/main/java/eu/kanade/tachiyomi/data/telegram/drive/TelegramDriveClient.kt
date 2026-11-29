package eu.kanade.tachiyomi.data.telegram.drive

import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import logcat.LogPriority
import org.drinkless.tdlib.TdApi
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Thin TDLib layer for the Telegram drive.
 *
 * Files are ordinary Telegram documents in the configured chat; the caption [TelegramDriveFile.CAPTION_TAG]
 * marks them as drive files so they never mix with cloud chapters. TDLib already persists uploads
 * and downloads, so this layer only asks for the operation and waits for the local state to settle.
 */
class TelegramDriveClient(
    private val clientProvider: () -> org.drinkless.tdlib.Client?,
    private val chatIdProvider: () -> Long,
) {

    val chatId: Long get() = chatIdProvider()

    fun isConfigured(): Boolean = clientProvider() != null && chatIdProvider() != 0L

    private fun client(): org.drinkless.tdlib.Client =
        clientProvider() ?: throw IOException("Telegram não está conectado")

    suspend fun upload(
        file: File,
        name: String,
        onProgress: (Float) -> Unit = {},
        timeoutMs: Long = UPLOAD_TIMEOUT_MS,
    ): TelegramDriveFile {
        if (!file.exists() || file.length() <= 0L) throw IOException("Arquivo vazio ou inexistente")
        if (file.length() > TelegramDriveFile.MAX_OBJECT_BYTES) {
            throw IOException("Arquivo acima do limite de 2 GB do Telegram")
        }

        val targetChat = chatIdProvider()
        if (targetChat == 0L) throw IOException("Chat do Telegram não configurado")

        val caption = TdApi.FormattedText(
            "${TelegramDriveFile.CAPTION_TAG}\n$name",
            emptyArray(),
        )
        val document = TdApi.InputMessageDocument(
            TdApi.InputFileLocal(file.absolutePath),
            null,
            false,
            caption,
        )
        val request = TdApi.SendMessage(targetChat, null, null, null, null, document)
        val message = send(request) as? TdApi.Message
            ?: throw IOException("Telegram não confirmou o envio de $name")

        val documentFile = (message.content as? TdApi.MessageDocument)?.document
            ?: throw IOException("Telegram não aceitou $name como documento")
        val fileId = documentFile.document.id
        val totalSize = documentFile.document.size.toLong().takeIf { it > 0 } ?: file.length()

        awaitTrue(timeoutMs) {
            val current = send(TdApi.GetFile(fileId)) as? TdApi.File ?: return@awaitTrue false
            onProgress(
                if (totalSize > 0) {
                    (current.remote.uploadedSize.toFloat() / totalSize).coerceIn(0f, 1f)
                } else {
                    0f
                },
            )
            current.remote.isUploadingCompleted
        } ?: logcat(LogPriority.WARN) { "Upload de $name não confirmou conclusão no prazo" }

        return TelegramDriveFile(
            id = 0,
            chatId = targetChat,
            messageId = message.id,
            fileId = fileId,
            name = name,
            size = totalSize,
            mimeType = documentFile.mimeType,
            remoteId = documentFile.document.remote.id,
            state = TelegramDriveFile.State.READY,
            updatedAt = System.currentTimeMillis(),
        )
    }

    suspend fun list(
        pageSize: Int = 100,
        maxPages: Int = 50,
    ): List<TelegramDriveFile> {
        val targetChat = chatIdProvider()
        if (targetChat == 0L) return emptyList()

        val files = mutableListOf<TelegramDriveFile>()
        var fromMessageId = 0L
        var pages = 0
        while (pages < maxPages) {
            val page = send(TdApi.GetChatHistory(targetChat, fromMessageId, 0, pageSize, false)) as? TdApi.Messages
                ?: break
            val messages = page.messages
            if (messages.isEmpty()) break

            messages.filter(::isDriveMessage).forEach { message ->
                toDriveFile(targetChat, message)?.let(files::add)
            }

            fromMessageId = messages.last().id
            pages++
            if (messages.size < pageSize) break
        }
        return files
    }

    suspend fun download(
        file: TelegramDriveFile,
        destination: File,
        onProgress: (Float) -> Unit = {},
        timeoutMs: Long = DOWNLOAD_TIMEOUT_MS,
    ): File {
        val fileId = file.fileId
        if (fileId == 0) throw IOException("Arquivo sem identificador no Telegram")

        val ready = awaitTrue(timeoutMs) {
            val current = send(TdApi.GetFile(fileId)) as? TdApi.File ?: return@awaitTrue false
            val local = current.local
            if (!local.isDownloadingCompleted) {
                send(TdApi.DownloadFile(fileId, PRIORITY, 0, 0, false))
            }
            if (current.size > 0) {
                onProgress((local.downloadedSize.toFloat() / current.size).coerceIn(0f, 1f))
            }
            local.isDownloadingCompleted && local.path.isNotBlank()
        } ?: throw IOException("Download de ${file.name} expirou")

        val downloaded = send(TdApi.GetFile(fileId)) as? TdApi.File
            ?: throw IOException("Arquivo não encontrado no Telegram")
        val source = File(downloaded.local.path)
        if (!source.exists()) throw IOException("Arquivo baixado não existe no cache")

        destination.parentFile?.mkdirs()
        source.copyTo(destination, overwrite = true)
        return destination
    }

    suspend fun delete(files: List<TelegramDriveFile>) {
        if (files.isEmpty()) return
        val targetChat = files.first().chatId
        send(TdApi.DeleteMessages(targetChat, files.map { it.messageId }.toLongArray(), true))
    }

    private fun isDriveMessage(message: TdApi.Message): Boolean {
        val document = message.content as? TdApi.MessageDocument ?: return false
        return document.caption.text.contains(TelegramDriveFile.CAPTION_TAG, ignoreCase = true)
    }

    private fun toDriveFile(chatId: Long, message: TdApi.Message): TelegramDriveFile? {
        val document = (message.content as? TdApi.MessageDocument)?.document ?: return null
        return TelegramDriveFile(
            id = 0,
            chatId = chatId,
            messageId = message.id,
            fileId = document.document.id,
            name = document.fileName.ifBlank { "arquivo-${message.id}" },
            size = document.document.size.toLong(),
            mimeType = document.mimeType,
            remoteId = document.document.remote.id,
            state = TelegramDriveFile.State.READY,
            updatedAt = message.date.toLong() * 1000L,
        )
    }

    private suspend fun send(request: TdApi.Function<*>): TdApi.Object =
        suspendCancellableCoroutine { continuation ->
            val client = clientProvider()
            if (client == null) {
                continuation.resumeWithException(IOException("Telegram não está conectado"))
                return@suspendCancellableCoroutine
            }
            client.send(request) { result ->
                if (result is TdApi.Error) {
                    continuation.resumeWithException(IOException("Telegram: ${result.message}"))
                } else {
                    continuation.resume(result)
                }
            }
        }

    private suspend fun awaitTrue(timeoutMs: Long, check: suspend () -> Boolean): Boolean? =
        withTimeoutOrNull(timeoutMs) {
            while (!check()) {
                delay(POLL_INTERVAL_MS)
            }
            true
        }

    private companion object {
        const val POLL_INTERVAL_MS = 1_000L
        const val UPLOAD_TIMEOUT_MS = 30 * 60 * 1_000L
        const val DOWNLOAD_TIMEOUT_MS = 30 * 60 * 1_000L
        const val PRIORITY = 32
    }
}
