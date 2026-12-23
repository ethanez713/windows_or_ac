package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUiStateTest {

    private val hours = Forecast(points = listOf(ForecastPoint(time = "2026-08-02T14:00", score = 80.0)))
    private fun result(forecast: Forecast = Forecast(), confidence: Confidence = Confidence.HIGH, nearTerm: Forecast? = null) =
        AppState(Consensus(confidence = confidence), forecast, emptyList(), nearTerm)

    private val nothing = result(confidence = Confidence.NONE)
    private val shown = AppUiState().fetched(result(hours, nearTerm = hours), final = true, nowMs = 1)

    @Test fun aFirstFetchWithNoAnswersIsAnErrorNotAnEmptyForecast() {
        val ui = AppUiState().fetchStarted().fetched(nothing, final = true, nowMs = 1)
        assertNull(ui.state)
        assertNotNull(ui.error)
        assertFalse(ui.loading)
    }

    @Test fun retryingAfterAnErrorShowsLoadingAgain() {
        assertTrue(AppUiState().fetchFailed().fetchStarted().loading)
    }

    @Test fun aFailedRefreshKeepsTheDataAndSaysSo() {
        val ui = shown.fetchStarted().fetched(nothing, final = true, nowMs = 2)
        assertEquals(shown.state, ui.state)
        assertEquals(1, ui.updatedAtMs)
        assertNotNull(ui.error)
    }

    @Test fun theForecastStaysUntilItsReplacementArrives() {
        val ui = shown.fetchStarted().fetched(result(), final = false, nowMs = 2)
        assertEquals(hours, ui.state!!.forecast)
        assertEquals(hours, ui.state!!.nearTerm)
        assertTrue(ui.refreshing)
    }

    @Test fun aFinishedRefreshDropsAQuarterHourSeriesItCouldNotReplace() {
        assertNotNull(shown.fetched(result(hours), final = false, nowMs = 2).state!!.nearTerm)
        assertNull(shown.fetched(result(hours), final = true, nowMs = 2).state!!.nearTerm)
    }
}
