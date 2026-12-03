/*
 * Ported and adapted from Tadami (https://github.com/andarcanum/Tadami-Aniyomi-fork),
 * commit b62d33a47f9a3865450bf44dc52c58aeeba78791, licensed under the Apache License, Version 2.0.
 */
package eu.kanade.tachiyomi.extension.novel.translation

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap

/** Shared concurrency admission and cooldown gate keyed by provider/endpoint group (never secret keys). */
class NovelTranslationRequestGate(private val clock: () -> Long = System::currentTimeMillis) {
    private data class Admission(val active: Int = 0, val limit: Int = 1, val due: Long = 0L)

    private class Group {
        val admission = MutableStateFlow(Admission())
    }

    private val groups = ConcurrentHashMap<String, Group>()

    fun configure(key: String, limit: Int) {
        val group = groups.getOrPut(key) { Group() }
        synchronized(group) {
            group.admission.value = group.admission.value.copy(limit = limit.coerceIn(1, 32))
        }
    }

    fun defer(key: String, due: Long) {
        val group = groups.getOrPut(key) { Group() }
        synchronized(group) {
            group.admission.value = group.admission.value.copy(due = maxOf(due, group.admission.value.due))
        }
    }

    fun cooldownRemainingMs(key: String): Long {
        val due = groups[key]?.admission?.value?.due ?: return 0L
        return (due - clock()).coerceAtLeast(0L)
    }

    fun clear() {
        groups.clear()
    }

    suspend fun <T> execute(key: String, block: suspend () -> T): T {
        val group = groups.getOrPut(key) { Group() }
        while (true) {
            currentCoroutineContext().ensureActive()
            val acquired = synchronized(group) {
                val state = group.admission.value
                if (state.due > clock()) {
                    throw NovelTranslationAttemptException(
                        NovelTranslationFailure(
                            kind = NovelTranslationFailureKind.WAITING,
                            message = "Provider is cooling down after a temporary failure",
                            retryAfterAt = state.due,
                            attempted = false,
                        ),
                    )
                }
                if (state.active < state.limit) {
                    group.admission.value = state.copy(active = state.active + 1)
                    true
                } else {
                    false
                }
            }
            if (acquired) break
            group.admission.first { it.active < it.limit || it.due > clock() }
        }
        try {
            currentCoroutineContext().ensureActive()
            return block()
        } finally {
            synchronized(group) {
                val state = group.admission.value
                group.admission.value = state.copy(active = (state.active - 1).coerceAtLeast(0))
            }
        }
    }
}
