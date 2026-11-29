package eu.kanade.tachiyomi.data.sync.service

import eu.kanade.domain.sync.SyncPreferences
import eu.kanade.tachiyomi.data.GlobalProgressBus
import eu.kanade.tachiyomi.data.backup.models.Backup
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.protobuf.ProtoBuf
import logcat.LogPriority
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * WebDAV backend (Nextcloud, ownCloud, Synology, ...). The remote file is the plain protobuf
 * `Backup`, the same payload the local backup uses, so a file can be inspected/restored manually.
 * ETags guard against two devices writing at once; a precondition failure asks the user to retry.
 */
class WebDavSyncService(
    syncPreferences: SyncPreferences,
    private val client: OkHttpClient = Injekt.get<NetworkHelper>().client,
    private val protoBuf: ProtoBuf = Injekt.get(),
) : SyncService(syncPreferences) {

    private val baseUrl = syncPreferences.webDavUrl().get().trim().trimEnd('/')
    private val folder = syncPreferences.webDavFolder().get().trim().trim('/')
    private val username = syncPreferences.webDavUsername().get().trim()
    private val password = syncPreferences.webDavPassword().get()

    private val authorization: String = Credentials.basic(username, password)

    private val fileUrl: String
        get() = if (folder.isEmpty()) "$baseUrl/$FILE_NAME" else "$baseUrl/$folder/$FILE_NAME"

    override suspend fun doSync(local: Backup): Backup? = withIOContext {
        if (!validateSettings()) return@withIOContext null
        GlobalProgressBus.start("Sincronizando biblioteca")
        try {
            ensureFolder()

            val lastEtag = syncPreferences.lastSyncEtag().get()
            val remote = pull(lastEtag)
            if (remote == null && lastEtag.isNotEmpty()) {
                // Not modified since the last sync.
                return@withIOContext local
            }

            val merged = if (remote == null) local else mergeSyncData(local, remote)
            if (remote == null || merged != local) {
                push(merged, lastEtag)
            }
            merged
        } finally {
            GlobalProgressBus.finish()
        }
    }

    private fun validateSettings(): Boolean {
        val parsed = baseUrl.toHttpUrlOrNull()
        if (parsed == null || (parsed.scheme != "https" && parsed.scheme != "http")) {
            logcat(LogPriority.ERROR) { "Invalid WebDAV URL" }
            return false
        }
        if (username.isBlank() || password.isBlank()) {
            logcat(LogPriority.ERROR) { "WebDAV credentials are empty" }
            return false
        }
        return true
    }

    private fun ensureFolder() {
        if (folder.isEmpty()) return
        var current = baseUrl
        folder.split('/').filter { it.isNotBlank() }.forEach { part ->
            current = "$current/$part"
            val response = client.newCall(
                Request.Builder().url(current).method("MKCOL", null).header("Authorization", authorization).build(),
            ).execute()
            response.close()
            // 405/409 mean the collection already exists.
        }
    }

    private fun pull(lastEtag: String): Backup? {
        val builder = Request.Builder()
            .url(fileUrl)
            .header("Authorization", authorization)
        if (lastEtag.isNotEmpty()) builder.header("If-None-Match", lastEtag)

        client.newCall(builder.build()).execute().use { response ->
            return when {
                response.code == 304 -> null
                response.code == 404 -> null
                response.isSuccessful -> {
                    val etag = response.header("ETag")?.trim('"').orEmpty()
                    if (etag.isNotEmpty()) syncPreferences.lastSyncEtag().set(etag)
                    runCatching {
                        protoBuf.decodeFromByteArray(Backup.serializer(), response.body.bytes())
                    }.onFailure {
                        logcat(LogPriority.ERROR, it) { "Remote sync file is not a valid backup" }
                    }.getOrNull()
                }
                else -> throw IllegalStateException("WebDAV download failed: HTTP ${response.code}")
            }
        }
    }

    private fun push(backup: Backup, etag: String) {
        val body = protoBuf.encodeToByteArray(Backup.serializer(), backup)
            .toRequestBody("application/octet-stream".toMediaType())
        val builder = Request.Builder()
            .url(fileUrl)
            .put(body)
            .header("Authorization", authorization)
        if (etag.isNotEmpty()) builder.header("If-Match", etag)

        client.newCall(builder.build()).execute().use { response ->
            if (response.code == 412) {
                throw IllegalStateException("Sync conflict: another device updated the remote backup. Try again.")
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("WebDAV upload failed: HTTP ${response.code}")
            }
            response.header("ETag")?.trim('"')?.takeIf { it.isNotEmpty() }?.let {
                syncPreferences.lastSyncEtag().set(it)
            }
        }
    }

    private companion object {
        const val FILE_NAME = "nox_sync.proto"
    }
}
