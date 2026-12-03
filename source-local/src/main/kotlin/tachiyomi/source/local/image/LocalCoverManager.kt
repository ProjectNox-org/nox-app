package tachiyomi.source.local.image

import android.content.Context
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.util.storage.DiskUtil
import tachiyomi.core.common.storage.nameWithoutExtension
import tachiyomi.core.common.util.system.ImageUtil
import tachiyomi.source.local.io.LocalSourceFileSystem
import java.io.InputStream

private const val DEFAULT_COVER_NAME = "cover.jpg"

class LocalCoverManager(
    private val context: Context,
    private val fileSystem: LocalSourceFileSystem,
) {

    fun buildCoversIndex(baseFiles: List<UniFile>): Map<String, UniFile> {
        val coversDir = baseFiles.firstOrNull { it.isDirectory && it.name == ".covers" } ?: return emptyMap()
        val result = HashMap<String, UniFile>()
        for (file in coversDir.listFiles().orEmpty()) {
            if (!file.isFile) continue
            val key = file.nameWithoutExtension?.lowercase() ?: continue
            if (key !in result && ImageUtil.isImage(file.name) { file.openInputStream() }) {
                result[key] = file
            }
        }
        return result
    }

    fun findInEntry(entry: UniFile, coversIndex: Map<String, UniFile>? = null): UniFile? {
        val entryName = entry.name.orEmpty()
        if (entry.isDirectory) {
            val inMangaDir = entry.listFiles().orEmpty()
                .filter { it.isFile && it.nameWithoutExtension.equals("cover", ignoreCase = true) }
                .firstOrNull { ImageUtil.isImage(it.name) { it.openInputStream() } }
            if (inMangaDir != null) return inMangaDir
        }
        if (coversIndex != null) {
            return coversIndex[safeCoverKey(entryName).lowercase()]
        }
        val coversDir = fileSystem.getBaseDirectory()?.findFile(".covers") ?: return null
        val safeKey = safeCoverKey(entryName)
        return coversDir.listFiles().orEmpty()
            .filter { it.isFile && it.nameWithoutExtension.equals(safeKey, ignoreCase = true) }
            .firstOrNull { ImageUtil.isImage(it.name) { it.openInputStream() } }
    }

    fun find(mangaUrl: String): UniFile? {
        val inMangaDir = fileSystem.getFilesInMangaDirectory(mangaUrl)
            // Get all file whose names start with "cover"
            .filter { it.isFile && it.nameWithoutExtension.equals("cover", ignoreCase = true) }
            // Get the first actual image
            .firstOrNull { ImageUtil.isImage(it.name) { it.openInputStream() } }
        if (inMangaDir != null) return inMangaDir

        val coversDir = fileSystem.getBaseDirectory()?.findFile(".covers") ?: return null
        val safeKey = safeCoverKey(mangaUrl)
        return coversDir.listFiles().orEmpty()
            .filter { it.isFile && it.nameWithoutExtension.equals(safeKey, ignoreCase = true) }
            .firstOrNull { ImageUtil.isImage(it.name) { it.openInputStream() } }
    }

    fun update(
        manga: SManga,
        inputStream: InputStream,
    ): UniFile? {
        val mangaDirectory = fileSystem.getMangaDirectory(manga.url)
        val isStandaloneFile = mangaDirectory == null
        val targetDirectory = mangaDirectory
            ?: fileSystem.getBaseDirectory()?.let { base ->
                base.findFile(".covers") ?: base.createDirectory(".covers")
            }
        if (targetDirectory == null) {
            inputStream.close()
            return null
        }

        val buffered = inputStream.buffered()
        val ext = ImageUtil.findImageType(buffered)?.extension ?: "jpg"
        find(manga.url)?.delete()
        val targetName = if (isStandaloneFile) {
            "${safeCoverKey(manga.url)}.$ext"
        } else {
            "cover.$ext"
        }
        val targetFile = targetDirectory.createFile(targetName)
            ?: targetDirectory.createFile(if (isStandaloneFile) "${safeCoverKey(manga.url)}.jpg" else DEFAULT_COVER_NAME)!!

        buffered.use { input ->
            targetFile.openOutputStream().use { output ->
                input.copyTo(output)
            }
        }

        DiskUtil.createNoMediaFile(targetDirectory, context)

        manga.thumbnail_url = targetFile.uri.toString()
        return targetFile
    }

    private fun safeCoverKey(mangaUrl: String): String {
        return mangaUrl.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    }
}
