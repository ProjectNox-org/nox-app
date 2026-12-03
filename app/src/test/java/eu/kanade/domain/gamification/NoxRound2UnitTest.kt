package eu.kanade.domain.gamification

import eu.kanade.tachiyomi.data.telegram.TelegramExtensionManager
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NoxRound2UnitTest {

    @Test
    fun `tadami xp curve matches 100 times level to 1_5`() {
        assertEquals(100, NoxGamificationManager.xpForLevel(1))
        assertEquals(282, NoxGamificationManager.xpForLevel(2))
        assertEquals(519, NoxGamificationManager.xpForLevel(3))
        assertEquals(1, NoxGamificationManager.levelFromTotalXp(0))
        assertEquals(1, NoxGamificationManager.levelFromTotalXp(281))
        assertEquals(2, NoxGamificationManager.levelFromTotalXp(282))
        assertEquals(3, NoxGamificationManager.levelFromTotalXp(282 + 519))
    }

    @Test
    fun `achievements cover manga anime novel general and secret`() {
        val cats = NoxGamificationManager.ACHIEVEMENTS.map { it.category }.toSet()
        assertTrue(AchievementCategory.MANGA in cats)
        assertTrue(AchievementCategory.ANIME in cats)
        assertTrue(AchievementCategory.NOVEL in cats)
        assertTrue(AchievementCategory.GENERAL in cats)
        assertTrue(AchievementCategory.SECRET in cats)
    }

    @Test
    fun `telegram link normalizer accepts public and invite links only`() {
        assertEquals("https://t.me/nox_channel", TelegramExtensionManager.normalizeTelegramLink("@nox_channel"))
        assertEquals("https://t.me/nox_channel", TelegramExtensionManager.normalizeTelegramLink("t.me/nox_channel?start=1"))
        assertEquals("https://t.me/+AbCdEf123", TelegramExtensionManager.normalizeTelegramLink("https://t.me/+AbCdEf123"))
        assertNull(TelegramExtensionManager.normalizeTelegramLink("https://evil.example/nox_channel"))
        assertNull(TelegramExtensionManager.normalizeTelegramLink("   "))
    }

    @Test
    fun `telegram supported documents detect cbz zip pdf epub`() {
        assertTrue(TelegramExtensionManager.isSupportedDocument("Cap 01.CBZ", ""))
        assertTrue(TelegramExtensionManager.isSupportedDocument("Vol 01.epub", "application/epub+zip"))
        assertTrue(TelegramExtensionManager.isSupportedDocument("Book.pdf", "application/pdf"))
        assertFalse(TelegramExtensionManager.isSupportedDocument("malware.apk", "application/vnd.android.package-archive"))
    }
}
