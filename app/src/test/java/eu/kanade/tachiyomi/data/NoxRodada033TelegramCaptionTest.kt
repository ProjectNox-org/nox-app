package eu.kanade.tachiyomi.data

import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NoxRodada033TelegramCaptionTest {

    @Test
    fun `upload captions are clean without any yomotsu or brand hashtags across manga and novels`() {
        val caption = TelegramCloudManager.buildUploadCaption(
            mangaTitle = "  Yaergnacht da Lua Negra  ",
            chapterName = "  Vol. 8 — Cap. 69 ",
        )
        assertEquals(
            "📖 Obra: Yaergnacht da Lua Negra\n📄 Capítulo: Vol. 8 — Cap. 69",
            caption,
        )
        assertFalse(caption.contains("#Yomotsu", ignoreCase = true))
        assertFalse(caption.contains("#YomotsuNovel", ignoreCase = true))
        assertFalse(caption.contains("#YomotsuIndex", ignoreCase = true))
        assertFalse(caption.contains("#Nox", ignoreCase = true))
        assertFalse(caption.contains("#ProjectNox", ignoreCase = true))
    }

    @Test
    fun `legacy yomotsu hashtags remain compatible for remote recovery and indexing`() {
        // Legacy tagged novel & index snapshots
        assertTrue(TelegramCloudManager.isLegacyOrCurrentNovelMessage("#YomotsuNovel\n📖 Obra: Teste", "Cap 1.cbz"))
        assertTrue(TelegramCloudManager.isIndexSnapshotMessage("#YomotsuIndex", "backup.json"))

        // Hashtag-free new uploads identified by extension or index filename
        assertTrue(TelegramCloudManager.isLegacyOrCurrentNovelMessage("📖 Obra: Teste\n📄 Capítulo: Cap 1", "Novel - Cap 1.txt"))
        assertTrue(TelegramCloudManager.isLegacyOrCurrentNovelMessage("📖 Obra: Teste\n📄 Capítulo: Cap 1", "Novel - Cap 1.epub"))
        assertFalse(TelegramCloudManager.isLegacyOrCurrentNovelMessage("📖 Obra: Teste\n📄 Capítulo: Cap 1", "Manga - Cap 1.cbz"))
        assertTrue(TelegramCloudManager.isIndexSnapshotMessage("", "telegram_cloud_index.json"))
    }
}
