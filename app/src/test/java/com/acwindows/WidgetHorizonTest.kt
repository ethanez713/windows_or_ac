package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetHorizonTest {
    @Test fun theFetchCoversTheFurthestLookingWidgetWithRoomToAge() {
        assertEquals(108, ForecastWidgetConfig.hoursToFetch(listOf(24, 96, 12)))
    }

    @Test fun aPreviewWithNoWidgetPlacedYetGetsTheDefaultHorizon() {
        assertEquals(36, ForecastWidgetConfig.hoursToFetch(emptyList()))
    }
}
