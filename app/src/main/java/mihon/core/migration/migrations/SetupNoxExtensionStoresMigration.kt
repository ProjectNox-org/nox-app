package mihon.core.migration.migrations

import mihon.core.migration.Migration
import mihon.core.migration.MigrationContext

/**
 * Intentionally disabled: Nox must ship without any pre-configured third-party or official
 * extension repositories. Users add repositories manually. Existing user-added repositories
 * are preserved untouched.
 */
class SetupNoxExtensionStoresMigration : Migration {
    override val version: Float = Migration.ALWAYS

    override suspend fun invoke(migrationContext: MigrationContext): Boolean = false
}
