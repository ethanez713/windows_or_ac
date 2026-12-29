package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

class ConditionTest {
    private val c = Comfort()

    private fun condition(temp: Double, dew: Double, aqi: Int = 20, rain: Double = 0.0, thunder: Double = 0.0) = conditionOf(
        ForecastPoint(
            time = "2026-07-04T14:00", score = Score.windowScore(c, temp, dew, aqi, rain), tempF = temp, dewPointF = dew, aqi = aqi,
            precipProb = rain, thunderProb = thunder,
        ), c,
    )

    @Test fun eachReasonAnHourIsClosedHasItsOwnCondition() {
        assertEquals(Condition.OPEN, condition(68.0, 50.0))
        assertEquals(Condition.HOT, condition(98.0, 50.0))
        assertEquals(Condition.HUMID, condition(70.0, 74.0))
        assertEquals(Condition.SMOKY, condition(68.0, 50.0, aqi = 190))
        assertEquals(Condition.RAIN, condition(68.0, 50.0, rain = 100.0))
        assertEquals(Condition.STORM, condition(68.0, 50.0, rain = 100.0, thunder = 90.0))
    }

    @Test fun aWinterHourIsColdHoweverDryItIs() = assertEquals(Condition.COLD, condition(12.0, -15.0))
}
