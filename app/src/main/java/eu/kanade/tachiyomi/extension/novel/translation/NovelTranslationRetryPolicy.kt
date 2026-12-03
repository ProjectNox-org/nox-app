/*
 * Ported and adapted from Tadami (https://github.com/andarcanum/Tadami-Aniyomi-fork),
 * commit b62d33a47f9a3865450bf44dc52c58aeeba78791, licensed under the Apache License, Version 2.0.
 */
package eu.kanade.tachiyomi.extension.novel.translation

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Deterministic backoff and repair budget policy. Computes due timestamps without sleeping. */
class NovelTranslationRetryPolicy(
    private val maxAttempts: Int = 8,
    private val repairAttempts: Int = 3,
    private val maxRecoveryMs: Long = 10 * 60_000L,
    private val jitter: () -> Double = { Random.nextDouble() },
) {
    fun nextAttemptAt(
        failure: NovelTranslationFailure,
        attempts: Int,
        firstFailureAt: Long,
        now: Long,
    ): Long? {
        if (failure.kind == NovelTranslationFailureKind.WAITING && attempts == 0 && !failure.attempted) {
            return max(safeAdd(now, 1_000L), failure.retryAfterAt ?: now)
        }
        val attemptLimit = when (failure.kind) {
            NovelTranslationFailureKind.TRANSIENT,
            NovelTranslationFailureKind.RATE_LIMIT,
            NovelTranslationFailureKind.WAITING,
            -> maxAttempts
            NovelTranslationFailureKind.TRUNCATED,
            NovelTranslationFailureKind.INVALID_RESPONSE,
            -> repairAttempts
            else -> return null
        }
        if (attempts >= attemptLimit) return null
        val deadline = safeAdd(firstFailureAt, maxRecoveryMs)
        if (now >= deadline) return null
        val exponent = (attempts - 1).coerceIn(0, 5)
        val base = min(60_000L, 2_000L * (1L shl exponent))
        val waitMs = (base * (0.5 + jitter().coerceIn(0.0, 1.0) * 0.5)).toLong()
        val next = max(safeAdd(now, waitMs), failure.retryAfterAt ?: 0L)
        return next.takeIf { it < deadline }
    }

    private fun safeAdd(value: Long, delta: Long): Long =
        if (value > Long.MAX_VALUE - delta) Long.MAX_VALUE else value + delta
}
