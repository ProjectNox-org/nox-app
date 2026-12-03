package eu.kanade.tachiyomi.extension.util

import android.content.Context
import android.content.SharedPreferences
import eu.kanade.tachiyomi.extension.model.Extension
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.model.displayRepoName

/**
 * Persists and resolves the authentic repository origin of installed APK extensions without
 * misattributing sideloaded packages or colliding when multiple repositories share a signing key.
 */
object ExtensionOriginStore {

    private const val PREFS_NAME = "nox_extension_origins_v1"
    private const val KEY_PREFIX = "origin:"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class RecordedOrigin(
        val storeIndexUrl: String,
        val storeName: String,
        val signatureHash: String = "",
        val versionCode: Long = 0L,
    )

    data class ResolvedOrigin(
        val storeIndexUrl: String,
        val storeName: String,
        val store: ExtensionStore? = null,
    )

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun recordInstall(
        context: Context,
        pkgName: String,
        store: ExtensionStore,
        signatureHash: String = "",
        versionCode: Long = 0L,
    ) {
        val canonicalPkg = ExtensionInstaller.canonicalPackageKey(pkgName)
        if (canonicalPkg.isBlank() || store.indexUrl.isBlank()) return
        val record = RecordedOrigin(
            storeIndexUrl = store.indexUrl,
            storeName = store.displayRepoName(),
            signatureHash = signatureHash,
            versionCode = versionCode,
        )
        prefs(context).edit()
            .putString(KEY_PREFIX + canonicalPkg, json.encodeToString(record))
            .apply()
    }

    fun getRecordedOrigin(context: Context, pkgName: String): RecordedOrigin? {
        val canonicalPkg = ExtensionInstaller.canonicalPackageKey(pkgName)
        if (canonicalPkg.isBlank()) return null
        val raw = prefs(context).getString(KEY_PREFIX + canonicalPkg, null) ?: return null
        return runCatching { json.decodeFromString<RecordedOrigin>(raw) }.getOrNull()
    }

    fun clearOrigin(context: Context, pkgName: String) {
        val canonicalPkg = ExtensionInstaller.canonicalPackageKey(pkgName)
        if (canonicalPkg.isBlank()) return
        prefs(context).edit()
            .remove(KEY_PREFIX + canonicalPkg)
            .apply()
    }

    /**
     * Resolves an installed extension's true repository origin cleanly:
     * 1. Exact recorded install origin (provided any non-empty signature matches).
     * 2. Unambiguous signing-key match against configured stores (narrowed by available
     *    repositories carrying [pkgName] when available, never guessing if >=2 stores match).
     * 3. Returns null for sideloads (0 matching stores) or ambiguous multi-repo matches.
     */
    fun resolveInstalledExtensionOrigin(
        pkgName: String,
        signatureHashes: List<String>,
        recordedOrigin: RecordedOrigin?,
        configuredStores: List<ExtensionStore>,
        availableCandidatesForPkg: List<Extension.Available> = emptyList(),
    ): ResolvedOrigin? {
        val normalizedSigs = signatureHashes
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        if (recordedOrigin != null && recordedOrigin.storeIndexUrl.isNotBlank()) {
            val sigMatches = recordedOrigin.signatureHash.isBlank() ||
                normalizedSigs.isEmpty() ||
                normalizedSigs.contains(recordedOrigin.signatureHash.trim().lowercase())
            if (sigMatches) {
                val configured = configuredStores.firstOrNull { it.indexUrl == recordedOrigin.storeIndexUrl }
                val displayName = configured?.displayRepoName()
                    ?: recordedOrigin.storeName.takeIf { it.isNotBlank() }
                    ?: recordedOrigin.storeIndexUrl
                return ResolvedOrigin(
                    storeIndexUrl = recordedOrigin.storeIndexUrl,
                    storeName = displayName,
                    store = configured,
                )
            }
        }

        if (normalizedSigs.isEmpty()) {
            return null
        }

        val matchingStores = configuredStores.filter { store ->
            val key = store.signingKey.trim().lowercase()
            key.isNotEmpty() && key in normalizedSigs
        }
        if (matchingStores.isEmpty()) {
            return null
        }
        if (matchingStores.size == 1) {
            val sole = matchingStores.first()
            return ResolvedOrigin(
                storeIndexUrl = sole.indexUrl,
                storeName = sole.displayRepoName(),
                store = sole,
            )
        }

        if (availableCandidatesForPkg.isNotEmpty()) {
            val candidateStoreUrls = availableCandidatesForPkg.map { it.store.indexUrl }.toSet()
            val narrowed = matchingStores.filter { it.indexUrl in candidateStoreUrls }
            if (narrowed.size == 1) {
                val sole = narrowed.first()
                return ResolvedOrigin(
                    storeIndexUrl = sole.indexUrl,
                    storeName = sole.displayRepoName(),
                    store = sole,
                )
            }
        }

        return null
    }
}
