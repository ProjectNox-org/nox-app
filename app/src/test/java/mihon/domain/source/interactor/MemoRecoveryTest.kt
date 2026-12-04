package mihon.domain.source.interactor

import eu.kanade.tachiyomi.data.cache.CoverCache
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.chapter.repository.ChapterRepository
import tachiyomi.domain.library.service.LibraryPreferences
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaUpdate
import tachiyomi.domain.manga.repository.MangaRepository
import tachiyomi.domain.source.service.SourceManager

class MemoRecoveryTest {

    @Test
    fun `recoverMemoFromCatalogueSearch matches restored manga without memo and retries getMangaUpdate cleanly`() = runTest {
        val expectedMemo = buildJsonObject {
            put("type", "manga")
            put("slug", "gachiakuta")
        }
        val restoredManga = Manga.create().copy(
            id = 42L,
            source = 7503746561325156612L,
            url = "gachiakuta",
            title = "Gachiakuta",
            favorite = true,
            memo = buildJsonObject {},
        )

        val remoteCandidate = SManga.create().apply {
            url = "gachiakuta"
            title = "Gachiakuta"
            memo = expectedMemo
        }

        val source = mockk<CatalogueSource>(relaxed = true) {
            every { id } returns 7503746561325156612L
            coEvery { getSearchManga(1, "Gachiakuta", any<FilterList>()) } returns MangasPage(listOf(remoteCandidate), false)
            coEvery { getMangaUpdate(match { it.memo.isEmpty() }, any(), any(), any()) } throws
                NullPointerException("Attempt to invoke virtual method 'java.lang.Class java.lang.Object.getClass()' on a null object reference")
            coEvery { getMangaUpdate(match { it.memo == expectedMemo }, any(), any(), any()) } answers {
                eu.kanade.tachiyomi.source.model.SMangaUpdate(
                    manga = remoteCandidate,
                    chapters = listOf(
                        SChapter.create().apply {
                            url = "ch-1"
                            name = "Chapter 1"
                        },
                    ),
                )
            }
        }

        val chapterRepo = mockk<ChapterRepository> {
            coEvery { getChapterByMangaId(42L) } returns emptyList<Chapter>()
        }
        val updates = mutableListOf<MangaUpdate>()
        val mangaRepo = mockk<MangaRepository> {
            coEvery { update(capture(updates)) } returns true
            coEvery { getMangaById(42L) } returns restoredManga.copy(memo = expectedMemo)
        }
        val syncChapters = mockk<eu.kanade.domain.chapter.interactor.SyncChaptersWithSource> {
            coEvery { await(any(), any(), any(), any(), any()) } returns emptyList()
        }
        val coverCache = mockk<CoverCache>(relaxed = true)
        val libraryPrefs = mockk<LibraryPreferences>(relaxed = true)
        every { libraryPrefs.updateMangaTitles.get() } returns false
        val downloadManager = mockk<DownloadManager>(relaxed = true)
        val sourceManager = mockk<SourceManager>(relaxed = true)

        val interactor = UpdateMangaFromRemote(
            sourceManager = sourceManager,
            chapterRepository = chapterRepo,
            mangaRepository = mangaRepo,
            syncChaptersWithSource = syncChapters,
            coverCache = coverCache,
            libraryPreferences = libraryPrefs,
            downloadManager = downloadManager,
        )

        val result = interactor(source = source, manga = restoredManga, fetchDetails = true, fetchChapters = true, manualFetch = true)
        assertTrue(result.isSuccess, "Expected recovery retry to succeed: ${result.exceptionOrNull()}")
        assertTrue(updates.any { it.id == 42L && it.memo == expectedMemo })
        val returned = result.getOrNull()
        assertNotNull(returned)
        assertEquals(expectedMemo, returned!!.manga.memo)
        coVerify(exactly = 1) { source.getSearchManga(1, "Gachiakuta", any()) }
    }
}
