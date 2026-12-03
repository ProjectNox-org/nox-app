package tachiyomi.source.local.io

import com.hippo.unifile.UniFile
import tachiyomi.core.common.storage.extension
import tachiyomi.domain.storage.service.StorageManager

class LocalSourceFileSystem(
    private val storageManager: StorageManager,
) {

    fun getBaseDirectory(): UniFile? {
        return storageManager.getLocalSourceDirectory()
    }

    fun getFilesInBaseDirectory(): List<UniFile> {
        return getBaseDirectory()?.listFiles().orEmpty().toList()
    }

    fun getMangaDirectory(name: String): UniFile? {
        return getBaseDirectory()
            ?.findFile(name)
            ?.takeIf { it.isDirectory }
    }

    fun getFilesInMangaDirectory(name: String): List<UniFile> {
        return getMangaDirectory(name)?.listFiles().orEmpty().toList()
    }

    /**
     * Returns chapter entries inside [name], descending into nested subdirectories (e.g. `Volume 01/Ch 01.cbz`)
     * when a subdirectory contains archives/PDFs/EPUBs or further folders rather than loose page images.
     * Each entry is paired with its relative path inside the manga directory.
     */
    fun getChapterEntriesInMangaDirectory(name: String, maxDepth: Int = 3): List<Pair<String, UniFile>> {
        val root = getMangaDirectory(name) ?: return emptyList()
        val results = mutableListOf<Pair<String, UniFile>>()

        fun walk(dir: UniFile, prefix: String, depth: Int) {
            val children = dir.listFiles().orEmpty()
                .filterNot { it.name.orEmpty().startsWith('.') }
            for (child in children) {
                val childName = child.name.orEmpty()
                if (childName.isBlank()) continue
                val relPath = if (prefix.isEmpty()) childName else "$prefix/$childName"
                if (child.isDirectory) {
                    val subFiles = child.listFiles().orEmpty()
                        .filterNot { it.name.orEmpty().startsWith('.') }
                    val hasNestedContainers = depth < maxDepth && subFiles.any { sub ->
                        sub.isDirectory ||
                            Archive.isSupported(sub) ||
                            sub.extension.equals("pdf", true) ||
                            sub.extension.equals("epub", true)
                    }
                    if (hasNestedContainers) {
                        walk(child, relPath, depth + 1)
                    } else {
                        results.add(relPath to child)
                    }
                } else {
                    results.add(relPath to child)
                }
            }
        }

        walk(root, "", 1)
        return results
    }

    fun resolveRelativeFile(relativePath: String): UniFile? {
        var current = getBaseDirectory() ?: return null
        val segments = relativePath.split('/').filter { it.isNotEmpty() }
        if (segments.isEmpty()) return null
        for (segment in segments) {
            current = current.findFile(segment) ?: return null
        }
        return current
    }
}
