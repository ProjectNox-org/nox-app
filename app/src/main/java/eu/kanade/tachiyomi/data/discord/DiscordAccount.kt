// Adapted from Komikku (commit 15610e67e4a13e20f104bc515923ddcdc6a92fdc),
// originally derived from KizzyRPC (https://github.com/dead8309/KizzyRPC),
// Saikou (https://github.com/saikou-app/saikou), and Animiru.
package eu.kanade.tachiyomi.data.discord

import eu.kanade.translation.api.ApiSecretCipher
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import tachiyomi.domain.discord.DiscordPreferences

@Serializable
data class DiscordAccount(
    val id: String,
    val username: String,
    @SerialName("global_name")
    val globalName: String = "",
    @SerialName("avatar")
    val avatarId: String = "",
    val encryptedToken: String = "",
    val isActive: Boolean = false,
) {
    val displayLabel: String
        get() = globalName.ifBlank { username }

    val avatarUrl: String?
        get() = "https://cdn.discordapp.com/avatars/$id/$avatarId.png?size=512"
            .takeIf { id.isNotBlank() && avatarId.isNotBlank() }

    fun decryptedToken(): String = ApiSecretCipher.decrypt(encryptedToken).trim()
}

/**
 * Multi-account storage backed by [DiscordPreferences] where authentication tokens are encrypted
 * at rest via [ApiSecretCipher] and never written in plaintext or logged.
 */
object DiscordAccountStore {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun getAccounts(preferences: DiscordPreferences): List<DiscordAccount> {
        val raw = preferences.discordAccountsJson().get().trim()
        val parsed = if (raw.isNotBlank() && raw != "[]") {
            runCatching { json.decodeFromString<List<DiscordAccount>>(raw) }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        if (parsed.isNotEmpty()) return parsed

        // Seamless migration from earlier single-account preferences.
        val legacyToken = preferences.oauthAccessToken().get().trim()
        val legacyUsername = preferences.discordUsername().get().trim()
        if (legacyToken.isNotBlank() && legacyUsername.isNotBlank()) {
            val encrypted = ApiSecretCipher.encrypt(ApiSecretCipher.decrypt(legacyToken))
            val migrated = listOf(
                DiscordAccount(
                    id = "legacy-$legacyUsername",
                    username = legacyUsername,
                    globalName = legacyUsername,
                    encryptedToken = encrypted,
                    isActive = true,
                ),
            )
            saveAccounts(preferences, migrated)
            return migrated
        }
        return emptyList()
    }

    fun getActiveAccount(preferences: DiscordPreferences): DiscordAccount? {
        val accounts = getAccounts(preferences)
        return accounts.firstOrNull { it.isActive } ?: accounts.firstOrNull()
    }

    fun getActiveToken(preferences: DiscordPreferences): String {
        val accountToken = getActiveAccount(preferences)?.decryptedToken().orEmpty()
        if (accountToken.isNotBlank()) return accountToken
        val raw = preferences.oauthAccessToken().get().trim()
        return if (raw.isNotBlank()) ApiSecretCipher.decrypt(raw).trim() else ""
    }

    fun upsertAccount(
        preferences: DiscordPreferences,
        id: String,
        username: String,
        globalName: String,
        avatarId: String?,
        plainToken: String,
        makeActive: Boolean = true,
    ): DiscordAccount {
        val encrypted = ApiSecretCipher.encrypt(plainToken.trim())
        val newAccount = DiscordAccount(
            id = id.trim(),
            username = username.trim(),
            globalName = globalName.ifBlank { username }.trim(),
            avatarId = avatarId.orEmpty().trim(),
            encryptedToken = encrypted,
            isActive = makeActive,
        )
        val updated = getAccounts(preferences)
            .map { if (makeActive) it.copy(isActive = false) else it }
            .filterNot { it.id == newAccount.id || it.id == "legacy-${newAccount.username}" } + newAccount
        saveAccounts(preferences, updated)
        if (makeActive) {
            syncLegacyActiveFields(preferences, newAccount)
        }
        return newAccount
    }

    fun setActiveAccount(preferences: DiscordPreferences, accountId: String): DiscordAccount? {
        val accounts = getAccounts(preferences)
        if (accounts.none { it.id == accountId }) return null
        val updated = accounts.map { it.copy(isActive = it.id == accountId) }
        saveAccounts(preferences, updated)
        val active = updated.first { it.isActive }
        syncLegacyActiveFields(preferences, active)
        return active
    }

    fun removeAccount(preferences: DiscordPreferences, accountId: String): List<DiscordAccount> {
        val remaining = getAccounts(preferences).filterNot { it.id == accountId }
        val normalized = if (remaining.isNotEmpty() && remaining.none { it.isActive }) {
            remaining.mapIndexed { idx, acc -> acc.copy(isActive = idx == 0) }
        } else {
            remaining
        }
        saveAccounts(preferences, normalized)
        val active = normalized.firstOrNull { it.isActive }
        if (active != null) {
            syncLegacyActiveFields(preferences, active)
        } else {
            clearLegacyFields(preferences)
        }
        return normalized
    }

    fun disconnectAll(preferences: DiscordPreferences) {
        preferences.discordAccountsJson().set("[]")
        clearLegacyFields(preferences)
        preferences.enabled().set(false)
    }

    private fun saveAccounts(preferences: DiscordPreferences, accounts: List<DiscordAccount>) {
        preferences.discordAccountsJson().set(json.encodeToString(accounts))
    }

    private fun syncLegacyActiveFields(preferences: DiscordPreferences, account: DiscordAccount) {
        preferences.oauthAccessToken().set(account.encryptedToken)
        preferences.discordUsername().set(account.displayLabel)
        preferences.discordAvatarUrl().set(account.avatarUrl.orEmpty())
    }

    private fun clearLegacyFields(preferences: DiscordPreferences) {
        preferences.oauthAccessToken().set("")
        preferences.discordUsername().set("")
        preferences.discordAvatarUrl().set("")
    }
}
