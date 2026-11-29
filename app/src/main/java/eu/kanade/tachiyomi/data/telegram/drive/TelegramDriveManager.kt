package eu.kanade.tachiyomi.data.telegram.drive

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import java.io.File

/**
 * Turns the configured Telegram chat into a file drive for Nox backups and exports.
 *
 * Uploads and downloads run in an application-scoped coroutine so navigating away from the
 * settings screen does not abort a transfer; the progress is published through [transfers].
 */
class TelegramDriveManager(
    private val context: Context,
    private val cloud: TelegramCloudManager,
    private val repository: TelegramDriveRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client = TelegramDriveClient(
        clientProvider = { cloud.sharedClient },
        chatIdProvider = { cloud.configuredChatId },
    )

    private val _transfers = MutableStateFlow<Map<String, TelegramDriveTransfer>>(emptyMap())
    val transfers: StateFlow<Map<String, TelegramDriveTransfer>> = _transfers.asStateFlow()

    val isConfigured: Boolean
        get() = client.isConfigured()

    /** Cached index, used to render the screen before the chat history is re-read. */
    suspend fun cachedFiles(): List<TelegramDriveFile> = repository.all()

    /** Re-reads the chat history and refreshes the local index. */
    suspend fun refresh(): List<TelegramDriveFile> {
        val remote = client.list()
        remote.forEach { file ->
            val existing = repository.byName(file.chatId, file.name)
            repository.upsert(file.copy(id = existing?.id ?: 0L))
        }
        // Files deleted from another client disappear from the chat history too.
        val remoteNames = remote.mapTo(HashSet()) { it.chatId to it.name }
        repository.all()
            .filterNot { (it.chatId to it.name) in remoteNames }
            .forEach { repository.delete(it.id) }
        return repository.all()
    }

    /** Uploads a document picked through SAF. Returns when the transfer is queued. */
    fun upload(uri: Uri, displayName: String? = null) {
        val name = displayName ?: resolveName(uri)
        transfer(name) { report ->
            val temp = File(context.cacheDir, "drive_upload_${System.currentTimeMillis()}_$name")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Não foi possível ler o arquivo selecionado")

                report(0f, 0L)
                val uploaded = client.upload(temp, name, onProgress = { progress -> report(progress, temp.length()) })
                val existing = repository.byName(uploaded.chatId, uploaded.name)
                repository.upsert(uploaded.copy(id = existing?.id ?: 0L))
            } finally {
                temp.delete()
            }
        }
    }

    /** Downloads a drive file into the destination picked through SAF. */
    fun download(file: TelegramDriveFile, target: Uri) {
        transfer(file.name) { report ->
            val temp = File(context.cacheDir, "drive_download_${file.messageId}_${file.name}")
            try {
                client.download(file, temp, onProgress = { progress -> report(progress, file.size) })
                context.contentResolver.openOutputStream(target)?.use { output ->
                    temp.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Não foi possível escrever o arquivo de destino")
            } finally {
                temp.delete()
            }
        }
    }

    fun delete(files: List<TelegramDriveFile>) {
        if (files.isEmpty()) return
        files.forEach { file ->
            transfer(file.name) {
                client.delete(listOf(file))
                repository.delete(file.id)
            }
        }
    }

    private fun resolveName(uri: Uri): String {
        val query = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        query?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    val value = cursor.getString(index)
                    if (!value.isNullOrBlank()) return value
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "arquivo.nox"
    }

    private fun transfer(name: String, block: suspend ((Float, Long) -> Unit) -> Unit) {
        scope.launch {
            _transfers.update { it + (name to TelegramDriveTransfer(name, 0f, 0L)) }
            try {
                block { progress, bytes ->
                    _transfers.update {
                        it + (name to TelegramDriveTransfer(name, progress.coerceIn(0f, 1f), bytes))
                    }
                }
                _transfers.update { it - name }
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Falha na transferência do Telegram Drive: $name" }
                _transfers.update {
                    it + (name to TelegramDriveTransfer(name, 0f, 0L, failed = true, message = e.message))
                }
            }
        }
    }
}
