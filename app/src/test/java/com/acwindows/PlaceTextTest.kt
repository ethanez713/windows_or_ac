package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaceTextTest {
    @Test fun aStateIsWrittenAsItsCode() {
        assertEquals("Springfield, MA", shortPlace("Springfield, Massachusetts"))
        assertEquals("Georgetown, DC", shortPlace("Georgetown, District of Columbia"))
    }

    @Test fun anythingElseIsLeftAlone() {
        listOf("New York", "Springfield, MA", "Lyon, Auvergne-Rhône-Alpes", "40.7128, -74.006").forEach { assertEquals(it, shortPlace(it)) }
    }
}
