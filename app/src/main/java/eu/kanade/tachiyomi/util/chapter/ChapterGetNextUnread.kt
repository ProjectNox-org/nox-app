package eu.kanade.tachiyomi.util.chapter

import eu.kanade.domain.chapter.model.applyFilters
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.ui.manga.ChapterList
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Gets next unread chapter with filters and sorting applied
 */
fun List<Chapter>.getNextUnread(
    manga: Manga,
    downloadManager: DownloadManager,
    mangaById: Map<Long, Manga> = emptyMap(),
): Chapter? {
    val sourceManager: SourceManager = Injekt.get()
    val isNovelSource = sourceManager.get(manga.source) is eu.kanade.tachiyomi.source.INovelSource
    val isLocalEpub = this.any { eu.kanade.tachiyomi.ui.reader.ChapterReaderRouter.isLocalReflowableEpub(it.url) }
    if (isLocalEpub) {
        return this.sortedBy { it.chapterNumber }.find { !it.read }
    }
    if (isNovelSource) {
        return this.sortedBy { it.sourceOrder }.find { !it.read }
    }
    return applyFilters(manga, downloadManager, mangaById).let { chapters ->
        if (manga.sortDescending()) {
            chapters.findLast { !it.read }
        } else {
            chapters.find { !it.read }
        }
    }
}

/**
 * Gets next unread chapter with filters and sorting applied
 */
fun List<ChapterList.Item>.getNextUnread(manga: Manga): Chapter? {
    val sourceManager: SourceManager = Injekt.get()
    val isNovelSource = sourceManager.get(manga.source) is eu.kanade.tachiyomi.source.INovelSource
    val isLocalEpub = this.any { eu.kanade.tachiyomi.ui.reader.ChapterReaderRouter.isLocalReflowableEpub(it.chapter.url) }
    if (isLocalEpub) {
        return this.sortedBy { it.chapter.chapterNumber }.find { !it.chapter.read }?.chapter
    }
    if (isNovelSource) {
        return this.sortedBy { it.chapter.sourceOrder }.find { !it.chapter.read }?.chapter
    }
    return applyFilters(manga).let { chapters ->
        if (manga.sortDescending()) {
            chapters.findLast { !it.chapter.read }
        } else {
            chapters.find { !it.chapter.read }
        }
    }?.chapter
}
