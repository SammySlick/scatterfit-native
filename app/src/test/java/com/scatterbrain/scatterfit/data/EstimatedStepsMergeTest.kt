package com.scatterbrain.scatterfit.data

import com.scatterbrain.scatterfit.core.MetricId
import com.scatterbrain.scatterfit.core.MetricRegistry
import com.scatterbrain.scatterfit.ui.StoreDailySource
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * Hand-entered steps must reach every surface, not just the My Day card.
 *
 * Sam, 2026-12-11: "On the metric tab, estimated steps/manual entry steps are not
 * counted." The old tests in EstimatedStepsTest added the two numbers up THEMSELVES
 * and asserted the sum, so they passed while the app was showing the device count
 * alone — the test knew about the addition and the chart did not. These go through
 * mergeEstimatedStepsIntoDaily and then through the chart's own series builder, so
 * the assertion is on the number the chart actually draws.
 */
class EstimatedStepsMergeTest {

    private val day = "2026-12-11"
    private val zone = ZoneId.of("Europe/London")

    private fun daily(
        steps: Map<String, Double> = emptyMap(),
        protein: Map<String, Double> = emptyMap(),
    ) = AssembledDaily(
        steps = steps,
        protein = protein,
        zoneBounds = Zones.DEFAULT_ZONES,
        zone = zone,
    )

    @Test
    fun `estimate is added to the device count for that day`() {
        val merged = Daily.mergeEstimatedStepsIntoDaily(
            daily(steps = mapOf(day to 8_390.0)),
            mapOf(day to 4_000),
        )
        assertEquals(12_390.0, merged.steps.getValue(day), 0.001)
    }

    @Test
    fun `a day with no device steps still gets its estimate`() {
        // Phone left at home: Health Connect has nothing for the day, and the only
        // evidence of the walk is the entry. A day absent from the map is exactly
        // what the chart drew as a gap, so the key has to be created.
        val merged = Daily.mergeEstimatedStepsIntoDaily(daily(), mapOf(day to 5_200))
        assertEquals(5_200.0, merged.steps.getValue(day), 0.001)
    }

    @Test
    fun `zero and negative entries change nothing`() {
        val base = daily(steps = mapOf(day to 1_000.0))
        assertSame(base, Daily.mergeEstimatedStepsIntoDaily(base, mapOf(day to 0)))
        assertSame(base, Daily.mergeEstimatedStepsIntoDaily(base, mapOf(day to -400)))
        assertSame(base, Daily.mergeEstimatedStepsIntoDaily(base, emptyMap()))
    }

    @Test
    fun `other metrics are untouched`() {
        val base = daily(steps = mapOf(day to 1_000.0), protein = mapOf(day to 140.0))
        val merged = Daily.mergeEstimatedStepsIntoDaily(base, mapOf(day to 2_000))
        assertNotSame(base, merged)
        assertEquals(140.0, merged.protein.getValue(day), 0.001)
        assertEquals(1.0, merged.steps.size.toDouble(), 0.0)
    }

    @Test
    fun `the steps chart draws the estimate, not the device count`() {
        // THE BUG, pinned. Both the Metrix list and the metric page read their series
        // from DailyRepository.daily via StoreDailySource, so this is the number Sam
        // saw as missing.
        val stepsDef = MetricRegistry.TABS.single { it.id == MetricId.STEPS }
        val merged = Daily.mergeEstimatedStepsIntoDaily(
            daily(steps = mapOf(day to 8_000.0)),
            mapOf(day to 3_000),
        )
        val series = StoreDailySource.fromDaily(merged, stepsDef.valueFrom, zone = zone)
            .series(listOf(day))
        assertEquals(1, series.size)
        assertEquals(11_000.0, series.single().value!!, 0.001)
    }

    @Test
    fun `merging twice does not stack, because the repository keeps the base apart`() {
        // DailyRepository.setEstimatedStepTotals replaces its own totals and
        // republishes from the BASE daily. Feeding the published value back in is what
        // would double count, so this documents the invariant the repository relies on.
        val base = daily(steps = mapOf(day to 8_000.0))
        val once = Daily.mergeEstimatedStepsIntoDaily(base, mapOf(day to 3_000))
        val edited = Daily.mergeEstimatedStepsIntoDaily(base, mapOf(day to 2_500))
        assertEquals(11_000.0, once.steps.getValue(day), 0.001)
        assertEquals(10_500.0, edited.steps.getValue(day), 0.001)
    }
}
