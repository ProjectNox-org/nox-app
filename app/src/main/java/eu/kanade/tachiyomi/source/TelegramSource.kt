package eu.kanade.tachiyomi.source

import android.content.Context
import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.util.lang.compareToCaseInsensitiveNaturalOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import tachiyomi.domain.telegram.TelegramPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.util.zip.ZipFile

class TelegramSource(
    private val context: Context,
    private val telegramCloudManager: TelegramCloudManager = Injekt.get(),
    private val preferences: TelegramPreferences = Injekt.get(),
) : HttpSource(), UnmeteredSource {

    override val id: Long = ID
    override val name: String = "Biblioteca Telegram"
    override val lang: String = "other" // Coloca na aba "Outras" igual a Fonte Local
    override val supportsLatest: Boolean = false
    override val baseUrl: String = "http://telegram-cache"

    override val client: OkHttpClient = Injekt.get<NetworkHelper>().client.newBuilder()
        .addInterceptor { chain ->
            val url = chain.request().url.toString()
            if (url.startsWith("http://telegram-cache/")) {
                val path = url.substringAfter("http://telegram-cache/")
                // Only accept "<hex-chapter-hash>/<file>" paths that resolve inside the page cache.
                val file = resolvePageFile(path)
                val body = if (file != null && file.exists()) {
                    file.readBytes()
                } else {
                    ByteArray(0)
                }
                val mimeType = when (file?.extension?.lowercase()) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    "gif" -> "image/gif"
                    "avif" -> "image/avif"
                    else -> "image/jpeg"
                }

                Response.Builder()
                    .code(200)
                    .message("OK")
                    .protocol(Protocol.HTTP_1_1)
                    .request(chain.request())
                    .body(body.toResponseBody(mimeType.toMediaTypeOrNull()))
                    .build()
            } else {
                chain.proceed(chain.request())
            }
        }.build()

    /**
     * Maps a `telegram-cache` URL path to a cached page file, rejecting path traversal.
     */
    private fun resolvePageFile(rawPath: String): File? {
        val separator = rawPath.indexOf('/')
        if (separator <= 0) return null
        val dirSegment = rawPath.substring(0, separator)
        val encodedFileSegment = rawPath.substring(separator + 1)
        if (!PAGE_DIR_SEGMENT_REGEX.matches(dirSegment)) return null
        // OkHttp percent-encodes the URL, so decode back to the on-disk file name.
        val fileSegment = runCatching {
            java.net.URLDecoder.decode(encodedFileSegment.replace("+", "%2B"), "UTF-8")
        }.getOrNull() ?: return null
        if (fileSegment.isEmpty() || fileSegment.contains('/') || fileSegment.contains('\\') || fileSegment.contains("..")) {
            return null
        }
        val rootDir = File(context.cacheDir, "telegram_pages")
        val canonicalRoot = runCatching { rootDir.canonicalFile }.getOrNull() ?: return null
        val canonicalDir = runCatching { File(rootDir, dirSegment).canonicalFile }.getOrNull() ?: return null
        if (canonicalDir.parentFile != canonicalRoot) return null
        val candidate = runCatching { File(canonicalDir, fileSegment).canonicalFile }.getOrNull() ?: return null
        return candidate.takeIf { it.parentFile == canonicalDir }
    }

    override suspend fun getPopularManga(page: Int): MangasPage = withContext(Dispatchers.IO) {
        val index = telegramCloudManager.getCloudIndex().filterNot { it.isNovel }
        val mangas = index.map { cloudManga ->
            SManga.create().apply {
                title = cloudManga.title
                url = cloudManga.title
                description = cloudManga.description
                thumbnail_url = cloudManga.coverUrl
                status = SManga.UNKNOWN
            }
        }
        MangasPage(mangas, false)
    }

    override suspend fun getLatestUpdates(page: Int): MangasPage = getPopularManga(page)

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage = withContext(
        Dispatchers.IO,
    ) {
        val index = telegramCloudManager.getCloudIndex().filterNot { it.isNovel }
        val mangas = index.filter {
            it.title.contains(query, ignoreCase = true)
        }.map { cloudManga ->
            SManga.create().apply {
                title = cloudManga.title
                url = cloudManga.title
                description = cloudManga.description
                thumbnail_url = cloudManga.coverUrl
                status = SManga.UNKNOWN
            }
        }
        MangasPage(mangas, false)
    }

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = supervisorScope {
        val asyncManga = if (fetchDetails) async { internalGetMangaDetails(manga) } else null
        val asyncChapters = if (fetchChapters) async { internalGetChapterList(manga) } else null
        SMangaUpdate(asyncManga?.await() ?: manga, asyncChapters?.await() ?: chapters)
    }

    private suspend fun internalGetMangaDetails(manga: SManga): SManga = withContext(Dispatchers.IO) {
        val index = telegramCloudManager.getCloudIndex()
        val cloudManga = index.find { it.title == manga.url }
        if (cloudManga != null) {
            manga.apply {
                title = cloudManga.title
                description = cloudManga.description
                thumbnail_url = cloudManga.coverUrl
            }
        }
        manga
    }

    private suspend fun internalGetChapterList(manga: SManga): List<SChapter> = withContext(Dispatchers.IO) {
        val index = telegramCloudManager.getCloudIndex()
        val cloudManga = index.find { it.title == manga.url } ?: return@withContext emptyList()

        cloudManga.chapters.map { cloudChapter ->
            SChapter.create().apply {
                url = "${manga.url}||${cloudChapter.name}"
                name = cloudChapter.name
                date_upload = cloudChapter.date
                chapter_number = cloudChapter.name.replace(Regex("""[^0-9.]"""), "").toFloatOrNull() ?: -1f
            }
        }.reversed()
    }

    override suspend fun getPageList(chapter: SChapter): List<Page> = withContext(Dispatchers.IO) {
        val parts = chapter.url.split("||")
        if (parts.size != 2) return@withContext emptyList()

        val mangaTitle = parts[0]
        val chapterName = parts[1]

        val index = telegramCloudManager.getCloudIndex()
        val cloudManga = index.find { it.title == mangaTitle } ?: return@withContext emptyList()
        val cloudChapter = cloudManga.chapters.find { it.name == chapterName } ?: return@withContext emptyList()

        val chatId = preferences.chatId.get().toLongOrNull() ?: return@withContext emptyList()

        telegramCloudManager.showNotification("Biblioteca Telegram", "Baixando o capítulo da nuvem...", ongoing = true)

        val chapterHash = chapter.url.hashCode().toUInt().toString(16)
        val rootDir = File(context.cacheDir, "telegram_pages")
        val extractDir = File(rootDir, chapterHash)
        // Only this chapter's own cache folder is cleared. Deleting by lastModified would
        // race with another chapter that the reader may still be displaying.
        if (extractDir.exists()) {
            extractDir.deleteRecursively()
        }
        extractDir.mkdirs()
        pruneStalePageDirs(rootDir, keepHash = chapterHash)

        val downloadedPath = telegramCloudManager.downloadChapterFile(mangaTitle, cloudChapter, chatId)
        if (downloadedPath.isNullOrBlank()) {
            telegramCloudManager.showNotification("Biblioteca Telegram", "Falha ao puxar da nuvem.", autoDismiss = true)
            return@withContext emptyList()
        }

        val cbzFile = File(downloadedPath)
        val pages = mutableListOf<Page>()

        try {
            ZipFile(cbzFile).use { zip ->
                val entries = zip.entries().toList()
                    .filter { !it.isDirectory && !it.name.contains("__MACOSX") }
                    .sortedWith { a, b -> a.name.compareToCaseInsensitiveNaturalOrder(b.name) }

                entries.forEachIndexed { i, entry ->
                    val safeEntryName = "%04d_%s".format(i, entry.name.substringAfterLast('/'))
                    val extractedFile = File(extractDir, safeEntryName)
                    zip.getInputStream(entry).use { input ->
                        extractedFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    val pageUri = "http://telegram-cache/$chapterHash/${extractedFile.name}"
                    pages.add(Page(i, "", pageUri))
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            telegramCloudManager.releaseDownloadedFile(downloadedPath, cloudChapter.fileId)
            telegramCloudManager.showNotification("Biblioteca Telegram", "Capítulo carregado!", autoDismiss = true)
        }

        pages
    }

    /**
     * Removes page folders that have not been touched for a while, but never the
     * folder of the chapter currently being opened.
     */
    private fun pruneStalePageDirs(rootDir: File, keepHash: String) {
        val cutoff = System.currentTimeMillis() - PAGE_CACHE_TTL_MS
        rootDir.listFiles()
            ?.filter { it.isDirectory && it.name != keepHash && it.lastModified() < cutoff }
            ?.forEach { it.deleteRecursively() }
    }

    override fun imageRequest(page: Page): Request {
        return Request.Builder().url(page.imageUrl!!).build()
    }

    override fun getFilterList(): FilterList = FilterList()

    companion object {
        const val ID = 9876543210L

        private val PAGE_DIR_SEGMENT_REGEX = Regex("^[0-9a-f]{1,16}$")
        private const val PAGE_CACHE_TTL_MS = 24 * 60 * 60 * 1000L
    }
}
