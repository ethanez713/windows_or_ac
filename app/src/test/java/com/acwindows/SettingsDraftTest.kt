package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsDraftTest {
    private val context = RuntimeEnvironment.getApplication()
    private fun save(d: SettingsDraft) = d.save(context, AppConfig.load(context).comfort)

    @Test fun savingAnUntouchedScreenChangesNothing() {
        val before = AppConfig.load(context)
        save(SettingsDraft.load(context))
        val after = AppConfig.load(context)
        assertEquals(before.comfort, after.comfort)
        assertEquals(before.sourceWeights, after.sourceWeights)
    }

    @Test fun switchingUnitsBackAndForthNeverMovesASetting() {
        val before = AppConfig.load(context).comfort
        repeat(5) {
            save(SettingsDraft.load(context).withUnit(TempUnit.C))
            save(SettingsDraft.load(context).withUnit(TempUnit.F))
        }
        assertEquals(before, AppConfig.load(context).comfort)
    }

    @Test fun aNumberTypedInCelsiusIsStoredInFahrenheit() {
        val d = SettingsDraft.load(context).withUnit(TempUnit.C)
        save(d.copy(temp = d.temp.copy(zeroAbove = d.temp.zeroAbove.copy(text = "25,5"))))
        assertEquals(77.9, AppConfig.load(context).comfort.maxTempF, 1e-9)
    }

    @Test fun anEmptyOrUnreadableBoxKeepsWhatWasThere() {
        val before = AppConfig.load(context).comfort
        val d = SettingsDraft.load(context)
        save(d.copy(dew = d.dew.map { it.copy(text = "-") }, aqiFull = "", aqiZero = ".", rainFull = "x"))
        assertEquals(before, AppConfig.load(context).comfort)
    }

    @Test fun weightsKeepTheirDecimalsAndStayInRange() {
        val d = SettingsDraft.load(context)
        save(d.copy(weights = d.weights + mapOf("nws" to "1.5", "metno" to "99")))
        val weights = AppConfig.load(context).sourceWeights
        assertEquals(1.5, weights["nws"]!!, 0.0)
        assertEquals(10.0, weights["metno"]!!, 0.0)
    }

    @Test fun onlyFiniteNumbersAreNumbers() {
        assertEquals(-4.5, " -4,5 ".number()!!, 0.0)
        assertNull("NaN".number())
        assertNull("1e999".number())
    }
}
