/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 License Section 4 & Section 5
 */

package moe.rukamori.archivetune.search

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SearchTrafficTest {
    private val refusal =
        Exception(
            "Client request(POST https://music.youtube.com/youtubei/v1/search) invalid: 403 . Text: \"<title>Sorry...</title> " +
                "your computer or network may be sending automated queries\"",
        )
    private var sent = 0

    private fun TestScope.traffic() =
        SearchTraffic(now = { testScheduler.currentTime }, isNetworkError = { it is IOException })

    private suspend fun SearchTraffic.ask(
        key: String,
        priority: SearchPriority = SearchPriority.USER,
        answer: Result<String> = Result.success("results of $key"),
    ) = run(key, priority, keep = { value: String -> value.isNotEmpty() }) {
        sent++
        delay(100)
        answer
    }

    @Test
    fun recognisesGoogleRefusalOnly() {
        assertTrue(SearchTraffic.isBlock(refusal))
        assertTrue(SearchTraffic.isBlock(Exception("wrapped", refusal)))
        assertTrue(SearchTraffic.isBlock(Exception("Client request(POST x) invalid: 429 . Text: \"\"")))
        assertFalse(SearchTraffic.isBlock(Exception("Client request(POST x) invalid: 403 . Text: \"login required\"")))
        assertFalse(SearchTraffic.isBlock(IOException("timeout")))
    }

    @Test
    fun sameSearchIsSentOnce() =
        runTest {
            val traffic = traffic()
            val answers = List(5) { async { traffic.ask("a").getOrThrow() } }.awaitAll()
            assertEquals(1, sent)
            assertEquals(setOf("results of a"), answers.toSet())
            traffic.ask("a")
            assertEquals(1, sent)
        }

    @Test
    fun emptyAnswerIsNotRemembered() =
        runTest {
            val traffic = traffic()
            traffic.ask("a", answer = Result.success(""))
            traffic.ask("a")
            assertEquals(2, sent)
        }

    @Test
    fun backgroundIsPacedAndLeavesRoomForThePerson() =
        runTest {
            val traffic = traffic()
            repeat(60) { launch { traffic.ask("bg$it", SearchPriority.BACKGROUND) } }
            advanceTimeBy(1_000)
            assertTrue("sent $sent", sent <= 17)
            val before = testScheduler.currentTime
            assertTrue(traffic.ask("user").isSuccess)
            assertEquals(100L, testScheduler.currentTime - before)
        }

    @Test
    fun refusalStopsEverythingButAnOccasionalUserSearch() =
        runTest {
            val traffic = traffic()
            assertTrue(traffic.ask("a", answer = Result.failure(refusal)).exceptionOrNull() is SearchBlockedException)
            assertTrue(traffic.ask("b", SearchPriority.BACKGROUND).isFailure)
            assertTrue(traffic.ask("c", SearchPriority.LIVE).isFailure)
            assertTrue(traffic.ask("d").isFailure)
            assertEquals(1, sent)
            delay(SearchTraffic.PROBE_SPACING_MS)
            assertTrue(traffic.ask("d").isSuccess)
            assertTrue(traffic.ask("e").isSuccess)
            assertEquals(3, sent)
        }

    @Test
    fun pauseGetsLongerWhenRefusedAgain() =
        runTest {
            val traffic = traffic()
            traffic.ask("a", answer = Result.failure(refusal))
            delay(SearchTraffic.PAUSES_MS[0] + 1)
            traffic.ask("a", answer = Result.failure(refusal))
            delay(SearchTraffic.PAUSES_MS[0] + 1)
            assertTrue(traffic.ask("b", SearchPriority.LIVE).isFailure)
            delay(SearchTraffic.PAUSES_MS[1])
            assertTrue(traffic.ask("b", SearchPriority.LIVE).isSuccess)
        }

    @Test
    fun olderResultsAreShownDuringARefusal() =
        runTest {
            val traffic = traffic()
            traffic.ask("a")
            delay(SearchTraffic.FRESH_MS + 1)
            assertEquals("results of a", traffic.ask("a", answer = Result.failure(refusal)).getOrNull())
            assertEquals("results of a", traffic.ask("a").getOrNull())
            assertEquals(2, sent)
        }

    @Test
    fun importWaitsForTheEndOfThePause() =
        runTest {
            val traffic = traffic()
            traffic.ask("a", answer = Result.failure(refusal))
            assertTrue(traffic.ask("song", SearchPriority.IMPORT).isSuccess)
            assertTrue(testScheduler.currentTime >= SearchTraffic.PAUSES_MS[0])
        }

    @Test
    fun oddAnswerIsAskedAgainButNotALostConnection() =
        runTest {
            val traffic = traffic()
            traffic.ask("a", answer = Result.failure(IllegalStateException("unknown layout")))
            assertEquals(2, sent)
            val offline = traffic.ask("b", answer = Result.failure(IOException("no route")))
            assertEquals(3, sent)
            assertEquals(SearchFailureKind.OFFLINE, traffic.kindOf(offline.exceptionOrNull()))
        }

    @Test
    fun personNeverWaitsForever() =
        runTest {
            val traffic = traffic()
            val result = traffic.run<String>("a", SearchPriority.USER, keep = { true }) { delay(10 * 60_000L); Result.success("late") }
            assertTrue(result.exceptionOrNull() is SearchTimeoutException)
            assertTrue(traffic.ask("a").isSuccess)
        }

    @Test
    fun suggestionsNeverWaitForever() =
        runTest {
            val traffic = traffic()
            val result = traffic.runUnmetered<String>("a", keep = { true }) { delay(10 * 60_000L); Result.success("late") }
            assertTrue(result.exceptionOrNull() is SearchTimeoutException)
        }
}
