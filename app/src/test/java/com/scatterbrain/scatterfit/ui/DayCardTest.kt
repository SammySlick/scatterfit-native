package com.scatterbrain.scatterfit.ui

import com.scatterbrain.scatterfit.core.ScoringSettings
import com.scatterbrain.scatterfit.data.AssembledDaily
import com.scatterbrain.scatterfit.data.SleepNight
import com.scatterbrain.scatterfit.data.ZoneBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class DayCardTest {

    private val today = "2026-10-14"
    private val defaultSettings = ScoringSettings(
        stepTarget = 10000,
        kcalTarget = 2000,
        proteinTarget = 160,
        sleepTargetHours = 8.0,
    )
    private val defaultZone = ZoneId.of("UTC")
    private val defaultBounds = ZoneBounds(130, 145, 160, 175)

    @Test
    fun `bar colour logic - calories shows teal in progress, green in band, orange over goal, red over 10 percent`() {
        // Target 2500, greenTolerance 150
        // In progress (< target - 150) -> TEAL
        val calProgress = computeCaloriesBarColor(2000.0, 2500, greenTolerance = 150)
        assertEquals(MetricBarColor.TEAL, calProgress)

        // In band (2350..2650) -> GREEN
        val calInBand = computeCaloriesBarColor(2550.0, 2500, greenTolerance = 150)
        assertEquals(MetricBarColor.GREEN, calInBand)

        // Over tolerance by < 10% -> ORANGE
        val calOrange = computeCaloriesBarColor(2680.0, 2500, greenTolerance = 150)
        assertEquals(MetricBarColor.ORANGE, calOrange)

        // Boundary at exactly 10% over target (2500 * 1.10 = 2750) -> ORANGE
        val calBoundary10 = computeCaloriesBarColor(2750.0, 2500, greenTolerance = 150)
        assertEquals(MetricBarColor.ORANGE, calBoundary10)

        // Over target by 10.1% (2500 * 1.101 = 2752.5) -> RED
        val calRed101 = computeCaloriesBarColor(2752.5, 2500, greenTolerance = 150)
        assertEquals(MetricBarColor.RED, calRed101)

        // Null / 0 -> TEAL
        assertEquals(MetricBarColor.TEAL, computeCaloriesBarColor(null, 2500))
        assertEquals(MetricBarColor.TEAL, computeCaloriesBarColor(0.0, 2500))
    }

    @Test
    fun `bar colour logic - steps shows teal under 10k, green at or over 10k`() {
        val stepsUnder = computeStepsBarColor(8400.0, 10000)
        assertEquals(MetricBarColor.TEAL, stepsUnder)

        val stepsMet = computeStepsBarColor(10000.0, 10000)
        assertEquals(MetricBarColor.GREEN, stepsMet)

        val stepsOver = computeStepsBarColor(12500.0, 10000)
        assertEquals(MetricBarColor.GREEN, stepsOver)

        assertEquals(MetricBarColor.TEAL, computeStepsBarColor(null, 10000))
    }

    @Test
    fun `bar colour logic - protein shows teal under 160g, green at or over 160g`() {
        val protUnder = computeProteinBarColor(120.0, 160)
        assertEquals(MetricBarColor.TEAL, protUnder)

        val protMet = computeProteinBarColor(160.0, 160)
        assertEquals(MetricBarColor.GREEN, protMet)

        val protOver = computeProteinBarColor(185.0, 160)
        assertEquals(MetricBarColor.GREEN, protOver)

        assertEquals(MetricBarColor.TEAL, computeProteinBarColor(null, 160))
    }

    @Test
    fun `drinks section visibility - hidden at 0 drinks, visible once drinks or units logged`() {
        // 0 drinks and 0.0 units -> HIDDEN
        assertFalse(isDrinksSectionVisible(drinksCount = 0, units = 0.0))

        // 1 drink -> VISIBLE
        assertTrue(isDrinksSectionVisible(drinksCount = 1, units = 0.0))

        // 0 drinks count but units > 0 -> VISIBLE
        assertTrue(isDrinksSectionVisible(drinksCount = 0, units = 1.5))

        // Both > 0 -> VISIBLE
        assertTrue(isDrinksSectionVisible(drinksCount = 3, units = 4.2))
    }

    @Test
    fun `pressing Save with empty weight input fails validation and does not save`() {
        val emptyResult = validateWeighIn("", "")
        assertFalse(emptyResult.isValid)
        assertEquals("Enter a weight in kg", emptyResult.weightError)
        assertNull(emptyResult.bodyFatError)

        val blankResult = validateWeighIn("   ", "")
        assertFalse(blankResult.isValid)
        assertEquals("Enter a weight in kg", blankResult.weightError)

        val invalidNumberResult = validateWeighIn("abc", "")
        assertFalse(invalidNumberResult.isValid)
        assertEquals("Enter a weight in kg", invalidNumberResult.weightError)

        val tooLowResult = validateWeighIn("35.0", "")
        assertFalse(tooLowResult.isValid)
        assertEquals("Must be 40-200 kg", tooLowResult.weightError)

        val tooHighResult = validateWeighIn("205.0", "")
        assertFalse(tooHighResult.isValid)
        assertEquals("Must be 40-200 kg", tooHighResult.weightError)

        val invalidBodyFat = validateWeighIn("75.0", "75.0")
        assertFalse(invalidBodyFat.isValid)
        assertNull(invalidBodyFat.weightError)
        assertEquals("Must be 0-60 %", invalidBodyFat.bodyFatError)

        val validResult = validateWeighIn("75.4", "18.5")
        assertTrue(validResult.isValid)
        assertNull(validResult.weightError)
        assertNull(validResult.bodyFatError)
    }

    @Test
    fun `Day Card over-target hero reads N kcal over T in StateBad red`() {
        val target = 2500
        val eaten = 2750 // 250 over
        val isOverGoal = eaten > target
        val overKcal = (eaten - target).coerceAtLeast(0)
        val heroNumberText = if (isOverGoal) String.format("%,d", overKcal) else String.format("%,d", target - eaten)
        val heroCaptionText = if (isOverGoal) "kcal over %,d".format(target) else "kcal left of %,d".format(target)

        assertEquals("250", heroNumberText)
        assertEquals("kcal over 2,500", heroCaptionText)

        // Bar turns RED when > 10% (e.g. 2752.5)
        assertEquals(MetricBarColor.RED, computeCaloriesBarColor(2752.5, target))
        // Stays ORANGE between 100% and 110% (e.g. 2750)
        assertEquals(MetricBarColor.ORANGE, computeCaloriesBarColor(2750.0, target))
    }

    // --- Today card redesign, 2026-11-24 -------------------------------------
    // Sam: "There's now too many numbers... Maybe a big 'n/n' calories eaten Vs
    // calorie target? I like the different coloured pills for the Protein, Carbs
    // and Fats in BWS. Weight with a small up or down chevron so show if up or
    // down from yday?"
    //
    // The chevron itself was removed the same evening: "No up or down chevrons." The
    // delta helpers went with it rather than sitting unused - a function nobody calls
    // is how DashboardScreen survived a redesign.
    //
    // The row-voice notes that this replaces (kcalRemainingNote/proteinRemainingNote)
    // are gone with their rows: the hero and the pills now carry those numbers, and
    // keeping two ways of phrasing "how much is left" is how the card got noisy.

    // --- Target shown as the band it already was, 2026-11-25 ---------------
    // Sam: "Band. For sure. Better to have a range as a target than a fixed number
    // or you can end up obsessing over it."
    //
    // These replace the three "N left / on target / N over" caption tests that stood
    // here. That wording was the bug: it judged against a point while squareBand()
    // judged the same day against target +- kcalGreen.

    @Test
    fun `band label prints the tolerance range the app judges against`() {
        assertEquals("1,850\u20132,150 kcal", calorieBandLabel(2_000, 150))
    }

    @Test
    fun `band label has no range without a target`() {
        assertNull(calorieBandLabel(0, 150))
    }

    @Test
    fun `band label collapses a zero tolerance to one value rather than 2000-2000`() {
        assertEquals("2,000 kcal", calorieBandLabel(2_000, 0))
    }

    @Test
    fun `band label never prints a negative floor`() {
        // A 100 kcal target with a 150 band would otherwise read "-50-250 kcal".
        assertEquals("0\u2013250 kcal", calorieBandLabel(100, 150))
    }

    @Test
    fun `caption calls a day inside the band in range, not over`() {
        // The case that started this: 2,098 against 2,000 is 98 out, which is inside a
        // 150 band, and the old caption called it "98 over" while the square went green.
        assertEquals("in range", calorieHeroCaption(2_098, 2_000, 150))
        assertEquals("in range", calorieHeroCaption(2_000, 2_000, 150))
        assertEquals("in range", calorieHeroCaption(1_850, 2_000, 150))
        assertEquals("in range", calorieHeroCaption(2_150, 2_000, 150))
    }

    @Test
    fun `caption measures how far outside the band, not how far from the target`() {
        // 2,300 is 300 over the target but only 150 over the band's ceiling.
        assertEquals("150 over range", calorieHeroCaption(2_300, 2_000, 150))
        assertEquals("200 below range", calorieHeroCaption(1_650, 2_000, 150))
    }

    @Test
    fun `caption does not call an empty day a failure`() {
        assertEquals("nothing logged yet", calorieHeroCaption(0, 2_000, 150))
    }

    @Test
    fun `caption does not invent a band with no target`() {
        assertEquals("kcal eaten", calorieHeroCaption(1_240, 0, 150))
    }

    // --- The caption pill's state, 2026-12-16 (run 254) -----------------------
    // Sam: "the 'x below/above range' needs to be in a pill regardless of whether
    // it's above range." The pill is now constant across the band; only the
    // colour changes, so the state has to be derivable without parsing the text.

    @Test
    fun `caption state is over, in range or below exactly where the caption says so`() {
        assertEquals(CalorieCaptionState.OVER, calorieCaptionState(2_300, 2_000, 150))
        assertEquals(CalorieCaptionState.IN_RANGE, calorieCaptionState(2_098, 2_000, 150))
        assertEquals(CalorieCaptionState.IN_RANGE, calorieCaptionState(1_850, 2_000, 150))
        assertEquals(CalorieCaptionState.IN_RANGE, calorieCaptionState(2_150, 2_000, 150))
        assertEquals(CalorieCaptionState.BELOW, calorieCaptionState(1_650, 2_000, 150))
    }

    @Test
    fun `caption state is none when there is no band to describe`() {
        // No target, or nothing logged: the caption is not a range statement and
        // gets no pill.
        assertEquals(CalorieCaptionState.NONE, calorieCaptionState(1_240, 0, 150))
        assertEquals(CalorieCaptionState.NONE, calorieCaptionState(0, 2_000, 150))
    }

    @Test
    fun `caption state handles a zero band and a target below the band width`() {
        // 150 band on a 100 target: the floor clamps at zero, so 50 is in range
        // and only an empty day is below.
        assertEquals(CalorieCaptionState.IN_RANGE, calorieCaptionState(50, 100, 150))
        assertEquals(CalorieCaptionState.OVER, calorieCaptionState(251, 100, 150))
        assertEquals(CalorieCaptionState.BELOW, calorieCaptionState(50, 2_000, 0))
        assertEquals(CalorieCaptionState.IN_RANGE, calorieCaptionState(2_000, 2_000, 0))
    }

    @Test
    fun `macro pill shows eaten and target when there is a target`() {
        assertEquals("92 / 160 g", macroPillValue(92.4, 160))
    }

    @Test
    fun `macro pill shows eaten alone when there is no target`() {
        assertEquals("92 g", macroPillValue(92.0, 0))
    }

    @Test
    fun `macro pill distinguishes no data from zero grams`() {
        // No meal logged with carbs is not the same as eating no carbs.
        assertEquals("\u2014 / 250 g", macroPillValue(null, 250))
        assertEquals("\u2014", macroPillValue(null, 0))
        assertEquals("0 / 250 g", macroPillValue(0.0, 250))
    }

    @Test
    fun `macro bar fills to the fraction of target and stops at the end`() {
        // 120 of 160 g is three quarters of the way, 200 of 160 is full - the
        // bar is a "how far through the day", not a verdict on a missed target.
        assertEquals(0.75f, macroFraction(120.0, 160)!!, 0.001f)
        assertEquals(1.0f, macroFraction(200.0, 160)!!, 0.001f)
        assertEquals(0.0f, macroFraction(0.0, 160)!!, 0.001f)
    }

    @Test
    fun `macro bar is absent without a target or without data`() {
        // Same distinction the pill's em dash makes: no data is not 0 g, and a
        // bar needs something to be full of.
        assertNull(macroFraction(null, 160))
        assertNull(macroFraction(120.0, 0))
        assertNull(macroFraction(120.0, -5))
    }

    @Test
    fun `sleep context line reads deep sleep and pads the minutes`() {
        // 1h 4m, not "1h 4m deep" with a stray space, and not "64m".
        assertEquals("1h 04m deep", sleepDeepLabel(64.0))
        assertEquals("0h 07m deep", sleepDeepLabel(7.2))
    }

    @Test
    fun `sleep context line is silent rather than claiming zero deep sleep`() {
        // No stage data from the source is not the same as no deep sleep.
        assertNull(sleepDeepLabel(0.0))
        assertNull(sleepDeepLabel(-1.0))
    }

    // --- run 255: the Food tab speaks the band, the protein tile stops truncating ---

    @Test
    fun `remaining headline is the same sentence the day card prints`() {
        // Sam, 2026-12-16: My Day read "324 below range" (1,550 - 1,226) while
        // the Food tab read "474 of 1,700 kcal" (1,700 - 1,226). Both now come
        // from the band and read the same.
        val below = calorieRemainingHeadline(1226, 1700, 150)
        assertEquals("324", below.big)
        assertEquals("below range", below.label)

        val over = calorieRemainingHeadline(1900, 1700, 150)
        assertEquals("50", over.big)
        assertEquals("over range", over.label)

        val inRange = calorieRemainingHeadline(1700, 1700, 150)
        assertNull(inRange.big)
        assertEquals("in range", inRange.label)
    }

    @Test
    fun `remaining headline has no number when there is nothing to measure`() {
        val empty = calorieRemainingHeadline(0, 1700, 150)
        assertNull(empty.big)
        assertEquals("nothing logged yet", empty.label)

        // No target: the same fallback the day card caption uses.
        val noTarget = calorieRemainingHeadline(1226, 0, 150)
        assertEquals("1,226", noTarget.big)
        assertEquals("kcal eaten", noTarget.label)
    }

    @Test
    fun `remaining headline agrees with the day card caption at the band edges`() {
        // 1,550 is the floor of a 1,700 band with a 150 tolerance: in range.
        assertEquals("in range", calorieHeroCaption(1550, 1700, 150))
        assertEquals("in range", calorieRemainingHeadline(1550, 1700, 150).label)
        // 1,549 is one below the floor, and one below is where the caption says
        // "1 below range".
        assertEquals("1 below range", calorieHeroCaption(1549, 1700, 150))
        assertEquals("1", calorieRemainingHeadline(1549, 1700, 150).big)
        assertEquals("below range", calorieRemainingHeadline(1549, 1700, 150).label)
    }

    @Test
    fun `macro tile value splits into the number and the target so neither truncates`() {
        // 142 / 157 g at 15sp bold was the one value that did not fit the tile
        // ("142 / 15…" on Sam's 254 screenshot).
        assertEquals("142" to "/ 157 g", macroPillParts(142.2, 157))
        assertEquals("95" to "/ 140 g", macroPillParts(95.0, 140))
        assertEquals("92 g" to null, macroPillParts(92.0, 0))
        assertEquals("—" to "/ 250 g", macroPillParts(null, 250))
        assertEquals("—" to null, macroPillParts(null, 0))
    }

    @Test
    fun `macro pill value still joins the two pieces`() {
        assertEquals("142 / 157 g", macroPillValue(142.2, 157))
        assertEquals("92 g", macroPillValue(92.0, 0))
        assertEquals("—", macroPillValue(null, 0))
    }

}