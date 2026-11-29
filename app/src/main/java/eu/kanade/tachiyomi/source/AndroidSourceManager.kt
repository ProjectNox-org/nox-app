package eu.kanade.tachiyomi.source

import android.content.Context
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.repository.StubSourceRepository
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.LocalAnimeSource
import tachiyomi.source.local.LocalSource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.injectLazy
import java.util.concurrent.ConcurrentHashMap

class AndroidSourceManager(
    private val context: Context,
    private val extensionManager: ExtensionManager,
    private val sourceRepository: StubSourceRepository,
) : SourceManager {

    private val novelExtensionManager: eu.kanade.tachiyomi.extension.novel.NovelExtensionManager by injectLazy()

    private val _isInitialized = MutableStateFlow(false)
    override val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val downloadManager: DownloadManager by injectLazy()
    private val sourcePreferences: SourcePreferences by injectLazy()

    private val scope = CoroutineScope(Job() + Dispatchers.IO)

    private val sourcesMapFlow = MutableStateFlow(ConcurrentHashMap<Long, Source>())

    private val stubSourcesMap = ConcurrentHashMap<Long, StubSource>()

    override val sources: Flow<List<Source>> = sourcesMapFlow.map { it.values.toList() }

    init {
        scope.launch {
            kotlinx.coroutines.flow.combine(
                extensionManager.installedExtensionsFlow,
                novelExtensionManager.installedExtensions,
            ) { mangaExtensions, novelExtensions ->
                val mutableMap = ConcurrentHashMap<Long, Source>(
                    mapOf(
                        LocalSource.ID to LocalSource(
                            context,
                            Injekt.get(),
                            Injekt.get(),
                        ),
                        LocalAnimeSource.ID to LocalAnimeSource(
                            context,
                            Injekt.get(),
                            Injekt.get(),
                        ),
                    ),
                )
                // The Telegram source pulls in a large optional native library. Never let a
                // failure here abort source discovery (it used to leave the library empty and
                // make merged entries look like they had disappeared).
                runCatching {
                    mutableMap[eu.kanade.tachiyomi.source.TelegramSource.ID] =
                        eu.kanade.tachiyomi.source.TelegramSource(context)
                }.onFailure {
                    logcat(LogPriority.ERROR, it) { "Failed to register the Telegram source" }
                }
                mangaExtensions.forEach { extension ->
                    extension.sources.forEach {
                        try {
                            mutableMap[it.id] = it
                            registerStubSource(StubSource.from(it))
                        } catch (e: Throwable) {
                            logcat(LogPriority.ERROR, e) { "Failed to register source ${it.name}" }
                        }
                    }
                }
                novelExtensions.forEach { extension ->
                    extension.sources.forEach {
                        try {
                            mutableMap[it.id] = it
                            registerStubSource(StubSource.from(it))
                        } catch (e: Throwable) {
                            logcat(LogPriority.ERROR, e) { "Failed to register novel source ${it.name}" }
                        }
                    }
                }
                mutableMap
            }.collectLatest { mutableMap ->
                sourcesMapFlow.value = mutableMap
                _isInitialized.value = true
            }
        }

        scope.launch {
            kotlinx.coroutines.flow.combine(
                sourcesMapFlow,
                sourcePreferences.solverrDisabledSources.changes(),
            ) { sources, disabled ->
                sources.values
                    .filter { it.id.toString() in disabled }
                    .mapNotNull { (it as? HttpSource)?.baseUrl?.toHttpUrlOrNull()?.host }
                    .toSet()
            }.collectLatest { hosts ->
                eu.kanade.tachiyomi.network.SolverrHostRegistry.disabledHosts = hosts
            }
        }

        scope.launch {
            sourceRepository.subscribeAll()
                .collectLatest { sources ->
                    val incoming = sources.associateBy { it.id }
                    stubSourcesMap.keys.retainAll(incoming.keys)
                    stubSourcesMap.putAll(incoming)
                }
        }
    }

    override fun get(sourceKey: Long): Source? {
        return sourcesMapFlow.value[sourceKey]
    }

    override fun getOrStub(sourceKey: Long): Source {
        return sourcesMapFlow.value[sourceKey] ?: stubSourcesMap.getOrPut(sourceKey) {
            runBlocking { createStubSource(sourceKey) }
        }
    }

    override fun getAll() = sourcesMapFlow.value.values.toList()

    override fun getOnlineSources() = sourcesMapFlow.value.values.filter {
        it.id != LocalSource.ID &&
            it.id != LocalAnimeSource.ID &&
            it.id != eu.kanade.tachiyomi.source.TelegramSource.ID
    }

    override fun getStubSources(): List<StubSource> {
        val onlineSourceIds = getOnlineSources().map { it.id }
        return stubSourcesMap.values.filterNot { it.id in onlineSourceIds }
    }

    private fun registerStubSource(source: StubSource) {
        scope.launch {
            try {
                val dbSource = sourceRepository.getStubSource(source.id)
                if (dbSource == source) return@launch
                sourceRepository.upsertStubSource(source.id, source.lang, source.name)
                if (dbSource != null) {
                    downloadManager.renameSource(dbSource, source)
                }
            } catch (e: Throwable) {
                logcat(LogPriority.ERROR, e) { "Failed to register stub source ${source.id}" }
            }
        }
    }

    private suspend fun createStubSource(id: Long): StubSource {
        sourceRepository.getStubSource(id)?.let {
            return it
        }
        extensionManager.getSourceData(id)?.let {
            registerStubSource(it)
            return it
        }
        return StubSource(id = id, lang = "", name = "")
    }
}
