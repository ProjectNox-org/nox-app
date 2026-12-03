package eu.kanade.tachiyomi.extension.model

import android.graphics.drawable.Drawable
import eu.kanade.tachiyomi.source.Source
import mihon.domain.extension.model.ExtensionStore
import mihon.domain.extension.model.displayRepoName
import tachiyomi.domain.source.model.StubSource

sealed class Extension {

    abstract val name: String
    abstract val pkgName: String
    abstract val versionName: String
    abstract val versionCode: Long
    abstract val libVersion: Double
    abstract val lang: String?
    abstract val isNsfw: Boolean
    abstract val isAnime: Boolean

    data class Installed(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        override val lang: String,
        override val isNsfw: Boolean,
        override val isAnime: Boolean = false,
        val pkgFactory: String?,
        val sources: List<Source>,
        val icon: Drawable?,
        val hasUpdate: Boolean = false,
        val isObsolete: Boolean = false,
        val isShared: Boolean,
        val store: ExtensionStore? = null,
        val signatureHash: String = "",
        val storeName: String? = null,
        val storeIndexUrl: String? = null,
        val updateStoreName: String? = null,
        val updateStoreIndexUrl: String? = null,
    ) : Extension() {
        val resolvedStoreName: String?
            get() = storeName?.takeIf { it.isNotBlank() } ?: store?.displayRepoName()

        val resolvedStoreIndexUrl: String?
            get() = storeIndexUrl?.takeIf { it.isNotBlank() } ?: store?.indexUrl
    }

    data class Available(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        override val lang: String,
        override val isNsfw: Boolean,
        override val isAnime: Boolean = false,
        val isTorrent: Boolean = false,
        val sources: List<Source>,
        val apkUrl: String,
        val iconUrl: String,
        val store: ExtensionStore,
    ) : Extension() {

        val resolvedStoreName: String
            get() = store.displayRepoName()

        data class Source(
            val id: Long,
            val lang: String,
            val name: String,
            val baseUrl: String,
        ) {
            fun toStubSource(): StubSource {
                return StubSource(
                    id = this.id,
                    lang = this.lang,
                    name = this.name,
                )
            }
        }
    }

    data class Untrusted(
        override val name: String,
        override val pkgName: String,
        override val versionName: String,
        override val versionCode: Long,
        override val libVersion: Double,
        val signatureHash: String,
        override val lang: String? = null,
        override val isNsfw: Boolean = false,
        override val isAnime: Boolean = false,
        val storeName: String? = null,
        val storeIndexUrl: String? = null,
    ) : Extension()
}
