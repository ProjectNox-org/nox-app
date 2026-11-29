package eu.kanade.tachiyomi.extension.novel

import android.app.Application
import eu.kanade.tachiyomi.extension.novel.model.NovelExtension
import eu.kanade.tachiyomi.extension.novel.model.NovelPlugin
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import logcat.LogPriority
import mihon.domain.extension.repository.ExtensionStoreRepository
import okio.buffer
import okio.sink
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.util.concurrent.CancellationException

class NovelExtensionManager(
    private val app: Application = Injekt.get(),
    private val network: NetworkHelper = Injekt.get(),
    private val extensionStoreRepository: ExtensionStoreRepository = Injekt.get(),
    private val json: Json = Injekt.get(),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pluginsDir = File(app.filesDir, "novel_plugins").apply { mkdirs() }

    private val _installedExtensions = MutableStateFlow<List<NovelExtension.Installed>>(emptyList())
    val installedExtensions: StateFlow<List<NovelExtension.Installed>> = _installedExtensions.asStateFlow()

    private val _availableExtensions = MutableStateFlow<List<NovelExtension.Available>>(emptyList())
    val availableExtensions: StateFlow<List<NovelExtension.Available>> = _availableExtensions.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var availablePluginsMap: Map<String, NovelPlugin> = emptyMap()

    init {
        // Load the installed plugins only; the catalogue refresh is triggered when the Novels
        // screen opens, so startup does not wait on a network round-trip.
        scope.launch { loadInstalledExtensions() }
    }

    fun loadInstalledExtensions() {
        val installed = mutableListOf<NovelExtension.Installed>()
        pluginsDir.listFiles { file -> file.extension == "js" }?.forEach { file ->
            val id = file.nameWithoutExtension
            val metaFile = File(pluginsDir, "$id.json")
            val plugin = if (metaFile.exists()) {
                try {
                    json.decodeFromString<NovelPlugin>(metaFile.readText())
                } catch (e: Exception) {
                    NovelPlugin(id, name = id, url = "", lang = "")
                }
            } else {
                NovelPlugin(id, name = id, url = "", lang = "")
            }
            installed.add(
                NovelExtension.Installed(
                    plugin = plugin,
                    localPath = file.absolutePath,
                    sources = listOf(NovelSourceWrapper(plugin, file.absolutePath)),
                ),
            )
        }
        _installedExtensions.value = installed
    }

    fun getSourceIconUrl(sourceId: Long, sourceName: String? = null): String? {
        val installed = _installedExtensions.value.firstOrNull { ext ->
            ext.sources.any { it.id == sourceId } ||
                (sourceName != null && ext.plugin.name.equals(sourceName, ignoreCase = true))
        }
        val icon = installed?.plugin?.iconUrl
        if (!icon.isNullOrBlank()) return icon
        val availByPluginId = _availableExtensions.value.firstOrNull {
            it.plugin.id == installed?.plugin?.id
        }?.plugin?.iconUrl
        if (!availByPluginId.isNullOrBlank()) return availByPluginId
        if (sourceName != null) {
            val availByName = _availableExtensions.value.firstOrNull {
                it.plugin.name.equals(sourceName, ignoreCase = true)
            }?.plugin?.iconUrl
            if (!availByName.isNullOrBlank()) return availByName
        }
        return null
    }

    private fun isNewerVersion(available: String, installed: String): Boolean {
        val aParts = available.split(".").mapNotNull { it.toIntOrNull() }
        val iParts = installed.split(".").mapNotNull { it.toIntOrNull() }
        val maxLen = maxOf(aParts.size, iParts.size)
        for (i in 0 until maxLen) {
            val a = aParts.getOrElse(i) { 0 }
            val b = iParts.getOrElse(i) { 0 }
            if (a > b) return true
            if (a < b) return false
        }
        return false
    }

    fun refreshAvailablePlugins() {
        scope.launch {
            _isRefreshing.value = true
            try {
                val stores = extensionStoreRepository.getAll().filter {
                    it.signingKey == "NOVEL_REPO" || it.badgeLabel.equals("Novel", ignoreCase = true) ||
                        it.indexUrl.contains("plugins", ignoreCase = true)
                }
                val allPlugins = mutableListOf<NovelPlugin>()
                for (store in stores) {
                    try {
                        val response = network.client.newCall(GET(store.indexUrl)).awaitSuccess()
                        val content = response.body.string()
                        val plugins = json.decodeFromString<List<NovelPlugin>>(content)
                        allPlugins.addAll(plugins)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        logcat(LogPriority.ERROR, e) { "Failed to load novel plugins from ${store.indexUrl}" }
                    }
                }

                val availableMap = allPlugins.associateBy { it.id }
                availablePluginsMap = availableMap
                val updatedInstalled = _installedExtensions.value.map { inst ->
                    val avail = availableMap[inst.plugin.id]
                    val hasUpdate = if (avail != null && avail.version.isNotBlank() &&
                        inst.plugin.version.isNotBlank()
                    ) {
                        isNewerVersion(avail.version, inst.plugin.version)
                    } else {
                        false
                    }
                    inst.copy(hasUpdate = hasUpdate)
                }
                _installedExtensions.value = updatedInstalled

                val installedIds = updatedInstalled.map { it.plugin.id }.toSet()
                _availableExtensions.value = allPlugins
                    .filterNot { installedIds.contains(it.id) }
                    .map { NovelExtension.Available(it) }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private fun resolveSafePluginFile(pluginId: String, ext: String): File {
        val safeId = pluginId.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        require(safeId.isNotEmpty() && safeId != "." && safeId != "..") { "Invalid plugin id: $pluginId" }
        val file = File(pluginsDir, "$safeId.$ext")
        val baseCanonical = pluginsDir.canonicalPath + File.separator
        require(file.canonicalPath.startsWith(baseCanonical)) { "Path traversal blocked for plugin id: $pluginId" }
        return file
    }

    fun installPlugin(plugin: NovelPlugin, onComplete: (Boolean) -> Unit) {
        val pluginToInstall = availablePluginsMap[plugin.id] ?: plugin
        scope.launch {
            try {
                val targetFile = resolveSafePluginFile(pluginToInstall.id, "js")
                val metaFile = resolveSafePluginFile(pluginToInstall.id, "json")
                val response = network.client.newCall(GET(pluginToInstall.url)).awaitSuccess()
                targetFile.sink().buffer().use { sink ->
                    sink.writeAll(response.body.source())
                }
                metaFile.writeText(json.encodeToString(pluginToInstall))
                loadInstalledExtensions()
                refreshAvailablePlugins()
                onComplete(true)
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to install novel plugin ${plugin.name}" }
                onComplete(false)
            }
        }
    }

    fun uninstallPlugin(pluginId: String) {
        val targetFile = runCatching { resolveSafePluginFile(pluginId, "js") }.getOrNull() ?: return
        if (targetFile.exists()) {
            targetFile.delete()
        }
        val metaFile = runCatching { resolveSafePluginFile(pluginId, "json") }.getOrNull() ?: return
        if (metaFile.exists()) {
            metaFile.delete()
        }
        loadInstalledExtensions()
        refreshAvailablePlugins()
    }
}
