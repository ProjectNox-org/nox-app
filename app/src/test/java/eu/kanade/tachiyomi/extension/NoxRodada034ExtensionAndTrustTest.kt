package eu.kanade.tachiyomi.extension

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import eu.kanade.domain.extension.interactor.GetExtensionLanguages
import eu.kanade.domain.extension.interactor.TrustExtension
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.presentation.browse.components.formatCompactRepoOriginLabel
import eu.kanade.tachiyomi.R
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mihon.data.extension.model.NetworkLegacyExtensionRepo
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.model.shortenRepoLabel
import mihon.domain.extension.repository.ExtensionStoreRepository
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.presentation.core.icons.FlagEmoji
import com.murgupluoglu.flagkit.R as FlagR

class NoxRodada034ExtensionAndTrustTest {

    @Test
    fun `flagkit drawable mapping and emoji flags resolve correctly`() {
        assertEquals(FlagR.drawable.br, GetExtensionLanguages.getLanguageIconID("pt-BR"))
        assertEquals(FlagR.drawable.us, GetExtensionLanguages.getLanguageIconID("en"))
        assertEquals(FlagR.drawable.jp, GetExtensionLanguages.getLanguageIconID("ja"))
        assertEquals(FlagR.drawable.eg, GetExtensionLanguages.getLanguageIconID("ar"))
        assertEquals(FlagR.drawable.cn, GetExtensionLanguages.getLanguageIconID("zh-Hans"))
        assertEquals(R.drawable.ic_flag_un, GetExtensionLanguages.getLanguageIconID("all"))
        assertEquals(R.drawable.ic_flag_esperanto, GetExtensionLanguages.getLanguageIconID("eo"))
        assertNull(GetExtensionLanguages.getLanguageIconID("xx-unknown"))

        assertEquals("\uD83C\uDDE7\uD83C\uDDF7", FlagEmoji.getEmojiLangFlag("pt-BR"))
        assertEquals("\uD83C\uDDE7\uD83C\uDDF7", FlagEmoji.getEmojiLangFlag("Portuguese (Brazil)"))
        assertEquals("\uD83C\uDDFA\uD83C\uDDF8", FlagEmoji.getEmojiLangFlag("en"))
        assertEquals("\uD83C\uDF0E", FlagEmoji.getEmojiLangFlag("eo"))
    }

    @Test
    fun `compact repo labels preserve multi repo and update provenance`() {
        assertEquals("Nox Mangá", shortenRepoLabel("Project Nox Mangá"))
        assertEquals("Nox Anime", shortenRepoLabel("Project Nox Anime"))
        assertEquals("Nox Novel", shortenRepoLabel("Project Nox Novel"))
        assertEquals("@Nox Mangá", formatCompactRepoOriginLabel("Project Nox Mangá"))
        assertEquals(
            "@Nox Mangá → @Keiyoushi",
            formatCompactRepoOriginLabel("Project Nox Mangá", "Keiyoushi"),
        )
        assertNull(formatCompactRepoOriginLabel(null, null))
    }

    @Test
    fun `trust extension normalizes fingerprints and rejects empty signing keys`() = runTest {
        assertEquals("abcdef0123", TrustExtension.normalizeFingerprint("  AB:CD:EF 01:23 "))

        var storedTrusted = emptySet<String>()
        val trustedPref = mockk<Preference<Set<String>>> {
            every { get() } answers { storedTrusted }
            every { set(any()) } answers {
                storedTrusted = firstArg()
            }
        }
        val sourcePrefs = mockk<SourcePreferences> {
            every { trustedExtensions } returns trustedPref
        }
        val stores = listOf(
            ExtensionStore(
                indexUrl = "https://example.com/repo/index.min.json",
                name = "Colon Repo",
                badgeLabel = "Colon",
                signingKey = "AA:BB:CC:DD:EE:FF",
                contact = ExtensionStore.Contact(website = "", discord = null),
                isLegacy = false,
                extensionListUrl = null,
            ),
            ExtensionStore(
                indexUrl = "https://example.com/legacy/index.min.json",
                name = "Blank Key Legacy",
                badgeLabel = "Legacy",
                signingKey = "",
                contact = ExtensionStore.Contact(website = "", discord = null),
                isLegacy = true,
                extensionListUrl = null,
            ),
        )
        val repository = mockk<ExtensionStoreRepository> {
            coEvery { getAll() } returns stores
        }

        val interactor = TrustExtension(repository, sourcePrefs)
        val pkgInfo = PackageInfo().apply {
            packageName = "eu.kanade.tachiyomi.extension.pt.demo"
            @Suppress("DEPRECATION")
            versionCode = 12
            applicationInfo = ApplicationInfo().apply {
                sourceDir = "/data/app/demo/base.apk"
            }
        }

        assertTrue(interactor.isTrusted(pkgInfo, listOf("aabbccddeeff")))
        assertFalse(interactor.isTrusted(pkgInfo, listOf("112233445566")))
        assertFalse(interactor.isTrusted(pkgInfo, emptyList()))

        interactor.trust(pkgInfo.packageName, 12L, "11:22:33:44:55:66")
        assertTrue(storedTrusted.contains("eu.kanade.tachiyomi.extension.pt.demo:12:112233445566"))
        assertTrue(interactor.isTrusted(pkgInfo, listOf("112233445566")))
    }

    @Test
    fun `legacy repo json decodes when website field is omitted`() {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
        val payload = """
            {
              "meta": {
                "name": "Keiyoushi Legacy",
                "signingKeyFingerprint": "12:34:AB:CD"
              }
            }
        """.trimIndent()
        val parsed = json.decodeFromString<NetworkLegacyExtensionRepo>(payload)
        assertNotNull(parsed)
        assertEquals("", parsed.meta.website)
        assertEquals("Keiyoushi Legacy", parsed.toExtensionStore("https://example.com/index.min.json").name)
    }
}
