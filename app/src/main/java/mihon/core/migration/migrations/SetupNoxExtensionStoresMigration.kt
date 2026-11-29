package mihon.core.migration.migrations

import logcat.LogPriority
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Registers the Project Nox extension stores on first launch.
 *
 * The two APK stores are added through their v2 index (`index.pb`, the gzipped protobuf format
 * current Mihon/Aniyomi repositories publish), which the extension-store subsystem reads natively.
 * The novel store is the LNReader plugin catalogue, which the novel subsystem recognises by the
 * `NOVEL_REPO` signing key.
 *
 * Seeding only happens while the store list is empty or already contains nothing but our defaults,
 * so a manual setup or a restored backup is never overwritten. A failed network fetch leaves the
 * flag unset, and the next launch retries only the stores that are still missing.
 */
class SetupNoxExtensionStoresMigration : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val preferenceStore = Injekt.get<PreferenceStore>()
        val seeded = preferenceStore.getBoolean(Preference.appStateKey("nox_extension_stores_seeded"), false)
        if (seeded.get()) return false

        val repository = Injekt.get<ExtensionStoreRepository>()
        val existing = repository.getAll().map { it.indexUrl }.toSet()
        val onlyDefaults = existing.all { it in DEFAULTS }
        if (!onlyDefaults) {
            // The user configured their own stores; do not add ours on top.
            seeded.set(true)
            return false
        }

        if (MANGA_STORE !in existing && repository.insert(MANGA_STORE).isFailure) {
            logcat(LogPriority.ERROR) { "Failed to seed the manga store; retrying next launch" }
            return false
        }
        if (ANIME_STORE !in existing && repository.insert(ANIME_STORE).isFailure) {
            logcat(LogPriority.ERROR) { "Failed to seed the anime store; retrying next launch" }
            return false
        }
        if (NOVEL_STORE !in existing) {
            repository.insert(NOVEL_STORE).onFailure {
                // Keep the catalogue registered even offline; the novel manager resolves it lazily.
                logcat(LogPriority.WARN, it) { "Novel catalogue unavailable, registering it as-is" }
                repository.insertFromPreference(NOVEL_STORE, "Project Nox Novels")
            }
        }

        seeded.set(true)
        return true
    }

    private companion object {
        const val MANGA_STORE =
            "https://raw.githubusercontent.com/ProjectNox-org/manga-extensoes/repo/index.pb"
        const val ANIME_STORE =
            "https://raw.githubusercontent.com/ProjectNox-org/anime-extensoes/repo/index.pb"
        const val NOVEL_STORE =
            "https://raw.githubusercontent.com/ProjectNox-org/novel-extensoes/repo/.dist/plugins.min.json"

        val DEFAULTS = setOf(MANGA_STORE, ANIME_STORE, NOVEL_STORE)
    }
}
