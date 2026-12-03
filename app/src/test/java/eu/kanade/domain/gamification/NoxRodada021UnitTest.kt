package eu.kanade.domain.gamification

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import eu.kanade.domain.ui.model.AppBackgroundCategory
import eu.kanade.domain.ui.model.AppBackgroundStyle
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.presentation.theme.applyAccentOverride
import eu.kanade.presentation.theme.parseAccentHex
import eu.kanade.tachiyomi.data.telegram.TelegramExtensionManager
import eu.kanade.tachiyomi.data.telegram.TelegramReference
import eu.kanade.tachiyomi.ui.browse.feed.FeedViewModel
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class NoxRodada021UnitTest {

    @Test
    fun `feed rows distinguish same sourceName across languages and ids`() {
        val enRow = FeedViewModel.Row(sourceId = 101L, sourceName = "Manga Ball", sourceLang = "en", entries = emptyList())
        val ptRow = FeedViewModel.Row(sourceId = 102L, sourceName = "Manga Ball", sourceLang = "pt-BR", entries = emptyList())
        val dupKeySet = listOf(enRow, ptRow).map { it.rowKey }.toSet()
        assertEquals(2, dupKeySet.size)
        assertNotEquals(enRow.rowKey, ptRow.rowKey)

        val h1 = FeedViewModel.Row(sourceId = 201L, sourceName = "3Hentai", sourceLang = "en", entries = emptyList())
        val h2 = FeedViewModel.Row(sourceId = 202L, sourceName = "3Hentai", sourceLang = "all", entries = emptyList())
        assertEquals(2, setOf(h1.rowKey, h2.rowKey).size)
    }

    @Test
    fun `telegram link parser handles post ids private channels and invites without picking postId as title`() {
        val postRef = TelegramExtensionManager.parseTelegramReference("https://t.me/leitoressuperiores/45694")
        assertTrue(postRef is TelegramReference.PublicChannel)
        val pub = postRef as TelegramReference.PublicChannel
        assertEquals("leitoressuperiores", pub.username)
        assertEquals(45694L, pub.messageId)
        assertEquals("https://t.me/leitoressuperiores", pub.canonicalChannelUrl)
        assertEquals("@leitoressuperiores", pub.displayLabel())
        assertFalse(pub.displayLabel().contains("45694"))

        val topicRef = TelegramExtensionManager.parseTelegramReference("https://t.me/some_channel/12/9876?single")
        assertTrue(topicRef is TelegramReference.PublicChannel)
        val topicPub = topicRef as TelegramReference.PublicChannel
        assertEquals("some_channel", topicPub.username)
        assertEquals(12L, topicPub.topicId)
        assertEquals(9876L, topicPub.messageId)

        val privRef = TelegramExtensionManager.parseTelegramReference("https://t.me/c/1987654321/42")
        assertTrue(privRef is TelegramReference.PrivateInternal)
        val priv = privRef as TelegramReference.PrivateInternal
        assertEquals(1987654321L, priv.internalChannelId)
        assertEquals(-1001987654321L, priv.tdChatId)
        assertEquals(42L, priv.messageId)
        assertFalse(priv.displayLabel().contains("42"))

        val invRef = TelegramExtensionManager.parseTelegramReference("https://t.me/joinchat/AAAAAEb12345")
        assertTrue(invRef is TelegramReference.InviteLink)
        assertEquals("https://t.me/+AAAAAEb12345", invRef!!.canonicalChannelUrl)

        assertNull(TelegramExtensionManager.parseTelegramReference("https://t.me/45694"))
        assertNull(TelegramExtensionManager.parseTelegramReference("https://nottelegram.com/chan"))
    }

    @Test
    fun `telegram series extractor separates series name and chapter number`() {
        val parsed = TelegramExtensionManager.extractSeriesAndChapter("Solo Leveling Cap 201 [Scan].cbz")
        assertEquals(201f, parsed.chapterNumber)
        assertTrue(parsed.seriesTitle.contains("Solo Leveling", ignoreCase = true))

        val decimal = TelegramExtensionManager.extractSeriesAndChapter("Vagabond Ch. 12.5.pdf")
        assertEquals(12.5f, decimal.chapterNumber)
        assertTrue(decimal.seriesTitle.contains("Vagabond", ignoreCase = true))
    }

    @Test
    fun `tadami full 116 achievements and rarities are registered cleanly`() {
        assertEquals(116, NoxGamificationManager.ACHIEVEMENTS.size)
        val ids = NoxGamificationManager.ACHIEVEMENTS.map { it.id }.toSet()
        assertEquals(116, ids.size)

        val rarities = NoxGamificationManager.ACHIEVEMENTS.map { it.rarity }.toSet()
        assertEquals(AchievementRarity.entries.toSet(), rarities)

        val secrets = NoxGamificationManager.ACHIEVEMENTS.filter { it.category == AchievementCategory.SECRET }
        assertTrue(secrets.size >= 18)
    }

    @Test
    fun `daily streak calculation preserves today and yesterday and resets on gaps`() {
        val today = LocalDate.of(2026, 12, 1)
        val streak5 = listOf("2026-11-27", "2026-11-28", "2026-11-29", "2026-11-30", "2026-12-01")
        assertEquals(5, NoxGamificationManager.computeCurrentStreak(streak5, today = today))

        // Active yesterday, not yet today -> streak still alive
        val activeYesterday = listOf("2026-11-28", "2026-11-29", "2026-11-30")
        assertEquals(3, NoxGamificationManager.computeCurrentStreak(activeYesterday, today = today))

        // Broken 2 days ago -> 0
        val broken = listOf("2026-11-28", "2026-11-29")
        assertEquals(0, NoxGamificationManager.computeCurrentStreak(broken, today = today))
    }

    @Test
    fun `background categories separate animated png and custom presets`() {
        val cats = AppBackgroundStyle.entries.map { it.category }.toSet()
        assertEquals(setOf(AppBackgroundCategory.ANIMATED, AppBackgroundCategory.STATIC_PNG, AppBackgroundCategory.CUSTOM), cats)
        assertTrue(AppBackgroundStyle.CUSTOM_PNG.category == AppBackgroundCategory.CUSTOM)
        assertTrue(AppBackgroundStyle.CUSTOM_GIF.category == AppBackgroundCategory.CUSTOM)
        assertFalse(AppBackgroundStyle.CUSTOM_PNG.supportsAnimation)
        assertTrue(AppBackgroundStyle.CUSTOM_GIF.supportsAnimation)
    }

    @Test
    fun `linux community themes and accent hex parser work safely`() {
        val titles = AppTheme.entries.filter { it.titleRes != null }
        assertTrue(AppTheme.CATPPUCCIN_LATTE in titles)
        assertTrue(AppTheme.CATPPUCCIN_MOCHA in titles)
        assertTrue(AppTheme.DRACULA in titles)
        assertTrue(AppTheme.GRUVBOX_DARK in titles)
        assertTrue(AppTheme.ROSE_PINE in titles)
        assertTrue(AppTheme.EVERFOREST in titles)
        assertTrue(AppTheme.KANAGAWA in titles)
        assertTrue(AppTheme.SOLARIZED_DARK in titles)

        assertNotNull(parseAccentHex("#FF79C6"))
        assertNotNull(parseAccentHex("9D4EDD"))
        assertNull(parseAccentHex("#ZZZZZZ"))
        assertNull(parseAccentHex("123"))

        val base = darkColorScheme(error = Color.Red)
        val accented = applyAccentOverride(base, Color(0xFF89B4FA), isDark = true)
        assertEquals(Color(0xFF89B4FA), accented.primary)
        assertEquals(Color.Red, accented.error)
    }
}
