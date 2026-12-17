package com.example.data.provider

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs several stream resolvers concurrently and returns the best non-null result.
 *
 * Why this exists: most resolvers end in blocking OkHttp / NewPipe calls. A plain
 * `withTimeoutOrNull { withContext(IO) { blocking() } }` does NOT return at the deadline;
 * it waits for the blocking call to finish and then throws the (successful) result away.
 * On slow mobile networks this meant tracks that resolved in 9 s were discarded by a 6 s
 * timeout and the user saw "çalınamıyor". Here every candidate runs in a detached scope,
 * so the caller returns on time and slow losers are simply cancelled in the background.
 *
 * Candidates are listed in priority order. Once any candidate succeeds we wait at most
 * [graceMs] more for a higher-priority one, then return the best available.
 */
object StreamRace {

    private val resolverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun <T : Any> firstByPriority(
        totalTimeoutMs: Long,
        graceMs: Long = 0L,
        candidates: List<suspend () -> T?>,
        scope: CoroutineScope = resolverScope
    ): T? = withContext(Dispatchers.IO) {
        // Waiting happens on a real dispatcher so deadlines use wall-clock time.
        race(totalTimeoutMs, graceMs, candidates, scope)
    }

    private suspend fun <T : Any> race(
        totalTimeoutMs: Long,
        graceMs: Long,
        candidates: List<suspend () -> T?>,
        scope: CoroutineScope
    ): T? {
        if (candidates.isEmpty()) return null
        val n = candidates.size
        val channel = Channel<Pair<Int, T?>>(Channel.UNLIMITED)
        val jobs: List<Job> = candidates.mapIndexed { index, block ->
            scope.launch {
                val result = try {
                    block()
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
                channel.trySend(index to result)
            }
        }

        val results = arrayOfNulls<Any?>(n)
        val done = BooleanArray(n)
        var completed = 0
        val start = System.currentTimeMillis()
        val deadline = start + totalTimeoutMs
        var firstHitAt = -1L

        try {
            while (completed < n) {
                val now = System.currentTimeMillis()
                val waitUntil = if (firstHitAt >= 0) minOf(deadline, firstHitAt + graceMs) else deadline
                val remaining = waitUntil - now
                if (remaining <= 0) break
                val msg = withTimeoutOrNull(remaining) { channel.receive() } ?: break
                val (idx, value) = msg
                if (!done[idx]) {
                    done[idx] = true
                    results[idx] = value
                    completed++
                    if (value != null && firstHitAt < 0) firstHitAt = System.currentTimeMillis()
                }
                // Decisive when the best result so far has no unfinished higher-priority rival.
                for (i in 0 until n) {
                    if (!done[i]) break
                    if (results[i] != null) {
                        @Suppress("UNCHECKED_CAST")
                        return results[i] as T
                    }
                }
            }
            @Suppress("UNCHECKED_CAST")
            return results.firstOrNull { it != null } as T?
        } finally {
            jobs.forEach { it.cancel() }
            channel.close()
        }
    }

    /** Single resolver with a deadline that is honoured even if the resolver blocks. */
    suspend fun <T : Any> withDeadline(timeoutMs: Long, block: suspend () -> T?): T? =
        firstByPriority(totalTimeoutMs = timeoutMs, candidates = listOf(block))
}
