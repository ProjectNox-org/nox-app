package eu.kanade.tachiyomi.data.discord

import android.content.Context

enum class DiscordSocialSdkStatus {
    NOT_LINKED,
    READY_AWAITING_APP_ID,
    READY_WITH_OFFICIAL_APP_ID,
}

/**
 * Abstraction layer for the official Discord Social SDK (1.10+ mobile Rich Presence) without
 * user-token scraping or selfbots (`KizzyRPC`). Reports availability and official App ID binding
 * honestly at runtime.
 */
object DiscordSocialSdkBridge {

    private const val SOCIAL_SDK_CLASS_CANDIDATE = "com.discord.socialsdk.Client"

    fun isSocialSdkArtifactLinked(): Boolean {
        return runCatching {
            Class.forName(SOCIAL_SDK_CLASS_CANDIDATE, false, DiscordSocialSdkBridge::class.java.classLoader)
            true
        }.getOrDefault(false)
    }

    fun inspectStatus(context: Context, applicationId: String): DiscordSocialSdkStatus {
        val officialAppInstalled = DiscordAppDetector.isOfficialDiscordInstalled(context)
        val hasAppId = DiscordOAuthClient.isValidApplicationId(applicationId)
        val sdkLinked = isSocialSdkArtifactLinked()
        return when {
            hasAppId && (sdkLinked || officialAppInstalled) -> DiscordSocialSdkStatus.READY_WITH_OFFICIAL_APP_ID
            hasAppId -> DiscordSocialSdkStatus.READY_AWAITING_APP_ID
            else -> DiscordSocialSdkStatus.NOT_LINKED
        }
    }
}
