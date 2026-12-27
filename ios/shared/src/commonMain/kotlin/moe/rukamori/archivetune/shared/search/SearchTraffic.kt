/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Who is waiting for a search. [reserve] is how many searches must stay available for more
 * important callers before this one may run.
 */
enum class SearchPriority(
    val reserve: Double,
) {
    /** The person asked for it: never waits for the budget. */
    USER(0.0),

    /** Results shown while typing. */
    LIVE(8.0),

    /** Refinements nobody is waiting for (album versions, view counts, artwork). */
    BACKGROUND(14.0),

    /** Playlist imports: slow, but a song must not be lost because YouTube paused searches. */
    IMPORT(10.0),
}

enum class SearchFailureKind {
    OFFLINE,
    BLOCKED,
    OTHER,
}

class SearchBlockedException(
    cause: Throwable? = null,
) : Exception("YouTube is temporarily refusing searches from this network", cause)

class SearchTimeoutException : Exception("The search took too long")

/**
 * The single door to YouTube's search endpoint. Google answers a burst of searches with a 403
 * "automated queries" page that then hits every search of the network, so this class keeps the
 * app under that limit: results are remembered, identical searches are sent once, background work
 * is paced, and after a refusal everything but an occasional user search stops until it is over.
 *
 * Pure Kotlin: the Android copy (search/SearchTraffic.kt) only differs by its package.
 */
