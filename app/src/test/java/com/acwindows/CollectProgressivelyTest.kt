package com.acwindows

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch

class CollectProgressivelyTest {

    private val release = CountDownLatch(1)
    private fun answer(name: String): () -> SourceReading = { SourceReading(name) }
    private val threeAnswers = listOf(answer("a"), answer("b"), answer("c"))
    private val updates = mutableListOf<Int>()

    private fun collect(
        readings: List<() -> SourceReading>, feeds: List<() -> List<ForecastRow>> = emptyList(), graceMs: Long = 5_000,
    ): Pair<Int, Int> = runBlocking {
        collectProgressively(
            readings, feeds, graceMs,
            assemble = { answered, rows -> answered.size to rows.size },
            onUpdate = { updates += it.first },
        )
    }

    @Test fun aHungSourceCannotHoldTheResultPastTheGracePeriod() {
        val hung = { release.await(); SourceReading("hung") }
        val startMs = System.nanoTime() / 1_000_000
        try {
            assertEquals(3 to 0, collect(threeAnswers + hung, graceMs = 100))
            val tookMs = System.nanoTime() / 1_000_000 - startMs
            assertTrue("took $tookMs ms", tookMs < 3_000)
        } finally {
            release.countDown()
        }
    }

    @Test fun nothingIsDrawnBeforeTheThirdAnswer() {
        assertEquals(3 to 1, collect(threeAnswers, feeds = listOf({ listOf(ForecastRow("2026-08-02T14:00")) })))
        assertTrue(updates.all { it == 3 })
    }

    @Test fun fewerSourcesThanTheFloorStillFinish() {
        assertEquals(2 to 0, collect(threeAnswers.take(2)))
    }
}
