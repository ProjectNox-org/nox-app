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
 * Removes the Project Nox extension stores that older builds registered automatically.
 *
 * Shipping third-party indexes enabled by default puts the project at risk of a takedown and
 * exposes users to content they did not choose to add, so the app no longer ships any store.
 * Already installed extensions keep working; only the store entry is removed and the user can
 * add any index manually under Browse > Extensions.
 */
class RemoveDefaultNoxExtensionStoresMigration : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val preferenceStore = Injekt.get<PreferenceStore>()
        val removed = preferenceStore.getBoolean(Preference.appStateKey("nox_default_stores_removed"), false)
        if (removed.get()) return false

        val repository = Injekt.get<ExtensionStoreRepository>()
        val known = repository.getAll().map { it.indexUrl }.toSet()
        val present = DEFAULTS.filter { it in known }
        if (present.isEmpty()) {
            removed.set(true)
            return false
        }

        present.forEach { indexUrl ->
            runCatching { repository.remove(indexUrl) }
                .onFailure { logcat(LogPriority.WARN, it) { "Could not remove the default store $indexUrl" } }
        }

        removed.set(true)
        return true
    }

    private companion object {
        val DEFAULTS = setOf(
            "https://raw.githubusercontent.com/ProjectNox-org/manga-extensoes/repo/index.pb",
            "https://raw.githubusercontent.com/ProjectNox-org/anime-extensoes/repo/index.pb",
            "https://raw.githubusercontent.com/ProjectNox-org/novel-extensoes/repo/.dist/plugins.min.json",
        )
    }
}
