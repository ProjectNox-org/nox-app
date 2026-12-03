package mihon.domain.extension.model

import java.net.URI

data class ExtensionStore(
    val indexUrl: String,
    val name: String,
    val badgeLabel: String,
    val signingKey: String,
    val contact: Contact,
    val isLegacy: Boolean,
    val extensionListUrl: String?,
) {
    data class Contact(
        val website: String,
        val discord: String?,
    )
}

data class RepoFilterOption(
    val indexUrl: String,
    val displayName: String,
)

private val OFFICIAL_NOX_SLUGS_TO_LABELS = mapOf(
    "manga-extensoes" to "Project Nox Mangá",
    "anime-extensoes" to "Project Nox Anime",
    "novel-extensoes" to "Project Nox Novel",
)

private val COMPACT_REPO_LABELS = mapOf(
    "Project Nox Mangá" to "Nox Mangá",
    "Project Nox Anime" to "Nox Anime",
    "Project Nox Novel" to "Nox Novel",
)

fun shortenRepoLabel(fullLabel: String): String {
    val trimmed = fullLabel.trim()
    COMPACT_REPO_LABELS[trimmed]?.let { return it }
    return trimmed
        .removeSuffix(" Extensions")
        .removeSuffix(" Extensões")
        .trim()
        .ifEmpty { trimmed }
}

fun ExtensionStore.displayRepoName(): String {
    return resolveDisplayRepoName(indexUrl = indexUrl, name = name, badgeLabel = badgeLabel)
}

fun resolveDisplayRepoName(
    indexUrl: String,
    name: String,
    badgeLabel: String = "",
): String {
    val trimmedUrl = indexUrl.trim()
    val parsedSlug = extractGithubOrJsDelivrRepoSlug(trimmedUrl)
    if (parsedSlug != null) {
        val (owner, repo) = parsedSlug
        if (owner.equals("ProjectNox-org", ignoreCase = true)) {
            OFFICIAL_NOX_SLUGS_TO_LABELS[repo.lowercase()]?.let { return it }
        }
        if (owner.equals("keiyoushi", ignoreCase = true) || repo.equals("keiyoushi", ignoreCase = true)) {
            return "Keiyoushi"
        }
    }

    val lowerUrl = trimmedUrl.lowercase()
    val trimmedName = name.trim()
    if (trimmedName.equals("keiyoushi", ignoreCase = true) ||
        lowerUrl.contains("keiyoushi")
    ) {
        return "Keiyoushi"
    }

    if (trimmedName.isNotEmpty()) {
        return trimmedName
    }
    val trimmedBadge = badgeLabel.trim()
    if (trimmedBadge.isNotEmpty()) {
        return trimmedBadge
    }
    return trimmedUrl
}

private fun extractGithubOrJsDelivrRepoSlug(url: String): Pair<String, String>? {
    if (url.isBlank()) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val segments = uri.path.orEmpty().trim('/').split('/').filter { it.isNotEmpty() }
    return when (host) {
        "raw.githubusercontent.com", "github.com" -> {
            if (segments.size >= 2) segments[0] to segments[1] else null
        }
        "cdn.jsdelivr.net" -> {
            if (segments.size >= 3 && segments[0] == "gh") {
                segments[1] to segments[2].substringBefore('@')
            } else {
                null
            }
        }
        else -> null
    }
}
