package tachiyomi.domain.storage.service

import android.content.Context
import androidx.core.net.toUri
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.util.storage.DiskUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import logcat.LogPriority
import tachiyomi.core.common.storage.FolderProvider
import tachiyomi.core.common.util.system.logcat

class StorageManager(
    private val context: Context,
    private val storagePreferences: StoragePreferences,
    private val folderProvider: FolderProvider,
) {

    private val scope = CoroutineScope(Dispatchers.IO)

    private val _storageState = MutableStateFlow(StorageState.OK)

    /**
     * Typed state of the configured storage root. [StorageState.PERMISSION_LOST] means the SAF
     * grant was revoked (or the root isn't writable anymore) and writes must not be attempted.
     */
    val storageState: StateFlow<StorageState> = _storageState.asStateFlow()

    private var baseDir: UniFile? = resolveBaseDir()
    private val migrationLock = Any()
    @Volatile
    private var migratedUri: String? = null

    private val _changes: Channel<Unit> = Channel(Channel.UNLIMITED)
    val changes = _changes.receiveAsFlow()
        .shareIn(scope, SharingStarted.Lazily, 1)

    init {
        storagePreferences.baseStorageDirectory.changes()
            .distinctUntilChanged()
            .onEach { uri ->
                val isInitial = migratedUri == null
                baseDir = getBaseDir(uri)
                baseDir?.let { parent ->
                    setupDirectories(parent, uri)
                }
                if (!isInitial) {
                    _changes.send(Unit)
                }
            }
            .launchIn(scope)
    }

    /**
     * Resolves the configured root, repairing the historical default when it cannot be written.
     *
     * Builds before 0.2.12 defaulted to a directory under the shared storage root, which Android
     * refuses to create without all-files access; downloads then failed with "directory not
     * found". Only a `file://` root is repaired, so a SAF folder or a temporarily missing SD card
     * is never overwritten.
     */
    private fun resolveBaseDir(): UniFile? {
        val configured = storagePreferences.baseStorageDirectory.get()
        getBaseDir(configured)?.let {
            logcat(LogPriority.INFO) { "Storage root ready: $configured" }
            return it
        }

        // A configured filesystem root that Android refuses to create, or a SAF tree whose
        // persisted grant was revoked, can never work again: both are migrated once. A SAF root
        // that still holds its grant is left alone, so an unmounted SD card is not rewritten.
        val revocable = configured.startsWith("file://") ||
            (configured.startsWith("content://") && !hasPersistedWriteAccess(configured))
        if (!revocable) return null

        val fallback = folderProvider.appSpecificPath()
        if (fallback == configured) return null

        logcat(LogPriority.WARN) { "Storage root $configured is unusable; switching to $fallback" }
        storagePreferences.baseStorageDirectory.set(fallback)
        return getBaseDir(fallback)
    }

    private companion object {
        const val WRITE_PROBE_FILE = ".nox_write_probe"
    }

    private fun setupDirectories(parent: UniFile, uri: String) {
        parent.createDirectory(AUTOMATIC_BACKUPS_PATH)
        parent.createDirectory(LOCAL_SOURCE_PATH)
        parent.createDirectory(LOCAL_ANIMESOURCE_PATH)
        // TachiyomiAT
        parent.createDirectory(TRANSLATION_PATH)
        parent.createDirectory(DOWNLOADS_PATH).also {
            DiskUtil.createNoMediaFile(it, context)
        }
        parent.createDirectory(ANIME_DOWNLOADS_PATH).also {
            DiskUtil.createNoMediaFile(it, context)
        }
        parent.createDirectory(NOVEL_DOWNLOADS_PATH).also {
            DiskUtil.createNoMediaFile(it, context)
        }
        ensureMpvDirectoriesMigrated(parent, uri)
    }

    private fun ensureMpvDirectoriesMigrated(
        parent: UniFile? = baseDir,
        uri: String? = parent?.uri?.toString(),
    ): UniFile? {
        val root = parent ?: return null
        synchronized(migrationLock) {
            val mpvDir = root.createDirectory(MPV_PATH)?.also {
                DiskUtil.createNoMediaFile(it, context)
            } ?: return null

            if (uri != null && migratedUri == uri) {
                return mpvDir
            }

            val subDirs = listOf(SCRIPTS_PATH, SCRIPTS_OPTS_PATH, SHADERS_PATH, FONTS_PATH)
            for (dirName in subDirs) {
                val targetDir = mpvDir.createDirectory(dirName)
                val legacyDir = root.findFile(dirName)?.takeIf { it.isDirectory } ?: continue
                if (targetDir != null) {
                    legacyDir.listFiles()?.forEach { legacyFile ->
                        if (legacyFile.isFile) {
                            val fileName = legacyFile.name ?: return@forEach
                            if (targetDir.findFile(fileName) == null) {
                                runCatching {
                                    targetDir.createFile(fileName)?.let { outFile ->
                                        legacyFile.openInputStream().use { input ->
                                            outFile.openOutputStream().use { output ->
                                                input.copyTo(output)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        runCatching { legacyFile.delete() }
                    }
                }
                runCatching { legacyDir.delete() }
            }

            if (uri != null) {
                migratedUri = uri
            }
            return mpvDir
        }
    }

    private fun getBaseDir(uri: String): UniFile? {
        if (uri.isBlank()) {
            _storageState.value = StorageState.NOT_AVAILABLE
            return null
        }

        val dir = UniFile.fromUri(context, uri.toUri())
        if (dir == null || !dir.exists()) {
            _storageState.value = StorageState.NOT_AVAILABLE
            return null
        }

        // A revoked (or never persisted) SAF grant still passes exists(), and every later write
        // then fails silently, so surface it as a typed state instead of handing out a broken root.
        if (!hasPersistedWriteAccess(uri)) {
            logcat(LogPriority.WARN) { "Storage permission lost for $uri" }
            _storageState.value = StorageState.PERMISSION_LOST
            return null
        }

        // A legacy root created by an older install can still exist and report writable while
        // MediaProvider refuses every new entry, which is exactly what breaks downloads. Probe an
        // actual directory creation instead of trusting canWrite().
        if (!canCreateEntry(dir)) {
            logcat(LogPriority.WARN) { "Storage root $uri is not writable" }
            _storageState.value = StorageState.PERMISSION_LOST
            return null
        }

        _storageState.value = StorageState.OK
        return dir
    }

    /**
     * Creates a real file, because Android 17 lets an app create directories under an unwritable
     * top-level folder and then refuses every file inside it (EPERM from MediaProvider).
     */
    private fun canCreateEntry(dir: UniFile): Boolean = runCatching {
        val probe = dir.createFile(WRITE_PROBE_FILE) ?: return@runCatching false
        val written = runCatching {
            probe.openOutputStream().use { it.write(1) }
        }.isSuccess
        logcat(LogPriority.DEBUG) { "Storage write probe on ${dir.uri}: $written" }
        probe.delete()
        written
    }.getOrDefault(false)

    /**
     * Returns true if the persisted read/write grant of a `content://` storage root is still there.
     * Plain filesystem paths don't need a grant.
     */
    private fun hasPersistedWriteAccess(uri: String): Boolean {
        if (!uri.startsWith("content://")) return true

        return runCatching {
            val target = uri.toUri()
            context.contentResolver.persistedUriPermissions.any { permission ->
                permission.isReadPermission &&
                    permission.isWritePermission &&
                    (permission.uri == target ||
                        permission.uri.toString().trimEnd('/') == uri.trimEnd('/'))
            }
        }.getOrDefault(false)
    }

    fun getAutomaticBackupsDirectory(): UniFile? {
        return baseDir?.createDirectory(AUTOMATIC_BACKUPS_PATH)
    }

    fun getDownloadsDirectory(): UniFile? {
        return baseDir?.createDirectory(DOWNLOADS_PATH)
    }

    fun getAnimeDownloadsDirectory(): UniFile? {
        return baseDir?.createDirectory(ANIME_DOWNLOADS_PATH)?.also {
            DiskUtil.createNoMediaFile(it, context)
        }
    }

    fun getNovelDownloadsDirectory(): UniFile? {
        return baseDir?.createDirectory(NOVEL_DOWNLOADS_PATH)?.also {
            DiskUtil.createNoMediaFile(it, context)
        }
    }

    fun getLocalSourceDirectory(): UniFile? {
        return baseDir?.createDirectory(LOCAL_SOURCE_PATH)
    }

    fun getLocalAnimeSourceDirectory(): UniFile? {
        return baseDir?.createDirectory(LOCAL_ANIMESOURCE_PATH)
    }

    // TachiyomiAT
    fun getTranslationsDirectory(): UniFile? {
        return baseDir?.createDirectory(TRANSLATION_PATH)
    }

    fun getMpvDirectory(): UniFile? {
        return ensureMpvDirectoriesMigrated()
    }

    fun getScriptsDirectory(): UniFile? {
        return getMpvDirectory()?.createDirectory(SCRIPTS_PATH)
    }

    fun getScriptOptsDirectory(): UniFile? {
        return getMpvDirectory()?.createDirectory(SCRIPTS_OPTS_PATH)
    }

    fun getShadersDirectory(): UniFile? {
        return getMpvDirectory()?.createDirectory(SHADERS_PATH)
    }

    fun getFontsDirectory(): UniFile? {
        return getMpvDirectory()?.createDirectory(FONTS_PATH)
    }
}

private const val AUTOMATIC_BACKUPS_PATH = "autobackup"
private const val DOWNLOADS_PATH = "downloads"
private const val ANIME_DOWNLOADS_PATH = "animes"
private const val NOVEL_DOWNLOADS_PATH = "novels"
private const val LOCAL_SOURCE_PATH = "local"
private const val LOCAL_ANIMESOURCE_PATH = "localanime"

// TachiyomiAT
private const val TRANSLATION_PATH = "translations"

private const val MPV_PATH = "mpv"
private const val SCRIPTS_PATH = "scripts"
private const val SCRIPTS_OPTS_PATH = "script-opts"
private const val SHADERS_PATH = "shaders"
private const val FONTS_PATH = "fonts"

/**
 * State of the configured storage root, exposed so the app can tell a missing folder apart from a
 * revoked SAF grant instead of silently failing on every write.
 */
enum class StorageState {
    OK,

    /** The persisted read/write grant is gone or the root is not writable anymore. */
    PERMISSION_LOST,

    /** No usable storage directory is configured (empty preference or missing folder). */
    NOT_AVAILABLE,
}
