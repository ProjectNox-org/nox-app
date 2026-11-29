package mihon.core.migration.migrations

import eu.kanade.domain.source.service.SourcePreferences
import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Makes sure Portuguese sources are enabled for existing installs.
 *
 * Fresh installs already get `pt` and `pt-BR` from
 * [eu.kanade.tachiyomi.util.system.LocaleHelper.getDefaultEnabledLanguages], but the preference was
 * stored with the old defaults on every upgrade, hiding the catalogues this project targets.
 */
class EnablePortugueseSourcesMigration : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean {
        val preferences = Injekt.get<SourcePreferences>()
        val current = preferences.enabledLanguages.get()
        val updated = current + PORTUGUESE
        if (updated == current) return false
        preferences.enabledLanguages.set(updated)
        return true
    }

    private companion object {
        val PORTUGUESE = setOf("pt", "pt-BR")
    }
}