class SearchTraffic(
    private val now: () -> Long,
    private val isNetworkError: (Throwable) -> Boolean,
) {
    private class Entry(
        val value: Any,
        val storedAt: Long,
    )

    private class Gate {
        val mutex = Mutex()
        var users = 0
    }

    private val lock = Mutex()
    private val entries = LinkedHashMap<String, Entry>()
    private val gates = HashMap<String, Gate>()

    private var tokens = CAPACITY
    private var refilledAt = now()
    private var blockedUntil = 0L
    private var lastBlockAt = Long.MIN_VALUE
    private var nextProbeAt = 0L
    private var strikes = 0

    suspend fun <T : Any> run(
        key: String,
        priority: SearchPriority,
        keep: (T) -> Boolean,
        fetch: suspend () -> Result<T>,
    ): Result<T> {
        cached<T>(key, FRESH_MS)?.let { return Result.success(it) }
        admit(priority)?.let { refusal -> return staleOr(key, refusal) }
        return gated(key) {
            cached<T>(key, FRESH_MS)?.let { return@gated Result.success(it) }
            val startedAt = now()
            val result =
                if (priority == SearchPriority.USER) {
                    withTimeoutOrNull(USER_TIMEOUT_MS) { attempt(fetch) } ?: Result.failure(SearchTimeoutException())
                } else {
                    attempt(fetch)
                }
            currentCoroutineContext().ensureActive()
            result.fold(
                onSuccess = { value ->
                    noteSuccess(startedAt)
                    if (keep(value)) store(key, value)
                    result
                },
                onFailure = { error ->
                    if (isBlock(error)) {
                        noteBlock()
                        staleOr(key, SearchBlockedException(error))
                    } else {
                        staleOr(key, error)
                    }
                },
            )
        }
    }

    /**
     * For the suggestions endpoint: remembered and sent once, but outside the search budget because
     * a refusal of searches does not touch it. Bounded, because nothing else is on screen while the
     * person waits for it.
     */
    suspend fun <T : Any> runUnmetered(
        key: String,
        keep: (T) -> Boolean,
        fetch: suspend () -> Result<T>,
    ): Result<T> {
        cached<T>(key, FRESH_MS)?.let { return Result.success(it) }
        return gated(key) {
            cached<T>(key, FRESH_MS)?.let { return@gated Result.success(it) }
            val result =
                withTimeoutOrNull(UNMETERED_TIMEOUT_MS) { attempt(fetch, retryDelayMs = 300L) }
                    ?: Result.failure(SearchTimeoutException())
            currentCoroutineContext().ensureActive()
            result.onSuccess { if (keep(it)) store(key, it) }
            result.fold(onSuccess = { result }, onFailure = { staleOr(key, it) })
        }
    }

    fun kindOf(error: Throwable?): SearchFailureKind =
        when {
            error == null -> SearchFailureKind.OTHER
            isBlock(error) -> SearchFailureKind.BLOCKED
            causesOf(error).any { it is SearchTimeoutException || isNetworkError(it) } -> SearchFailureKind.OFFLINE
            else -> SearchFailureKind.OTHER
        }

    private suspend fun <T : Any> attempt(
        fetch: suspend () -> Result<T>,
        retries: Int = 1,
        retryDelayMs: Long = 500L,
    ): Result<T> {
        var left = retries
        while (true) {
            val result = fetch()
            val error = result.exceptionOrNull() ?: return result
            if (error is CancellationException) throw error
            if (left <= 0 || isBlock(error) || kindOf(error) == SearchFailureKind.OFFLINE) return result
            left--
            delay(retryDelayMs)
        }
    }

    /** Waits for this caller's turn, or returns why it must not search now. */
    private suspend fun admit(priority: SearchPriority): SearchBlockedException? {
        val startedAt = now()
        while (true) {
            val waitMs =
                lock.withLock {
                    val time = now()
                    if (blockedUntil > time) {
                        when (priority) {
                            SearchPriority.USER -> {
                                if (time < nextProbeAt) return SearchBlockedException()
                                nextProbeAt = time + PROBE_SPACING_MS
                                return null
                            }

                            SearchPriority.IMPORT -> {
                                if (time - startedAt > IMPORT_PATIENCE_MS) return SearchBlockedException()
                                (blockedUntil - time).coerceIn(MIN_WAIT_MS, 5_000L)
                            }

                            SearchPriority.LIVE, SearchPriority.BACKGROUND -> {
                                return SearchBlockedException()
                            }
                        }
                    } else {
                        refill(time)
                        if (priority == SearchPriority.USER || tokens >= priority.reserve + 1) {
                            tokens = (tokens - 1).coerceAtLeast(-CAPACITY / 2)
                            return null
                        }
                        ((priority.reserve + 1 - tokens) / REFILL_PER_MS).toLong().coerceAtLeast(MIN_WAIT_MS)
                    }
                }
            delay(waitMs)
        }
    }

    private fun refill(time: Long) {
        val elapsed = (time - refilledAt).coerceAtLeast(0L)
        tokens = (tokens + elapsed * REFILL_PER_MS).coerceAtMost(CAPACITY)
        refilledAt = time
    }

    private suspend fun noteSuccess(startedAt: Long) =
        lock.withLock {
            // An answer to a search sent before the refusal says nothing about the refusal.
            if (startedAt >= lastBlockAt) blockedUntil = 0L
        }

    private suspend fun noteBlock() =
        lock.withLock {
            val time = now()
            if (lastBlockAt != Long.MIN_VALUE && time - lastBlockAt > FORGET_STRIKES_MS) strikes = 0
            lastBlockAt = time
            nextProbeAt = time + PROBE_SPACING_MS
            if (blockedUntil > time) return@withLock
            blockedUntil = time + PAUSES_MS[strikes.coerceAtMost(PAUSES_MS.lastIndex)]
            strikes++
            tokens = tokens.coerceAtMost(0.0)
            refilledAt = blockedUntil
        }

    private suspend fun <T> gated(
        key: String,
        block: suspend () -> Result<T>,
    ): Result<T> {
        val gate =
            lock.withLock {
                gates.getOrPut(key) { Gate() }.also { it.users++ }
            }
        try {
            return gate.mutex.withLock { block() }
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    gate.users--
                    if (gate.users == 0) gates.remove(key)
                }
            }
        }
    }

    private suspend fun <T : Any> staleOr(
        key: String,
        error: Throwable,
    ): Result<T> = cached<T>(key, STALE_MS)?.let { Result.success(it) } ?: Result.failure(error)

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(
        key: String,
        maxAgeMs: Long,
    ): T? =
        lock.withLock {
            val entry = entries[key] ?: return@withLock null
            if (now() - entry.storedAt > maxAgeMs) return@withLock null
            entries.remove(key)
            entries[key] = entry
            entry.value as T
        }

    private suspend fun store(
        key: String,
        value: Any,
    ) = lock.withLock {
        entries.remove(key)
        entries[key] = Entry(value, now())
        while (entries.size > MAX_ENTRIES) {
            val eldest = entries.keys.firstOrNull() ?: break
            entries.remove(eldest)
        }
    }

    companion object {
        const val CAPACITY = 30.0

        /** 40 paced searches a minute. */
        const val REFILL_PER_MS = 40.0 / 60_000.0
        const val PROBE_SPACING_MS = 10_000L
        val PAUSES_MS = longArrayOf(60_000L, 180_000L, 600_000L, 1_800_000L)
        const val FRESH_MS = 10 * 60_000L
        const val STALE_MS = 24 * 60 * 60_000L
        private const val FORGET_STRIKES_MS = 60 * 60_000L
        private const val IMPORT_PATIENCE_MS = 5 * 60_000L
        private const val USER_TIMEOUT_MS = 20_000L
        private const val UNMETERED_TIMEOUT_MS = 15_000L
        private const val MIN_WAIT_MS = 50L
        private const val MAX_ENTRIES = 80

        /** True for Google's "automated queries" page and its variants, not for an ordinary 403. */
        fun isBlock(error: Throwable): Boolean =
            causesOf(error).any { it is SearchBlockedException || isBlockMessage(it.message.orEmpty()) }

        private fun causesOf(error: Throwable): List<Throwable> = generateSequence(error) { it.cause }.take(6).toList()

        fun isBlockMessage(message: String): Boolean {
            if (message.contains("invalid: 429")) return true
            return BLOCK_MARKERS.any { message.contains(it, ignoreCase = true) }
        }

        private val BLOCK_MARKERS =
            listOf("automated queries", "unusual traffic", "<title>Sorry...", "google.com/sorry", "RESOURCE_EXHAUSTED")
    }
}
