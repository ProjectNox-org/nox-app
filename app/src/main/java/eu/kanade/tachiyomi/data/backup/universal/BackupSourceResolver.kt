package eu.kanade.tachiyomi.data.backup.universal

import tachiyomi.domain.source.service.SourceManager
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Resolves external backup source identifiers or names to local [SourceManager] entries, or
 * generates deterministic positive stub IDs when the extension is absent.
 */
class BackupSourceResolver(
    private val sourceManager: SourceManager? = null,
) {
    private val installedByName: Map<String, Long> by lazy {
        val sources = runCatching { sourceManager?.getAll().orEmpty() }.getOrDefault(emptyList())
        buildMap {
            for (s in sources) {
                val key = normalizeName(s.name)
                if (key.isNotEmpty() && !containsKey(key)) {
                    put(key, s.id)
                }
            }
        }
    }

    fun resolveSourceId(
        rawSourceId: Long? = null,
        rawSourceKey: String? = null,
        rawSourceName: String? = null,
    ): Pair<Long, String> {
        if (rawSourceId != null && rawSourceId != 0L) {
            val installed = runCatching { sourceManager?.get(rawSourceId) }.getOrNull()
            return rawSourceId to (rawSourceName?.takeIf { it.isNotBlank() } ?: installed?.name ?: rawSourceKey ?: "Source $rawSourceId")
        }

        val nameCandidate = rawSourceName?.takeIf { it.isNotBlank() }
        val keyCandidate = rawSourceKey?.takeIf { it.isNotBlank() }
        val displayName = nameCandidate ?: keyCandidate ?: "Imported Source"

        val byName = nameCandidate?.let { installedByName[normalizeName(it)] }
        if (byName != null) return byName to displayName

        val keyBase = keyCandidate?.substringAfterLast('.')?.substringAfterLast('/')
        val byKey = keyBase?.let { installedByName[normalizeName(it)] }
        if (byKey != null) return byKey to displayName

        val seed = keyCandidate ?: nameCandidate ?: "unknown_external_source"
        return deterministicSourceId(seed) to displayName
    }

    companion object {
        fun deterministicSourceId(seed: String): Long {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("projectnox:universal:$seed".toByteArray(Charsets.UTF_8))
            var v = 0L
            for (i in 0 until 8) {
                v = (v shl 8) or (digest[i].toLong() and 0xFFL)
            }
            val positive = abs(v and Long.MAX_VALUE)
            return if (positive == 0L) 100001L else positive
        }

        private fun normalizeName(name: String): String {
            return name.lowercase().replace(Regex("[^a-z0-9]"), "")
        }
    }
}
