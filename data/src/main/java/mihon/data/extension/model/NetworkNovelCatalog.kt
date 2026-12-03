package mihon.data.extension.model

import android.annotation.SuppressLint
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.protobuf.ProtoNumber
import mihon.domain.extension.model.ExtensionStore

/**
 * Protocol Buffers catalog model matching `projectnox.novels.catalog.v1` (`novel_index.proto`).
 *
 * Fields correspond verbatim to `NovelIndex` and `NovelPlugin` in
 * `ProjectNox-org/novel-fonte-extensoes`.
 */
@SuppressLint("UnsafeOptInUsageError")
@Serializable
data class NetworkNovelCatalog(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val shortName: String = "",
    @ProtoNumber(3) val website: String = "",
    @ProtoNumber(4) val schemaVersion: String = "",
    @ProtoNumber(5) val sourceCommit: String = "",
    @ProtoNumber(6) val pluginCount: Int = 0,
    @ProtoNumber(10) val plugins: List<Plugin> = emptyList(),
) : BaseNetworkExtensionStore {

    @Serializable
    data class Plugin(
        @ProtoNumber(1) val id: String = "",
        @ProtoNumber(2) val name: String = "",
        @ProtoNumber(3) val version: String = "",
        @ProtoNumber(4) val lang: String = "",
        @ProtoNumber(5) val site: String = "",
        @ProtoNumber(6) @JsonNames("url") val scriptUrl: String = "",
        @ProtoNumber(7) @JsonNames("iconUrl") val iconUrl: String = "",
        @ProtoNumber(8) @JsonNames("customJS") val customJsUrl: String? = null,
        @ProtoNumber(9) @JsonNames("customCSS") val customCssUrl: String? = null,
    )

    override fun toExtensionStore(indexUrl: String): ExtensionStore {
        val resolvedName = name.ifBlank { shortName.ifBlank { "Nox Novels" } }
        val resolvedWebsite = website.ifBlank { indexUrl.substringBeforeLast('/') }
        return ExtensionStore(
            indexUrl = indexUrl,
            name = resolvedName,
            badgeLabel = shortName.ifBlank { resolvedName },
            signingKey = "NOVEL_REPO",
            contact = ExtensionStore.Contact(
                website = resolvedWebsite,
                discord = null,
            ),
            isLegacy = false,
            extensionListUrl = indexUrl,
        )
    }
}
