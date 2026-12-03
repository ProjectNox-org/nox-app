/*
 * Ported and adapted from Tadami (https://github.com/andarcanum/Tadami-Aniyomi-fork),
 * commit b62d33a47f9a3865450bf44dc52c58aeeba78791, licensed under the Apache License, Version 2.0.
 */
package eu.kanade.tachiyomi.extension.novel.translation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

enum class NovelTranslationPassState { COMPLETE, WAITING, PAUSED, FAILED }

data class NovelTranslationPassResult(
    val fragments: List<NovelTranslationFragment>,
    val state: NovelTranslationPassState,
    val nextAttemptAt: Long?,
    val failure: NovelTranslationFailure?,
)

class NovelTranslationChunkExecutor(
    private val retryPolicy: NovelTranslationRetryPolicy = NovelTranslationRetryPolicy(),
    private val clock: () -> Long = System::currentTimeMillis,
    private val nextAttemptAt: (NovelTranslationFailure, Int, Long, Long) -> Long? = retryPolicy::nextAttemptAt,
) {
    suspend fun execute(
        fragments: List<NovelTranslationFragment>,
        maxBatchSize: Int,
        maxRequestChars: Int,
        concurrency: Int,
        beforeRequest: suspend () -> Boolean = { true },
        request: suspend (List<String>) -> List<String?>?,
        checkpoint: suspend (List<NovelTranslationFragment>) -> Unit = {},
        requestFragments: (suspend (List<NovelTranslationFragment>) -> List<String?>?)? = null,
    ): NovelTranslationPassResult {
        require(fragments.map { it.id }.distinct().size == fragments.size)
        val updated = fragments.associateBy { it.id }.toMutableMap()
        val batches = NovelTranslationFragmentPlanner.batches(fragments, clock(), maxBatchSize, maxRequestChars)
        if (batches.isEmpty() && fragments.any { !it.isComplete }) {
            val sorted = updated.values.sortedBy { it.id }
            return NovelTranslationPassResult(
                fragments = sorted,
                state = NovelTranslationPassState.WAITING,
                nextAttemptAt = sorted.filter { !it.isComplete && it.nextAttemptAt > 0 }.minOfOrNull { it.nextAttemptAt },
                failure = sorted.firstNotNullOfOrNull { it.failure },
            )
        }
        val next = AtomicInteger(0)
        val fatal = AtomicReference<NovelTranslationFailure?>(null)
        val paused = AtomicBoolean(false)
        val writer = Mutex()

        coroutineScope {
            List(minOf(concurrency.coerceIn(1, 32), batches.size.coerceAtLeast(1))) {
                async {
                    while (fatal.get() == null && !paused.get()) {
                        val index = next.getAndIncrement()
                        val batch = batches.getOrNull(index) ?: break
                        if (!beforeRequest()) {
                            paused.set(true)
                            break
                        }
                        var failure: NovelTranslationFailure? = null
                        val response = try {
                            if (requestFragments != null) {
                                requestFragments(batch)
                            } else {
                                request(batch.map { it.sourceText })
                            }
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: NovelTranslationAttemptException) {
                            failure = error.failure
                            null
                        }
                        val validResponse = response?.takeIf { it.size == batch.size }
                        if (failure == null && (validResponse == null || validResponse.any { it.isNullOrBlank() })) {
                            failure = NovelTranslationFailure(
                                kind = NovelTranslationFailureKind.INVALID_RESPONSE,
                                message = "Provider response has missing or invalid text blocks",
                            )
                        }
                        val now = clock()
                        val changes = batch.mapIndexed { localIndex, fragment ->
                            val text = validResponse?.get(localIndex)?.takeIf { !it.isNullOrBlank() }
                            val attempts = fragment.attempts + if (failure?.attempted != false) 1 else 0
                            if (text != null) {
                                fragment.copy(
                                    translatedText = text,
                                    attempts = attempts,
                                    failure = null,
                                    nextAttemptAt = 0L,
                                )
                            } else {
                                val reason = requireNotNull(failure)
                                val started = fragment.firstFailureAt ?: now
                                val due = nextAttemptAt(reason, attempts, started, now)
                                if (due == null) fatal.compareAndSet(null, reason)
                                fragment.copy(
                                    attempts = attempts,
                                    firstFailureAt = if (reason.attempted) started else fragment.firstFailureAt,
                                    nextAttemptAt = due ?: 0L,
                                    failure = reason,
                                )
                            }
                        }
                        writer.withLock {
                            checkpoint(changes)
                            changes.forEach { updated[it.id] = it }
                        }
                    }
                }
            }.awaitAll()
        }

        val result = updated.values.sortedBy { it.id }
        val state = when {
            result.all { it.isComplete } -> NovelTranslationPassState.COMPLETE
            fatal.get() != null -> NovelTranslationPassState.FAILED
            paused.get() -> NovelTranslationPassState.PAUSED
            else -> NovelTranslationPassState.WAITING
        }
        return NovelTranslationPassResult(
            fragments = result,
            state = state,
            nextAttemptAt = result.filter { !it.isComplete && it.nextAttemptAt > 0 }.minOfOrNull { it.nextAttemptAt },
            failure = fatal.get() ?: result.firstNotNullOfOrNull { it.failure },
        )
    }
}
