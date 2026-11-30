package com.scatterbrain.scatterfit.core

import com.scatterbrain.scatterfit.core.Expenditure.PartialDay
import com.scatterbrain.scatterfit.core.Expenditure.partialDayReason
import com.scatterbrain.scatterfit.core.Expenditure.measured
import com.scatterbrain.scatterfit.core.Expenditure.median
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** E1 — measured expenditure from energy balance. Pure maths, no clock. */
class ExpenditureTest {

    // ---------- the headline arithmetic ----------

    @Test
    fun `losing half a kilo a week on 2400 kcal means expenditure is 2950`() {
        // 0.5 kg x 7700 / 7 = 550 kcal/day deficit.
        assertEquals(2950.0, measured(2400.0, -0.5)!!, 0.001)
    }

    @Test
    fun `gaining half a kilo a week on 2400 kcal means expenditure is 1850`() {
        // 2,400 eaten, 550/day going into tissue, so only 1,850 is being burned.
        assertEquals(1850.0, measured(2400.0, 0.5)!!, 0.001)
    }

    @Test
    fun `stable weight means expenditure equals intake exactly`() {
        assertEquals(2400.0, measured(2400.0, 0.0)!!, 0.001)
    }

    @Test
    fun `gain and loss are mirror images - the 80 kcal drift trap`() {
        // MacroFactor shipped an asymmetric fat/lean assumption and got a
        // persistent ~80 kcal/day upward drift. Symmetry is the guard: the
        // distance from intake must be identical in both directions.
        val intake = 2400.0
        // Losing: expenditure sits 550 ABOVE intake.
        val losing = measured(intake, -0.5)!! - intake
        // Gaining: intake sits 550 ABOVE expenditure.
        val gaining = intake - measured(intake, 0.5)!!
        assertEquals(losing, gaining, 0.0001)
        assertEquals(550.0, losing, 0.001)
    }

    @Test
    fun `no intake or no weight trend yields no number`() {
        assertNull(measured(null, -0.5))
        assertNull(measured(2400.0, null))
        assertNull(measured(0.0, -0.5))
        assertNull(measured(Double.NaN, -0.5))
        assertNull(measured(2400.0, Double.NaN))
    }

    // ---------- partial-logging detection ----------

    private val bmr = 1700
    private val medianIntake = 2400.0

    @Test
    fun `a day below resting burn is excluded`() {
        assertEquals(
            PartialDay.BELOW_BMR,
            partialDayReason(1400.0, bmr, medianIntake, lastEntryMinute = 20 * 60),
        )
    }

    @Test
    fun `a day under half the trailing median is excluded`() {
        assertEquals(
            PartialDay.HALF_MEDIAN,
            partialDayReason(1100.0, bmrKcal = 900, medianIntakeKcal = 2400.0, lastEntryMinute = 20 * 60),
        )
    }

    @Test
    fun `entries that stop before 3pm are excluded`() {
        assertEquals(
            PartialDay.EARLY_STOP,
            partialDayReason(2300.0, bmr, medianIntake, lastEntryMinute = 13 * 60),
        )
    }

    @Test
    fun `a full day is kept`() {
        assertNull(partialDayReason(2400.0, bmr, medianIntake, lastEntryMinute = 20 * 60))
    }

    @Test
    fun `a day with no real times is judged on intake alone`() {
        // Entries logged in one batch carry no real time. That is not evidence
        // that nothing was eaten after lunch, so the early-stop rule must not fire.
        assertNull(partialDayReason(2400.0, bmr, medianIntake, lastEntryMinute = null))
    }

    @Test
    fun `early stop does not fire exactly at the cutoff`() {
        assertNull(partialDayReason(2400.0, bmr, medianIntake, lastEntryMinute = 15 * 60))
        assertEquals(
            PartialDay.EARLY_STOP,
            partialDayReason(2400.0, bmr, medianIntake, lastEntryMinute = 15 * 60 - 1),
        )
    }

    @Test
    fun `below-BMR wins over the other rules because it is the strongest evidence`() {
        assertEquals(
            PartialDay.BELOW_BMR,
            partialDayReason(1000.0, bmr, medianIntake, lastEntryMinute = 10 * 60),
        )
    }

    @Test
    fun `a day one kcal under BMR is excluded and one kcal over is kept`() {
        assertEquals(PartialDay.BELOW_BMR, partialDayReason(1699.0, bmr, medianIntake, 20 * 60))
        assertNull(partialDayReason(1701.0, bmr, medianIntake, 20 * 60))
    }

    @Test
    fun `no median means the half-median rule cannot fire`() {
        assertNull(partialDayReason(1500.0, bmrKcal = 900, medianIntakeKcal = null, lastEntryMinute = 20 * 60))
    }

    // ---------- median ----------

    @Test
    fun `median ignores zeros so unlogged days do not drag it down`() {
        assertEquals(2400.0, median(listOf(0.0, 2400.0, 2400.0, 2400.0))!!, 0.001)
    }

    @Test
    fun `median of an even count averages the middle pair`() {
        assertEquals(2100.0, median(listOf(1800.0, 2000.0, 2200.0, 2400.0))!!, 0.001)
    }

    @Test
    fun `median of nothing is null`() {
        assertNull(median(emptyList()))
        assertNull(median(listOf(0.0, 0.0)))
    }
}
