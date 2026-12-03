/*
 * Ported and adapted from Tadami (https://github.com/andarcanum/Tadami-Aniyomi-fork),
 * commit b62d33a47f9a3865450bf44dc52c58aeeba78791, licensed under the Apache License, Version 2.0.
 */
package eu.kanade.tachiyomi.extension.novel.translation

import kotlinx.serialization.Serializable

/** Structured provider failure classification so retry/cooldown decisions never grep raw prose logs. */
@Serializable
enum class NovelTranslationFailureKind {
    TRANSIENT,
    RATE_LIMIT,
    QUOTA,
    AUTHORIZATION,
    CONFIGURATION,
    TRUNCATED,
    INVALID_RESPONSE,
    REFUSED,
    OFFLINE_BLOCKED,
    STORAGE,
    WAITING,
}

@Serializable
data class NovelTranslationFailure(
    val kind: NovelTranslationFailureKind,
    val message: String,
    val httpStatus: Int? = null,
    val providerCode: String? = null,
    val retryAfterAt: Long? = null,
    /** Cooldown/admission deferrals have not executed an HTTP call and must not burn an attempt. */
    val attempted: Boolean = true,
) {
    val isRetryable: Boolean
        get() = kind == NovelTranslationFailureKind.TRANSIENT ||
            kind == NovelTranslationFailureKind.RATE_LIMIT ||
            kind == NovelTranslationFailureKind.WAITING ||
            kind == NovelTranslationFailureKind.TRUNCATED ||
            kind == NovelTranslationFailureKind.INVALID_RESPONSE
}

class NovelTranslationAttemptException(
    val failure: NovelTranslationFailure,
) : IllegalStateException(failure.message)

internal fun classifyNovelHttpFailure(
    statusCode: Int,
    responseBody: String,
    retryAfterHeader: String? = null,
    nowMs: Long = System.currentTimeMillis(),
): NovelTranslationFailure {
    val lower = responseBody.lowercase()
    val retryAfterSec = retryAfterHeader?.trim()?.toLongOrNull()?.coerceIn(1L, 300L)
    val retryAfterAt = retryAfterSec?.let { nowMs + it * 1_000L }

    return when (statusCode) {
        401, 403 -> NovelTranslationFailure(
            kind = NovelTranslationFailureKind.AUTHORIZATION,
            message = "Authentication failed (HTTP $statusCode)",
            httpStatus = statusCode,
        )
        402, 456 -> NovelTranslationFailure(
            kind = NovelTranslationFailureKind.QUOTA,
            message = "Provider quota or billing exhausted (HTTP $statusCode)",
            httpStatus = statusCode,
        )
        429 -> {
            val isDailyQuota = lower.contains("daily") ||
                lower.contains("insufficient_quota") ||
                lower.contains("billing") ||
                lower.contains("exceeded your current quota")
            NovelTranslationFailure(
                kind = if (isDailyQuota) NovelTranslationFailureKind.QUOTA else NovelTranslationFailureKind.RATE_LIMIT,
                message = if (isDailyQuota) "Provider quota exhausted (HTTP 429)" else "Rate limit exceeded (HTTP 429)",
                httpStatus = statusCode,
                retryAfterAt = retryAfterAt ?: (nowMs + 3_000L),
            )
        }
        in 500..599, 408 -> NovelTranslationFailure(
            kind = NovelTranslationFailureKind.TRANSIENT,
            message = "Temporary upstream error (HTTP $statusCode)",
            httpStatus = statusCode,
        )
        else -> NovelTranslationFailure(
            kind = NovelTranslationFailureKind.CONFIGURATION,
            message = "Provider rejected request (HTTP $statusCode)",
            httpStatus = statusCode,
        )
    }
}
