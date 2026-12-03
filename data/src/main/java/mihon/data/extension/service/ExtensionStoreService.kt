package mihon.data.extension.service

import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import kotlinx.serialization.protobuf.ProtoBuf
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.ConcurrentHashMap
import logcat.LogPriority
import mihon.data.extension.model.BaseNetworkExtensionStore
import mihon.data.extension.model.NetworkAniyomiExtensionStore
import mihon.data.extension.model.NetworkExtensionStore
import mihon.data.extension.model.NetworkLegacyExtension
import mihon.data.extension.model.NetworkLegacyExtensionRepo
import mihon.data.extension.model.toAvailableExtensions
import mihon.domain.extension.model.ExtensionStore
import okio.BufferedSource
import okio.buffer
import okio.gzip
import tachiyomi.core.common.util.system.logcat
import kotlin.coroutines.cancellation.CancellationException

class ExtensionStoreService(
    private val network: NetworkHelper,
    private val json: Json,
    private val protoBuf: ProtoBuf,
) {
    private val novelCatalogParser = NovelCatalogParser(json, protoBuf)
    private val novelDiscordCache = ConcurrentHashMap<String, String>()

    suspend fun fetch(indexUrl: String): Result<ExtensionStore> {
        val normalizedInput = indexUrl.trim()
        val trimmed = normalizedInput.trimEnd('/')
        val pathPart = trimmed.substringBefore('?').substringBefore('#')
        val candidates = buildList {
            add(normalizedInput)
            if (!pathPart.endsWith(".json", ignoreCase = true) && !pathPart.endsWith(".pb", ignoreCase = true)) {
                add("$trimmed/index.min.json")
                add("$trimmed/anime_index.min.json")
                add("$trimmed/index.pb")
                add("$trimmed/plugins.min.json")
                add("$trimmed/repo.json")
            }
        }
        for ((i, candidate) in candidates.withIndex()) {
            val result = fetchSingle(candidate)
            if (result.isSuccess || i == candidates.lastIndex) {
                return result
            }
        }
        return Result.failure(Exception("Not found"))
    }

    private suspend fun fetchSingle(indexUrl: String): Result<ExtensionStore> = withContext(Dispatchers.IO) {
        var updatedIndexUrl: String = indexUrl
        try {
            val response = network.client.newCall(GET(updatedIndexUrl)).awaitSuccess()
            val store = response.body.source().decompressIfGzipped().use { source ->
                val networkStore = when (source.peek().readByte()) {
                    // "<..." HTML/XML response (e.g. captive portal / 404 HTML page)
                    0x3C.toByte() -> throw IllegalArgumentException(
                        "Received HTML/XML instead of a valid extension store or novel catalog",
                    )
                    // "[..."
                    0x5B.toByte() -> run {
                        val peekedSource = source.peek()
                        peekedSource.request(2048)
                        val sample = peekedSource.buffer.readUtf8(minOf(peekedSource.buffer.size, 2048L))
                        if (updatedIndexUrl.contains("plugins", ignoreCase = true) || sample.contains("\"site\"") || sample.contains(".js\"")) {
                            novelCatalogParser.parse(source.peek())
                            return@run NetworkExtensionStore(
                                name = "LNReader Plugins",
                                badgeLabel = "Novel",
                                signingKey = "NOVEL_REPO",
                                contact = NetworkExtensionStore.Contact(website = "https://github.com/lnreader/lnreader-plugins", discord = null),
                                extensionList = null,
                                extensionListUrl = updatedIndexUrl,
                            )
                        }
                        if (!indexUrl.substringBefore('?').endsWith("/index.min.json") && !indexUrl.substringBefore('?').endsWith("/anime_index.min.json")) {
                            throw IllegalArgumentException("Provided legacy store url is not valid")
                        }
                        updatedIndexUrl = indexUrl
                            .replace("/anime_index.min.json", "/repo.json")
                            .replace("/index.min.json", "/repo.json")
                        runCatching {
                            network.client.newCall(GET(updatedIndexUrl)).awaitSuccess().body.source().use {
                                json.decodeFromBufferedSource<NetworkLegacyExtensionRepo>(it)
                            }
                        }.getOrElse {
                            updatedIndexUrl = indexUrl
                            NetworkExtensionStore(
                                name = if (indexUrl.endsWith("/anime_index.min.json")) "Anime Extensions" else "Manga Extensions",
                                badgeLabel = if (indexUrl.endsWith("/anime_index.min.json")) "Anime" else "Manga",
                                signingKey = "",
                                contact = NetworkExtensionStore.Contact(website = indexUrl.substringBeforeLast("/"), discord = null),
                                extensionList = null,
                                extensionListUrl = indexUrl,
                            )
                        }
                    }
                    // "{..."
                    0x7B.toByte() -> try {
                        json.decodeFromBufferedSource<NetworkLegacyExtensionRepo>(source.peek())
                    } catch (_: IllegalArgumentException) {
                        json.decodeFromBufferedSource<NetworkExtensionStore>(source)
                    }
                    else -> decodeProtoStore(readBytesCapped(source, MAX_PROTO_STORE_BYTES), updatedIndexUrl)
                }

                if (networkStore is NetworkLegacyExtensionRepo && networkStore.indexV2 != null) {
                    return@withContext fetchSingle(networkStore.indexV2)
                }

                val baseStore = networkStore.toExtensionStore(updatedIndexUrl)
                if (baseStore.signingKey == "NOVEL_REPO" && baseStore.contact.discord == null) {
                    val discordUrl = fetchNovelCompanionDiscord(updatedIndexUrl)
                    if (discordUrl != null) {
                        baseStore.copy(contact = baseStore.contact.copy(discord = discordUrl))
                    } else {
                        baseStore
                    }
                } else {
                    baseStore
                }
            }
            Result.success(store)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) {
                "Failed to add extension store '$updatedIndexUrl'"
            }
            Result.failure(e)
        }
    }

    private suspend fun fetchNovelCompanionDiscord(indexUrl: String): String? {
        val parsed = indexUrl.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps) return null
        val path = parsed.encodedPath
        val repoBasePath = when {
            path.endsWith("/index.pb", ignoreCase = true) -> path.removeSuffix("/index.pb")
            path.endsWith("/.dist/plugins.min.json", ignoreCase = true) -> path.removeSuffix("/.dist/plugins.min.json")
            path.endsWith("/.dist/plugins.json", ignoreCase = true) -> path.removeSuffix("/.dist/plugins.json")
            path.endsWith("/plugins.min.json", ignoreCase = true) -> path.removeSuffix("/plugins.min.json")
            else -> return null
        }
        val companionUrl = parsed.newBuilder()
            .encodedPath("$repoBasePath/repo.json")
            .query(null)
            .fragment(null)
            .build()
            .toString()

        novelDiscordCache[companionUrl]?.let { return it }

        return withTimeoutOrNull(4_000L) {
            runCatching {
                val resp = network.client.newCall(GET(companionUrl)).awaitSuccess()
                val body = resp.body
                if ((body.contentLength()) > 64 * 1024L) return@runCatching null
                val raw = body.string()
                if (raw.length > 64 * 1024) return@runCatching null
                val root = json.parseToJsonElement(raw).jsonObject
                val metaDiscord = root["meta"]?.jsonObject?.get("discord")?.jsonPrimitive?.content
                val topDiscord = root["discord"]?.jsonPrimitive?.content
                val candidate = (metaDiscord ?: topDiscord)?.trim()?.takeIf { it.isNotEmpty() }
                val validated = candidate?.toHttpUrlOrNull()?.takeIf { url ->
                    url.isHttps && (url.host.equals("discord.com", true) || url.host.equals("discord.gg", true))
                }?.toString()
                validated?.also { novelDiscordCache[companionUrl] = it }
            }.getOrNull()
        }
    }

    suspend fun getExtensions(store: ExtensionStore): Result<List<Extension.Available>> = withContext(Dispatchers.IO) {
        if (NovelCatalogParser.isNovelExtensionStore(store)) {
            return@withContext Result.success(emptyList())
        }
        val hintUrl = store.extensionListUrl ?: store.indexUrl
        try {
            val extensions = if (store.extensionListUrl != null) {
                val listUrl = store.extensionListUrl!!
                val response = network.client.newCall(GET(listUrl)).awaitSuccess()
                response.body.source().decompressIfGzipped().use { source ->
                    when (source.peek().readByte()) {
                        // "[..."
                        0x5B.toByte() -> {
                            val storeBaseUrl = listUrl.substringBeforeLast("/")
                            json.decodeFromBufferedSource<List<NetworkLegacyExtension>>(source)
                                .map { it.toAvailableExtension(store, storeBaseUrl) }
                        }
                        // "{..."
                        0x7B.toByte() -> json.decodeFromBufferedSource<NetworkExtensionStore.ExtensionList>(source)
                            .toAvailableExtensions(store)
                        else -> decodeProtoExtensionList(readBytesCapped(source, MAX_PROTO_STORE_BYTES), hintUrl)
                            .toAvailableExtensions(store)
                    }
                }
            } else if (!store.isLegacy) {
                val response = network.client.newCall(GET(store.indexUrl)).awaitSuccess()
                response.body.source().decompressIfGzipped().use { source ->
                    val decoded = when (source.peek().readByte()) {
                        // "{..."
                        0x7B.toByte() -> json.decodeFromBufferedSource<NetworkExtensionStore>(source)
                        else -> decodeProtoStore(readBytesCapped(source, MAX_PROTO_STORE_BYTES), hintUrl)
                    }
                    (decoded as? NetworkExtensionStore)
                        ?.extensionList
                        ?.toAvailableExtensions(store)
                        .orEmpty()
                }
            } else {
                val storeBaseUrl = store.indexUrl.removeSuffix("/repo.json")
                val response = network.client.newCall(GET("$storeBaseUrl/index.min.json")).awaitSuccess()
                response.body.source().use { source ->
                    json.decodeFromBufferedSource<List<NetworkLegacyExtension>>(source)
                        .map { it.toAvailableExtension(store, storeBaseUrl) }
                }
            }
            Result.success(extensions)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readBytesCapped(source: BufferedSource, maxBytes: Long): ByteArray =
        Companion.readBytesCapped(source, maxBytes)

    private fun decodeProtoStore(bytes: ByteArray, hintUrl: String = ""): BaseNetworkExtensionStore {
        // Dispatch by URL/catalog hint first so Anime catalogs don't pay Novel+Mihon+Aniyomi 3x decode cost.
        if (hintUrl.contains("novel", ignoreCase = true) || hintUrl.contains("lnreader", ignoreCase = true)) {
            novelCatalogParser.tryParseNovelProtobufStore(bytes)?.let { return it.getOrThrow() }
        } else if (hintUrl.contains("anime", ignoreCase = true) || hintUrl.contains("aniyomi", ignoreCase = true)) {
            val aniyomiFirst = runCatching {
                protoBuf.decodeFromByteArray<NetworkAniyomiExtensionStore>(bytes).toNetworkExtensionStore()
            }.getOrNull()
            if (aniyomiFirst?.extensionList?.extensions?.any { it.sources.isNotEmpty() } == true) {
                return aniyomiFirst
            }
        }

        val novelResult = novelCatalogParser.tryParseNovelProtobufStore(bytes)
        if (novelResult != null) {
            return novelResult.getOrThrow()
        }

        val mihonResult = runCatching {
            protoBuf.decodeFromByteArray<NetworkExtensionStore>(bytes)
        }
        val mihonStore = mihonResult.getOrNull()
        if (mihonStore?.extensionList?.extensions?.any { it.sources.isNotEmpty() } == true) {
            return mihonStore
        }

        val aniyomiStore = runCatching {
            protoBuf.decodeFromByteArray<NetworkAniyomiExtensionStore>(bytes).toNetworkExtensionStore()
        }.getOrNull()
        val aniyomiHasSources = aniyomiStore?.extensionList?.extensions?.any { it.sources.isNotEmpty() } == true
        if (aniyomiStore != null && (aniyomiHasSources || mihonStore == null)) {
            return aniyomiStore
        }

        return mihonResult.getOrThrow()
    }

    private fun decodeProtoExtensionList(bytes: ByteArray, hintUrl: String = ""): NetworkExtensionStore.ExtensionList {
        if (hintUrl.contains("anime", ignoreCase = true) || hintUrl.contains("aniyomi", ignoreCase = true)) {
            val aniyomiFirst = runCatching {
                protoBuf.decodeFromByteArray<NetworkAniyomiExtensionStore.ExtensionList>(bytes).toNetworkExtensionList()
            }.getOrNull()
            if (aniyomiFirst?.extensions?.any { it.sources.isNotEmpty() } == true) {
                return aniyomiFirst
            }
        }
        val mihonResult = runCatching {
            protoBuf.decodeFromByteArray<NetworkExtensionStore.ExtensionList>(bytes)
        }
        val mihonList = mihonResult.getOrNull()
        if (mihonList?.extensions?.any { it.sources.isNotEmpty() } == true) {
            return mihonList
        }

        val aniyomiList = runCatching {
            protoBuf.decodeFromByteArray<NetworkAniyomiExtensionStore.ExtensionList>(bytes).toNetworkExtensionList()
        }.getOrNull()
        val aniyomiHasSources = aniyomiList?.extensions?.any { it.sources.isNotEmpty() } == true
        if (aniyomiList != null && (aniyomiHasSources || mihonList == null)) {
            return aniyomiList
        }

        return mihonResult.getOrThrow()
    }

    companion object {
        const val MAX_PROTO_STORE_BYTES = 25L * 1024L * 1024L

        fun readBytesCapped(source: BufferedSource, maxBytes: Long): ByteArray {
            val out = okio.Buffer()
            val buf = okio.Buffer()
            var total = 0L
            while (true) {
                val read = source.read(buf, 32 * 1024L)
                if (read == -1L) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(
                        "Extension catalog payload exceeds ${maxBytes / (1024 * 1024)} MB safety limit",
                    )
                }
                out.writeAll(buf)
            }
            return out.readByteArray()
        }
    }

    private fun BufferedSource.decompressIfGzipped(): BufferedSource {
        val isGzip = peek().use { peeked ->
            try {
                peeked.readShort().toInt() == 0x1f8b
            } catch (_: Exception) {
                false
            }
        }

        return if (isGzip) gzip().buffer() else this
    }
}
