package tachiyomi.data.release

import android.os.Build
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.serialization.json.Json
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

class ReleaseServiceImpl(
    private val networkService: NetworkHelper,
    private val json: Json,
) : ReleaseService {

    override suspend fun latest(arguments: GetApplicationRelease.Arguments): Release? {
        val release = with(json) {
            if (arguments.isPreview || isBetaChannel(arguments.versionName)) {
                networkService.client
                    .newCall(GET("https://api.github.com/repos/${arguments.repository}/releases?per_page=10"))
                    .awaitSuccess()
                    .parseAs<List<GithubRelease>>()
                    .firstOrNull { !it.draft }
                    ?: return null
            } else {
                networkService.client
                    .newCall(GET("https://api.github.com/repos/${arguments.repository}/releases/latest"))
                    .awaitSuccess()
                    .parseAs<GithubRelease>()
            }
        }

        val downloadLink = getDownloadLink(release = release, isFoss = arguments.isFoss) ?: return null

        return Release(
            version = release.version,
            info = release.info.substringBeforeLast("<!-->").replace(gitHubUsernameMentionRegex) { mention ->
                "[${mention.value}](https://github.com/${mention.value.substring(1)})"
            },
            releaseLink = release.releaseLink,
            downloadLink = downloadLink,
        )
    }

    fun getDownloadLink(
        release: GithubRelease,
        isFoss: Boolean,
        supportedAbis: Array<String> = Build.SUPPORTED_ABIS ?: emptyArray(),
    ): String? {
        val apkAssets = release.assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        val map = apkAssets.associate { asset ->
            BUILD_TYPES.find { "-$it" in asset.name } to asset.downloadLink
        }

        return if (!isFoss) {
            supportedAbis.firstOrNull { map[it] != null }?.let { map[it] }
                ?: (if ("arm64-v8a" in supportedAbis) map["arm64-v8a"] else null)
                ?: map["universal"]
                ?: map[null]
                ?: apkAssets.firstOrNull()?.downloadLink
        } else {
            map[FOSS] ?: map["universal"] ?: apkAssets.firstOrNull()?.downloadLink
        }
    }

    companion object {
        private const val FOSS = "foss"
        private const val UNIVERSAL = "universal"
        private val BUILD_TYPES = listOf(FOSS, UNIVERSAL, "arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        fun isBetaChannel(versionName: String): Boolean {
            val clean = versionName.trim().lowercase()
            return clean.startsWith("0.3.") ||
                clean.contains("beta") ||
                clean.contains("alpha") ||
                clean.contains("-rc")
        }

        /**
         * Regular expression that matches a mention to a valid GitHub username, like it's
         * done in GitHub Flavored Markdown. It follows these constraints:
         *
         * - Alphanumeric with single hyphens (no consecutive hyphens)
         * - Cannot begin or end with a hyphen
         * - Max length of 39 characters
         *
         * Reference: https://stackoverflow.com/a/30281147
         */
        private val gitHubUsernameMentionRegex = """\B@([a-z0-9](?:-(?=[a-z0-9])|[a-z0-9]){0,38}(?<=[a-z0-9]))"""
            .toRegex(RegexOption.IGNORE_CASE)
    }
}
