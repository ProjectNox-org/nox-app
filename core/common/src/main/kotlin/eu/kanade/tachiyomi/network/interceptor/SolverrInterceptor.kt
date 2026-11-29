package eu.kanade.tachiyomi.network.interceptor

import eu.kanade.tachiyomi.network.AndroidCookieJar
import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.network.SolverrHostRegistry
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Routes Cloudflare challenges through an external solver (Solverr, Byparr or FlareSolverr).
 *
 * The app's built-in WebView bypass is tried first; this interceptor only kicks in when the
 * response still looks like a challenge (or the WebView bypass threw). It is opt-in because it
 * requires a self-hosted solver instance.
 */
class SolverrInterceptor(
    private val preferences: NetworkPreferences,
    private val cookieJar: AndroidCookieJar,
    private val defaultUserAgentProvider: () -> String,
) : Interceptor {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!isEnabled() || request.url.host in SolverrHostRegistry.disabledHosts) {
            return chain.proceed(request)
        }

        val response = try {
            chain.proceed(request)
        } catch (error: IOException) {
            return solve(request) ?: throw error
        }

        if (!looksLikeChallenge(response)) return response

        response.close()
        return solve(request) ?: throw IOException("Solverr não conseguiu resolver o desafio Cloudflare")
    }

    private fun isEnabled(): Boolean =
        preferences.solverrEnabled.get() && preferences.solverrUrl.get().isNotBlank()

    private fun looksLikeChallenge(response: Response): Boolean {
        if (response.code !in CHALLENGE_CODES) return false
        val body = runCatching { response.peekBody(PEEK_BYTES).string().lowercase() }.getOrDefault("")
        return body.contains("just a moment") ||
            body.contains("challenge-platform") ||
            body.contains("cf-challenge") ||
            body.contains("attention required")
    }

    private fun solve(original: Request): Response? {
        val baseUrl = preferences.solverrUrl.get().trim().trimEnd('/')
        val endpoint = "$baseUrl/v1".toHttpUrlOrNull() ?: return null
        val timeoutMs = preferences.solverrTimeoutSeconds.get().coerceIn(15, 180) * 1000

        val payload = JSONObject()
            .put("cmd", "request.get")
            .put("url", original.url.toString())
            .put("maxTimeout", timeoutMs)
        runCatching { original.header("User-Agent") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { payload.put("userAgent", it) }

        val request = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return runCatching {
            client.newCall(request).execute().use { httpResponse ->
                if (!httpResponse.isSuccessful) return null
                val json = JSONObject(httpResponse.body.string())
                if (json.optString("status") != "ok") return null
                val solution = json.optJSONObject("solution") ?: return null
                val html = solution.optString("response")
                if (html.isBlank()) return null

                storeCookies(original, solution.optJSONArray("cookies"))
                val userAgent = solution.optString("userAgent")
                    .takeIf { it.isNotBlank() }
                    ?: defaultUserAgentProvider()

                Response.Builder()
                    .request(original)
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(html.toResponseBody("text/html; charset=utf-8".toMediaType()))
                    .header("User-Agent", userAgent)
                    .apply {
                        original.header("Referer")?.let { header("Referer", it) }
                    }
                    .build()
            }
        }.getOrNull()
    }

    private fun storeCookies(original: Request, cookies: JSONArray?) {
        if (cookies == null || cookies.length() == 0) return
        val parsed = buildList {
            for (index in 0 until cookies.length()) {
                val item = cookies.optJSONObject(index) ?: continue
                val name = item.optString("name")
                val value = item.optString("value")
                if (name.isBlank()) continue
                add(
                    okhttp3.Cookie.Builder()
                        .domain(original.url.host)
                        .path("/")
                        .name(name)
                        .value(value)
                        .apply {
                            item.optLong("expiry", 0L).takeIf { it > 0L }?.let(::expiresAt)
                            if (item.optBoolean("httpOnly", false)) httpOnly()
                            if (item.optBoolean("secure", false)) secure()
                        }
                        .build(),
                )
            }
        }
        if (parsed.isNotEmpty()) {
            cookieJar.saveFromResponse(original.url, parsed)
        }
    }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json".toMediaType()
        const val PEEK_BYTES = 256L * 1024L
        val CHALLENGE_CODES = setOf(403, 429, 503)
    }
}
