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
 * The two APK stores are added as v2 stores (the gzipped protobuf `index.pb`), which is what current
 * Mihon/Aniyomi repositories publish; the brand-new extension store subsystem reads them natively.
 * The novel store is the LNReader plugin catalogue, which the novel subsystem identifies by the
 * `NOVEL_REPO` signing key.
 *
 * Seeding is skipped when the user already has any store configured, so a manual setup or a restored
 * backup is never overwritten. If a network fetch fails the flag is not set, so the next launch
 * retries.
 */
class SetupNoxExtensionStoresMigration : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val preferenceStore = Injekt.get<PreferenceStore>()
        val seeded = preferenceStore.getBoolean(Preference.appStateKey("nox_extension_stores_seeded"), false)
        if (seeded.get()) return false

        val repository = Injekt.get<ExtensionStoreRepository>()
        if (repository.getAll().isEmpty()) {
            MANGA_STORE.let { url ->
                repository.insert(url).onFailure {
                    logcat(LogPriority.ERROR, it) { "Failed to seed the manga store" }
                    return false
                }
            }
            ANIME_STORE.let { url ->
                repository.insert(url).onFailure {
                    logcat(LogPriority.ERROR, it) { "Failed to seed the anime store" }
                    return false
                }
            }
        }

        repository.insert(NOVEL_STORE)
            .onFailure {
                // The catalogue URL is stable, but keep the novel store registered even offline: the
                // plugin manager resolves it lazily.
                logcat(LogPriority.WARN, it) { "Failed to fetch the novel catalogue, storing it as-is" }
                repository.insertFromPreference(NOVEL_STORE, "Project Nox Novels")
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
    }
}
