package eu.kanade.tachiyomi.extension.novel.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import mihon.domain.extension.model.resolveDisplayRepoName

@Serializable
data class NovelPlugin(
    val id: String,
    val name: String,
    val site: String = "",
    val lang: String = "",
    val version: String = "",
    val url: String,
    val iconUrl: String? = null,
    @JsonNames("customJS") val customJsUrl: String? = null,
    @JsonNames("customCSS") val customCssUrl: String? = null,
    val repoName: String? = null,
    val repoUrl: String? = null,
) {
    val resolvedRepoName: String?
        get() = repoName?.takeIf { it.isNotBlank() }
            ?: repoUrl?.takeIf { it.isNotBlank() }?.let { resolveDisplayRepoName(indexUrl = it, name = "") }
}

sealed class NovelExtension {
    abstract val plugin: NovelPlugin

    data class Installed(
        override val plugin: NovelPlugin,
        val localPath: String,
        val sources: List<eu.kanade.tachiyomi.extension.novel.NovelSourceWrapper>,
        val hasUpdate: Boolean = false,
        val updateRepoName: String? = null,
        val updateRepoUrl: String? = null,
    ) : NovelExtension()

    data class Available(
        override val plugin: NovelPlugin,
    ) : NovelExtension()
}
