package eu.kanade.tachiyomi.data.discord

import android.content.Context
import android.net.Uri
import eu.kanade.tachiyomi.BuildConfig
import eu.kanade.tachiyomi.util.system.openInBrowser
import eu.kanade.translation.api.ApiSecretCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit

object DiscordAppDetector {

    val OFFICIAL_PACKAGES = listOf("com.discord", "com.discord.canary", "com.discord.ptb")

    fun detectInstalledPackage(context: Context): String? {
        val pm = context.packageManager
        return OFFICIAL_PACKAGES.firstOrNull { pkg ->
            runCatching {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }.isSuccess
        }
    }

    fun isOfficialDiscordInstalled(context: Context): Boolean = detectInstalledPackage(context) != null
}

data class DiscordUserProfile(
    val id: String,
    val username: String,
    val globalName: String,
    val avatarUrl: String?,
)

data class DiscordPkceSession(
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
    val authorizeUrl: String,
)

/**
 * Authorized OAuth2 Authorization Code + PKCE (S256) client for Discord via Chrome Custom Tabs.
 * Never embeds Client Secrets, never scrapes WebView storage, and never logs OAuth tokens.
 */
object DiscordOAuthClient {

    const val REDIRECT_URI = "nox-discord://oauth/callback"
    const val PUBLIC_RPC_FALLBACK_APPLICATION_ID = "962990036020756480"
    private const val AUTHORIZE_URL = "https://discord.com/oauth2/authorize"
    private const val TOKEN_URL = "https://discord.com/api/v10/oauth2/token"
    private const val USER_ME_URL = "https://discord.com/api/v10/users/@me"

    private val defaultClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun resolveApplicationId(
        configuredOverride: String = "",
        defaultBuildAppId: String = BuildConfig.DISCORD_APPLICATION_ID,
    ): String {
        val overrideClean = configuredOverride.trim()
        if (isValidApplicationId(overrideClean)) return overrideClean
        val buildClean = defaultBuildAppId.trim()
        return if (isValidApplicationId(buildClean)) buildClean else ""
    }

    fun resolveRpcApplicationId(
        configuredOverride: String = "",
        defaultBuildAppId: String = BuildConfig.DISCORD_APPLICATION_ID,
    ): String {
        return resolveApplicationId(configuredOverride, defaultBuildAppId)
            .ifEmpty { PUBLIC_RPC_FALLBACK_APPLICATION_ID }
    }

    fun isValidApplicationId(raw: String): Boolean {
        val clean = raw.trim()
        return clean.length in 17..22 && clean.all { it.isDigit() }
    }

    fun encryptToken(plain: String): String = ApiSecretCipher.encrypt(plain)

    fun decryptToken(stored: String): String = ApiSecretCipher.decrypt(stored)

    fun generateCodeVerifier(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    fun computeS256Challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    @Volatile
    var pendingSession: DiscordPkceSession? = null

    fun createPkceSession(
        applicationId: String,
        includeMobilePresenceScopes: Boolean = true,
        authorizeBaseUrl: String = AUTHORIZE_URL,
    ): DiscordPkceSession {
        val appId = applicationId.trim()
        require(isValidApplicationId(appId)) { "Application ID Discord inválido." }
        val verifier = generateCodeVerifier()
        val challenge = computeS256Challenge(verifier)
        val state = generateCodeVerifier().take(24)
        val scope = if (includeMobilePresenceScopes) {
            java.net.URLEncoder.encode("identify openid sdk.social_layer_presence", "UTF-8")
        } else {
            "identify"
        }
        val url = "$authorizeBaseUrl" +
            "?client_id=$appId" +
            "&response_type=code" +
            "&redirect_uri=${java.net.URLEncoder.encode(REDIRECT_URI, "UTF-8")}" +
            "&scope=$scope" +
            "&code_challenge=$challenge" +
            "&code_challenge_method=S256" +
            "&state=$state"
        return DiscordPkceSession(
            codeVerifier = verifier,
            codeChallenge = challenge,
            state = state,
            authorizeUrl = url,
        ).also { pendingSession = it }
    }

    fun launchOAuthFlow(context: Context, applicationId: String): DiscordPkceSession {
        val session = createPkceSession(applicationId)
        context.openInBrowser(session.authorizeUrl)
        return session
    }

    suspend fun exchangeCodeForToken(
        applicationId: String,
        code: String,
        codeVerifier: String,
        tokenUrl: String = TOKEN_URL,
        httpClient: OkHttpClient = defaultClient,
    ): String? = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("client_id", applicationId.trim())
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", REDIRECT_URI)
            .add("code_verifier", codeVerifier)
            .build()
        val req = Request.Builder().url(tokenUrl).post(body).build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                JSONObject(resp.body?.string().orEmpty()).optString("access_token").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    suspend fun fetchCurrentUser(
        accessToken: String,
        userMeUrl: String = USER_ME_URL,
        httpClient: OkHttpClient = defaultClient,
    ): DiscordUserProfile? = withContext(Dispatchers.IO) {
        val clean = decryptToken(accessToken).trim()
        if (clean.isEmpty()) return@withContext null
        val req = Request.Builder()
            .url(userMeUrl)
            .header("Authorization", "Bearer $clean")
            .get()
            .build()
        runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                val id = json.optString("id")
                val username = json.optString("username")
                if (id.isBlank() || username.isBlank()) return@use null
                val globalName = json.optString("global_name").ifBlank { username }
                val avatarHash = json.optString("avatar")
                val avatarUrl = if (avatarHash.isNotBlank()) {
                    "https://cdn.discordapp.com/avatars/$id/$avatarHash.png?size=256"
                } else {
                    null
                }
                DiscordUserProfile(id, username, globalName, avatarUrl)
            }
        }.getOrNull()
    }

    fun extractCallbackCode(uri: Uri?, expectedState: String?): String? {
        return extractCallbackCode(uri?.toString(), expectedState)
    }

    fun extractCallbackCode(callbackUrl: String?, expectedState: String?): String? {
        if (callbackUrl.isNullOrBlank()) return null
        val parsed = runCatching { java.net.URI(callbackUrl) }.getOrNull() ?: return null
        if (parsed.scheme != "nox-discord") return null
        val params = (parsed.rawQuery ?: "").split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) return@mapNotNull null
                val k = java.net.URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = java.net.URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                k to v
            }
            .toMap()
        val code = params["code"]?.takeIf { it.isNotBlank() } ?: return null
        val state = params["state"]
        if (!expectedState.isNullOrBlank() && state != expectedState) return null
        return code
    }
}
