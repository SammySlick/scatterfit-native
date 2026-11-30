package com.scatterbrain.scatterfit.core

/**
 * Measured energy expenditure, solved from energy balance rather than predicted
 * from an equation.
 *
 *   expenditure = average intake - (weight change per week x 7700 / 7)
 *
 * WHY: every calorie target in the app ultimately rests on a "burned" figure,
 * and that figure is currently an equation (BMR x activity factor, or BMR plus
 * HR-zone minutes). If it is 300 kcal out, every target is 300 kcal out forever
 * with nothing to correct it — an equation cannot notice it was wrong. Energy
 * balance self-corrects: metabolic adaptation and a change in daily activity
 * both show up in the weight trend.
 *
 * E1 SCOPE (Sam, 2026-11-30): this number is DISPLAYED beside the estimate and
 * drives NOTHING. No target, no recommendation, no streak. A measured figure
 * and a target derived from it are two separate decisions, and the second one
 * needs evidence from the first.
 */
object Expenditure {

    /**
     * kcal per kg of body mass, applied in BOTH directions.
     *
     * SYMMETRIC ON PURPOSE. It is tempting to assume a kilo gained costs less
     * energy than a kilo lost, because fat and lean tissue differ. MacroFactor
     * shipped exactly that assumption and it produced a persistent ~80 kcal/day
     * UPWARD drift in estimated expenditure — every week, one direction, forever.
     * Do not "improve" this into a fat/lean split.
     */
    const val KCAL_PER_KG: Double = 7700.0

    /** Fewest trustworthy intake days before a measured figure is offered.
     *  Matches the diary-consistency floor the recommendation already uses:
     *  a two-day estimate is a guess wearing a number's clothes. */
    const val MIN_INTAKE_DAYS: Int = 4

    /** Why a day is excluded from the intake average. */
    enum class PartialDay {
        /** Ate less than resting burn — physiologically implausible as a full diary. */
        BELOW_BMR,
        /** Less than half the trailing median — the "skipped dinner" shape. */
        HALF_MEDIAN,
        /** Every entry landed before 15:00, so the evening is missing. */
        EARLY_STOP,
    }

    /**
     * Is this day too incomplete to trust for energy balance?
     *
     * The realistic failure mode here is not "didn't log for a week", it is
     * "logged breakfast and lunch and forgot dinner" — which reads as a large
     * deficit, drags measured expenditure down, and would tighten every future
     * target. Excluding a suspect day is cheaper than imputing one.
     *
     * [lastEntryMinute] is minutes past local midnight of the final entry, or
     * null when the entries carry no real time. The early-stop rule only fires
     * when real times exist, because a day logged in one batch at midnight is
     * not evidence that nothing was eaten after lunch.
     */
    fun partialDayReason(
        intakeKcal: Double,
        bmrKcal: Int,
        medianIntakeKcal: Double?,
        lastEntryMinute: Int?,
        earlyStopCutoffMinute: Int = 15 * 60,
    ): PartialDay? {
        if (bmrKcal > 0 && intakeKcal < bmrKcal) return PartialDay.BELOW_BMR
        if (medianIntakeKcal != null && medianIntakeKcal > 0 &&
            intakeKcal < medianIntakeKcal / 2.0
        ) {
            return PartialDay.HALF_MEDIAN
        }
        if (lastEntryMinute != null && lastEntryMinute < earlyStopCutoffMinute) {
            return PartialDay.EARLY_STOP
        }
        return null
    }

    /**
     * Measured expenditure in kcal/day, or null when it cannot be computed.
     *
     * [weightTrendKgPerWeek] is SIGNED: negative is losing. Eating 2,400/day and
     * losing 0.5 kg in a week means a 550 kcal/day deficit, so expenditure is
     * 2,950 — intake MINUS the negative change.
     */
    fun measured(avgIntakeKcal: Double?, weightTrendKgPerWeek: Double?): Double? {
        if (avgIntakeKcal == null || weightTrendKgPerWeek == null) return null
        if (avgIntakeKcal <= 0.0 || !avgIntakeKcal.isFinite()) return null
        if (!weightTrendKgPerWeek.isFinite()) return null
        return avgIntakeKcal - (weightTrendKgPerWeek * KCAL_PER_KG / 7.0)
    }

    /** Median of the values, ignoring zeros and nulls. Null on empty input. */
    fun median(values: List<Double>): Double? {
        val clean = values.filter { it > 0.0 && it.isFinite() }.sorted()
        if (clean.isEmpty()) return null
        val mid = clean.size / 2
        return if (clean.size % 2 == 1) clean[mid] else (clean[mid - 1] + clean[mid]) / 2.0
    }

    /** Result of one week's energy-balance calculation. */
    data class Estimate(
        /** Solved from intake and weight change. Null when not computable. */
        val measuredKcal: Double?,
        /** The figure the app estimates today (daily burn records). Null when absent. */
        val estimatedKcal: Double?,
        /** measured - estimated. Null unless both exist. */
        val deltaKcal: Double?,
        /** Days whose intake went into the average. */
        val daysUsed: Int,
        /** Excluded days with the rule that excluded them. */
        val excludedDays: List<Pair<String, PartialDay>>,
        /** Why measured is null. Null when there is a figure. */
        val reason: String?,
    ) {
        val hasMeasured: Boolean get() = measuredKcal != null
    }
}
