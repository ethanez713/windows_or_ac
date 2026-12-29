package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceTextTest {
    private fun trouble(source: String, error: String) = troubleOf(SourceReading(source, ok = false, error = error))

    @Test fun aRejectedKeyIsToldApartFromARefusal() {
        assertEquals(Trouble.KEY to "key rejected", trouble("tomorrowio", "HTTP 401"))
        assertEquals(Trouble.FAULT to "HTTP 403", trouble("metno", "HTTP 403"))
    }

    @Test fun aPlaceASourceDoesNotServeIsNotAFault() =
        assertEquals(Trouble.NOT_COVERED, trouble("nws", "HTTP 404").first)

    @Test fun anUnknownErrorIsShownAsItCame() = assertEquals(Trouble.FAULT to "odd thing", trouble("nws", "odd thing"))

    @Test fun theOutlierIsTheFurthestEitherWay() {
        val readings = listOf(SourceReading("a", tempF = 75.0), SourceReading("b", tempF = 60.0), SourceReading("c", ok = false, tempF = 0.0))
        val (reading, off) = outlier(readings, 72.0)!!
        assertEquals("b", reading.source)
        assertEquals(-12.0, off, 0.0)
    }
}
