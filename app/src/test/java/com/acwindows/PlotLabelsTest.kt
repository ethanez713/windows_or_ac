package com.acwindows

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The awkward days: every label stays inside the plot, off both curves, and off the other labels. */
class PlotLabelsTest {
    private val width = 391f
    private val height = 148f
    private val stroke = 2.6f
    private val measure: Measure = { text, _ -> text.length * 7f to 11f }

    private fun place(temps: List<Double?>, dews: List<Double?>, w: Float = width, h: Float = height): List<PlotLabel> {
        val plot = TempPlot(temps, dews, w, h, padPx = 18f, minSpan = 10.0)
        val levels = plot.levels(10, 24f)
        val labels = labelTemps(plot, levels, stroke, gapPx = 3f, insetPx = 4f, nameDew = true, measure = measure)
        val curves = plot.curve(temps) + plot.curve(dews)
        labels.forEachIndexed { i, l ->
            val b = l.box
            assertTrue("${l.text} leaves the plot: $b", b.left >= 0 && b.top >= 0 && b.right <= w && b.bottom <= h)
            curves.forEach { assertFalse("${l.text} is on a curve", b.meets(it.a, it.b, stroke / 2)) }
            labels.drop(i + 1).forEach { assertFalse("${l.text} is on ${it.text}", b.touches(it.box)) }
        }
        return labels
    }

    private fun List<PlotLabel>.texts(ink: Ink) = filter { it.ink == ink }.map { it.text }

    private fun ordinary(h: Int) = 70 + 13 * Math.sin((h - 9) / 24.0 * 2 * Math.PI)

    @Test fun anOrdinaryDayShowsBothExtremesOfBothCurvesAndItsScale() {
        val labels = place(List(24, ::ordinary), List(24) { 54 + 3 * Math.sin((it - 4) / 24.0 * 2 * Math.PI) })
        assertEquals(listOf("83°", "57°"), labels.texts(Ink.TEMP))
        assertEquals(listOf("dew 57°", "51°"), labels.texts(Ink.DEW))
        assertTrue(labels.texts(Ink.SCALE).containsAll(listOf("60°", "70°", "80°")))
    }

    @Test fun aFlatDayShowsEachReadingOnce() {
        val labels = place(List(24) { 60.0 }, List(24) { 58.0 })
        assertEquals(listOf("60°"), labels.texts(Ink.TEMP))
        assertEquals(listOf("dew 58°"), labels.texts(Ink.DEW))
    }

    @Test fun aDayBelowZeroKeepsItsSigns() {
        val labels = place(List(24) { ordinary(it) - 85 }, List(24) { -31.0 })
        assertEquals(listOf("-2°", "-28°"), labels.texts(Ink.TEMP))
        assertTrue(labels.texts(Ink.SCALE).toString(), labels.texts(Ink.SCALE).containsAll(listOf("-10°", "-20°")))
    }

    @Test fun aSpikeAtMidnightIsStillLabelledAtEitherEnd() {
        val spikeFirst = place(List(24) { if (it == 0) 95.0 else 60.0 }, List(24) { 50.0 })
        assertTrue(spikeFirst.first { it.text == "95°" }.box.left < 60f)
        val spikeLast = place(List(24) { if (it == 23) 95.0 else 60.0 }, List(24) { 50.0 })
        assertTrue(spikeLast.first { it.text == "95°" }.box.right > width - 60f)
    }

    @Test fun missingHoursBreakTheCurveAndKeepTheLabels() {
        val temps = List(24) { if (it in 8..13) null else ordinary(it) }
        val labels = place(temps, List(24) { if (it % 2 == 0) 52.0 + it / 4 else null })
        assertTrue(labels.texts(Ink.TEMP).size == 2)
        val pieces = TempPlot(temps, emptyList(), width, height, 18f, 10.0).curve(temps)
        assertTrue(pieces.none { it.from == 7 && it.to != 7 })
        assertTrue(pieces.none { it.from in 8..13 })
    }

    @Test fun aDayWithNoReadingsHasNothingToLabel() {
        assertEquals(emptyList<PlotLabel>(), place(List(24) { null }, List(24) { null }))
    }

    @Test fun curvesThatHugEachOtherAndZigzagStillGetClearLabels() {
        place(List(24) { 60.0 + it % 2 * 20 }, List(24) { 58.0 + it % 2 * 19 })
        place(List(96) { 60.0 + it * 0.3 }, List(96) { 59.0 + it * 0.3 })
        place(List(3) { 60.0 + it }, List(3) { 40.0 }, w = 150f, h = 60f)
    }

    @Test fun tagsSitOnTallBarsAndSpreadAboutThinOnes() {
        assertEquals(listOf(10f, 30f, 50f), tagCentres(listOf(10f, 30f, 50f), 12f))
        assertEquals(listOf(18f, 30f, 42f), tagCentres(listOf(24f, 30f, 36f), 12f))
    }

    @Test fun anUprightAtTheLeftEdgePushesScaleLabelsPastIt() {
        val now = Box(5f, 0f, 7f, 100f)
        val spots = PlotLabels(400f, 100f, 2f).apply { avoid(now) }
        val box = spots.claim(spots.beside(50f, 30f, 9f, 4f, clearOf = now))!!
        assertTrue(box.left > 7f && box.left < 40f)
    }

    @Test fun aScaleLabelKeptBelowItsLineTriesBothSidesFirst() {
        val spots = PlotLabels(400f, 100f, 2f)
        spots.avoid(Box(0f, 52f, 60f, 100f))
        val box = spots.claim(spots.beside(50f, 30f, 9f, 4f, belowFirst = true))!!
        assertTrue(box.top > 50f && box.left > 200f)
    }

    @Test fun scaleLabelMovesToTheRightWhenTheCurveHoldsTheLeft() {
        val plot = TempPlot(List(24) { if (it < 12) 70.0 else 90.0 }, List(24) { if (it < 12) 71.0 else 50.0 }, width, height, 18f, 10.0)
        val label = labelTemps(plot, listOf(70), stroke, 3f, 4f, nameDew = true, measure = measure).first { it.ink == Ink.SCALE }
        assertTrue(label.box.left > width / 2)
    }

    @Test fun gridlinesSpreadOutWhenTheyWouldCrowd() {
        val plot = TempPlot(listOf(-20.0, 110.0), emptyList(), width, 80f, 18f, 10.0)
        assertTrue(plot.levels(10, 24f).zipWithNext().all { (a, b) -> plot.y(a.toDouble()) - plot.y(b.toDouble()) >= 24f })
    }
}
