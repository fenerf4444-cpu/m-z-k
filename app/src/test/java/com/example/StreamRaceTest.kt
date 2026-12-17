package com.example

import com.example.data.provider.StreamRace
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamRaceTest {

    @Test
    fun returnsFastestSuccessWhenHigherPriorityFails() = runBlocking {
        val result = StreamRace.firstByPriority(
            totalTimeoutMs = 2_000L,
            candidates = listOf<suspend () -> String?>(
                { delay(50); null },
                { delay(100); "second" },
                { delay(1_500); "third" }
            )
        )
        assertEquals("second", result)
    }

    @Test
    fun prefersHigherPriorityWithinGraceWindow() = runBlocking {
        val result = StreamRace.firstByPriority(
            totalTimeoutMs = 2_000L,
            graceMs = 500L,
            candidates = listOf<suspend () -> String?>(
                { delay(200); "youtube" },
                { delay(20); "soundcloud" }
            )
        )
        assertEquals("youtube", result)
    }

    @Test
    fun fallsBackToLowerPriorityAfterGraceWindow() = runBlocking {
        val result = StreamRace.firstByPriority(
            totalTimeoutMs = 3_000L,
            graceMs = 100L,
            candidates = listOf<suspend () -> String?>(
                { delay(2_000); "slow" },
                { delay(20); "fast" }
            )
        )
        assertEquals("fast", result)
    }

    @Test
    fun deadlineIsHonouredEvenWhenCandidateBlocks() = runBlocking {
        val start = System.currentTimeMillis()
        val result = StreamRace.withDeadline(300L) {
            @Suppress("BlockingMethodInNonBlockingContext")
            Thread.sleep(2_000)
            "too late"
        }
        val elapsed = System.currentTimeMillis() - start
        assertNull(result)
        assertTrue("returned after $elapsed ms", elapsed < 1_500L)
    }

    @Test
    fun exceptionsCountAsMisses() = runBlocking {
        val result = StreamRace.firstByPriority(
            totalTimeoutMs = 1_000L,
            candidates = listOf<suspend () -> String?>(
                { error("boom") },
                { "ok" }
            )
        )
        assertEquals("ok", result)
    }

    @Test
    fun emptyCandidatesReturnNull() = runBlocking {
        assertNull(StreamRace.firstByPriority<String>(totalTimeoutMs = 100L, candidates = emptyList()))
    }
}
