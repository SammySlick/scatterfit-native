package com.scatterbrain.scatterfit.data

import com.scatterbrain.scatterfit.core.Expenditure
import com.scatterbrain.scatterfit.core.ScoringSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** E1 integration: expenditure over a real week of AssembledDaily.
 *  Note 7700 / 7 = 1100, so 1 kg/week of weight change = 1,100 kcal/day. */
class ExpenditureCheckInTest {

    private val zone: ZoneId = ZoneId.of("Europe/London")

    private val week = listOf(
        "2026-11-16", "2026-11-17", "2026-11-18", "2026-11-19",
        "2026-11-20", "2026-11-21", "2026-11-22",
    )

    /** 80 kg, 178 cm, 35 - BMR lands near 1,700, below any full day's intake. */
    private fun settings() = ScoringSettings(
        weightTarget = 80.0, heightCm = 178, ageYears = 35, kcalTarget = 2400,
    )

    /** Weigh-ins on days 0, 3, 6 falling 0.05 kg/day = -0.35 kg/week. */
    private val losingWeights = mapOf(
        "2026-11-16" to 80.0, "2026-11-19" to 79.85, "2026-11-22" to 79.7,
    )

    private fun fixture(
        intakes: Map<String, Double> = week.associateWith { 2400.0 },
        weights: Map<String, Double> = losingWeights,
        burns: Map<String, Double> = week.associateWith { 3200.0 },
        meals: Map<String, List<MealEntry>> = emptyMap(),
    ): AssembledDaily = AssembledDaily(
        caloriesEaten = intakes,
        weight = weights,
        caloriesBurned = burns,
        meals = meals,
        zoneBounds = Zones.DEFAULT_ZONES,
        zone = zone,
    )

    private fun estimate(data: AssembledDaily) =
        GoalInsights.computeExpenditure(data, settings(), week)

    private fun at(hour: Int, minute: Int) = String.format("2026-11-18T%02d:%02d:00Z", hour, minute)

    @Test
    fun `losing 0_35 kg a week on 2400 kcal measures 2785 against a 3200 estimate`() {
        val e = estimate(fixture())
        assertEquals(-0.35, GoalInsights.weightTrendKgPerWeek(fixture(), week)!!, 0.0001)
        assertEquals(2785.0, e.measuredKcal!!, 0.5)
        assertEquals(3200.0, e.estimatedKcal!!, 0.001)
        assertEquals(-415.0, e.deltaKcal!!, 0.5)
        assertEquals(7, e.daysUsed)
        assertNull(e.reason)
    }

    @Test
    fun `a half-logged day is excluded rather than dragging expenditure down`() {
        // Wednesday holds only a coffee: 300 kcal, which reads as a huge deficit.
        val intakes = week.associateWith { 2400.0 }.toMutableMap().apply { put("2026-11-18", 300.0) }
        val e = estimate(fixture(intakes = intakes))
        assertEquals(6, e.daysUsed)
        assertEquals("2026-11-18", e.excludedDays.single().first)
        // Left in, the average intake would be ~2,100 and expenditure ~2,485 -
        // 300 kcal low, tightening every future target.
        assertEquals(2785.0, e.measuredKcal!!, 0.5)
    }

    @Test
    fun `a day whose entries stop at lunch is excluded on its times`() {
        val meals = mapOf(
            "2026-11-18" to listOf(
                MealEntry("Lunch", 1200.0, 60.0, 120.0, 40.0, "lunch", at(12, 30), "manual"),
                MealEntry("Snack", 1200.0, 60.0, 120.0, 40.0, "snack", at(12, 55), "manual"),
            ),
        )
        val e = estimate(fixture(meals = meals))
        assertEquals(6, e.daysUsed)
        assertEquals(Expenditure.PartialDay.EARLY_STOP, e.excludedDays.single().second)
    }

    @Test
    fun `an evening entry keeps the day`() {
        val meals = mapOf(
            "2026-11-18" to listOf(
                MealEntry("Dinner", 2400.0, 150.0, 200.0, 80.0, "dinner", at(20, 15), "manual"),
            ),
        )
        val e = estimate(fixture(meals = meals))
        assertEquals(7, e.daysUsed)
        assertTrue(e.excludedDays.isEmpty())
    }

    @Test
    fun `days logged in one batch with no real time are kept`() {
        val meals = week.associateWith {
            listOf(MealEntry("Everything", 2400.0, 150.0, 200.0, 80.0, "dinner", null, "manual"))
        }
        val e = estimate(fixture(meals = meals))
        assertEquals(0, e.excludedDays.size)
        assertEquals(7, e.daysUsed)
    }

    @Test
    fun `fewer than four usable days yields no measured figure and says why`() {
        val intakes = week.associateWith { 2400.0 }.toMutableMap().apply {
            put("2026-11-16", 0.0); put("2026-11-17", 0.0)
            put("2026-11-18", 0.0); put("2026-11-19", 0.0)
        }
        val e = estimate(fixture(intakes = intakes))
        assertNull(e.measuredKcal)
        assertEquals(3, e.daysUsed)
        assertTrue(e.reason!!, e.reason!!.contains("3 fully-logged days"))
    }

    @Test
    fun `no weigh-ins yields no measured figure even with a full diary`() {
        val e = estimate(fixture(weights = emptyMap()))
        assertNull(e.measuredKcal)
        assertTrue(e.reason!!.contains("weight trend"))
    }

    @Test
    fun `stable weight means measured expenditure equals average intake`() {
        val flat = mapOf("2026-11-16" to 80.0, "2026-11-19" to 80.0, "2026-11-22" to 80.0)
        val e = estimate(fixture(weights = flat))
        assertEquals(2400.0, e.measuredKcal!!, 0.5)
        assertEquals(-800.0, e.deltaKcal!!, 0.5)
    }

    @Test
    fun `no burn records means estimated is absent but measured still shows`() {
        val e = estimate(fixture(burns = emptyMap()))
        assertEquals(2785.0, e.measuredKcal!!, 0.5)
        assertNull(e.estimatedKcal)
        assertNull(e.deltaKcal)
    }

    @Test
    fun `expenditure drives no recommendation - E1 is display only`() {
        // Flat weight, so the pace rule does fire and produces a recommendation.
        val flat = mapOf("2026-11-16" to 80.0, "2026-11-19" to 80.0, "2026-11-22" to 80.0)
        val s = settings()
        // Same intake, same weight, wildly different burn records: the estimate
        // moves, the recommendation must not.
        val lowBurn = GoalInsights.weeklySummary(fixture(weights = flat, burns = week.associateWith { 2500.0 }), s, week)
        val highBurn = GoalInsights.weeklySummary(fixture(weights = flat, burns = week.associateWith { 3800.0 }), s, week)

        assertTrue("a recommendation should fire on a flat weight trend", lowBurn.recommendation != null)
        assertEquals(lowBurn.recommendation, highBurn.recommendation)
        // And the expenditure itself disagrees loudly, proving it was computed.
        assertEquals(
            -1300.0,
            (lowBurn.expenditure.measuredKcal!! - lowBurn.expenditure.estimatedKcal!!),
            0.5,
        )
        assertEquals(
            200.0,
            (highBurn.expenditure.measuredKcal!! - highBurn.expenditure.estimatedKcal!!),
            0.5,
        )
    }
}
