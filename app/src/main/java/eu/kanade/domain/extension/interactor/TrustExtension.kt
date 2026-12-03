package eu.kanade.domain.extension.interactor

import android.content.pm.PackageInfo
import androidx.core.content.pm.PackageInfoCompat
import eu.kanade.domain.source.service.SourcePreferences
import mihon.domain.extension.repository.ExtensionStoreRepository
import tachiyomi.core.common.preference.getAndSet

class TrustExtension(
    private val repository: ExtensionStoreRepository,
    private val preferences: SourcePreferences,
) {

    suspend fun isTrusted(pkgInfo: PackageInfo, fingerprints: List<String>): Boolean {
        val sourceDir = pkgInfo.applicationInfo?.sourceDir.orEmpty()
        // Private extensions inside Project Nox's internal sandboxed files/exts directory were installed directly by the app.
        if (sourceDir.contains("/files/exts/")) return true
        val normalizedFingerprints = fingerprints
            .map(::normalizeFingerprint)
            .filter { it.isNotEmpty() }
            .toSet()
        if (normalizedFingerprints.isEmpty()) return false
        if (ANIYOMI_SIGNATURE in normalizedFingerprints) return true
        val trustedFingerprints = repository.getAll()
            .map { normalizeFingerprint(it.signingKey) }
            .filter { it.isNotEmpty() }
            .toHashSet()
        val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
        val rawKey = "${pkgInfo.packageName}:$versionCode:${fingerprints.last()}"
        val normalizedKey = "${pkgInfo.packageName}:$versionCode:${normalizedFingerprints.last()}"
        val userTrustedKeys = preferences.trustedExtensions.get()
        return normalizedFingerprints.any { it in trustedFingerprints } ||
            rawKey in userTrustedKeys ||
            normalizedKey in userTrustedKeys
    }

    fun trust(pkgName: String, versionCode: Long, signatureHash: String) {
        val normalized = normalizeFingerprint(signatureHash).ifEmpty { signatureHash.trim() }
        preferences.trustedExtensions.getAndSet { exts ->
            // Remove previously trusted versions
            val removed = exts.filterNot { it.startsWith("$pkgName:") }.toMutableSet()

            removed.also { it += "$pkgName:$versionCode:$normalized" }
        }
    }

    fun revokeAll() {
        preferences.trustedExtensions.delete()
    }

    companion object {
        const val ANIYOMI_SIGNATURE = "cbec121aa82ebb02aaa73806992e0368a97d47b5451ed6524816d03084c45905"

        fun normalizeFingerprint(raw: String): String {
            return raw.trim()
                .lowercase()
                .replace(":", "")
                .replace(" ", "")
        }
    }
}
