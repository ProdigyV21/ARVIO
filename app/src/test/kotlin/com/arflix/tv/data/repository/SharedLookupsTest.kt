package com.arflix.tv.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SharedLookupsTest {

    @Test fun `callers during a request share it, and its answer is kept for a while`() = runTest {
        var now = 0L
        var requests = 0
        val lookups = SharedLookup<String>(backgroundScope, clock = { now }) { 1_000L }
        val answer = CompletableDeferred<String>()
        val request: suspend () -> String = { requests++; answer.await() }

        val first = async { lookups.lookup("a", request).await() }
        val second = async { lookups.lookup("a", request).await() }
        runCurrent()
        answer.complete("subs")

        assertEquals("subs", first.await())
        assertEquals("subs", second.await())
        now = 999L
        assertEquals("subs", lookups.lookup("a", request).await())
        assertEquals(1, requests)

        now = 1_000L
        lookups.lookup("a", request).await()
        assertEquals(2, requests)
    }

    @Test fun `a caller that gives up leaves the request running for the next one`() = runTest {
        var requests = 0
        val lookups = SharedLookup<String>(backgroundScope, clock = { 0L }) { 1_000L }
        val request: suspend () -> String = { requests++; delay(500); "subs" }

        val impatient = launch { lookups.lookup("a", request).await() }
        runCurrent()
        impatient.cancel()

        assertEquals("subs", lookups.lookup("a", request).await())
        assertEquals(1, requests)
    }

    @Test fun `a second collector takes over a running search`() = runTest {
        var searches = 0
        val shared = SharedSearches<Int>(backgroundScope, lingerMs = 3_000L)
        val search = { flow { searches++; emit(1); delay(1_000); emit(2); delay(1_000); emit(3) } }

        val details = launch { shared.join("title", search).collect {} }
        advanceTimeBy(1_500)
        details.cancel()
        runCurrent()
        // The next screen asks a moment later and gets what was found so far straight away.
        advanceTimeBy(200)
        val seen = shared.join("title", search).toList()

        assertEquals(listOf(2, 3), seen)
        assertEquals(1, searches)
    }

    @Test fun `a search nobody takes over stops`() = runTest {
        var finished = false
        val shared = SharedSearches<Int>(backgroundScope, lingerMs = 3_000L)
        val search = { flow { emit(1); delay(10_000); finished = true; emit(2) } }

        assertEquals(1, shared.join("title", search).first())
        advanceTimeBy(20_000)

        assertFalse(finished)
    }

    @Test fun `a finished search is not replayed and a failing one reports its error`() = runTest {
        var searches = 0
        val shared = SharedSearches<Int>(backgroundScope, lingerMs = 3_000L)
        repeat(2) { assertEquals(listOf(7), shared.join("a") { flow { searches++; emit(7) } }.toList()) }
        assertEquals(2, searches)

        val failure = runCatching {
            shared.join("b") { flow<Int> { throw IllegalStateException("no network") } }.toList()
        }
        assertTrue(failure.exceptionOrNull() is IllegalStateException)
    }
}
