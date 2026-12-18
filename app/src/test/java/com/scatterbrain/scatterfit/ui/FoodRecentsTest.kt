package com.scatterbrain.scatterfit.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recents ordering, pinned.
 *
 * The list this replaces was `presets.filter { it.kcal > 0 }.take(5)` - five items in
 * preset order, presented as "Recents". Nothing counted and nothing aged. These tests
 * exist so the ordering can be explained from the screen: uses and age, nothing else.
 */
class FoodRecentsTest {

    private val day = 86_400_000L
    private val now = 1_700_000_000_000L

    private fun meal(
        name: String,
        daysAgo: Int,
        kcal: Double = 300.0,
        protein: Double? = 20.0,
    ) = LoggedMeal(
        name = name,
        kcal = kcal,
        protein = protein,
        timestamp = now - daysAgo * day,
        dayKey = "2026-11-24",
    )

    @Test
    fun `a food eaten often outranks one eaten once yesterday`() {
        val meals = listOf(
            meal("Chicken", daysAgo = 2),
            meal("Chicken", daysAgo = 5),
            meal("Chicken", daysAgo = 9),
            meal("Halloumi", daysAgo = 1),
        )
        val ranked = rankRecentFoods(meals, now)
        // Chicken: 3 uses / (1 + 2/7) = 2.33. Halloumi: 1 / (1 + 1/7) = 0.875.
        assertEquals("Chicken", ranked.first().name)
        assertEquals(3, ranked.first().uses)
    }

    @Test
    fun `equal counts are ordered by how recent they are`() {
        val meals = listOf(
            meal("Porridge", daysAgo = 6),
            meal("Porridge", daysAgo = 20),
            meal("Chorizo", daysAgo = 1),
            meal("Chorizo", daysAgo = 3),
        )
        val ranked = rankRecentFoods(meals, now)
        assertEquals(listOf("Chorizo", "Porridge"), ranked.map { it.name })
    }

    @Test
    fun `a single old entry is not recent and drops out`() {
        val meals = listOf(
            meal("Birthday cake", daysAgo = 45),
            meal("Chicken", daysAgo = 2),
        )
        val ranked = rankRecentFoods(meals, now)
        assertEquals(listOf("Chicken"), ranked.map { it.name })
    }

    @Test
    fun `one old entry is kept when it repeats, because repetition is a habit`() {
        val meals = listOf(
            meal("Chilli", daysAgo = 60),
            meal("Chilli", daysAgo = 40),
        )
        val ranked = rankRecentFoods(meals, now)
        assertEquals(listOf("Chilli"), ranked.map { it.name })
        assertEquals(2, ranked.first().uses)
    }

    @Test
    fun `case and spacing do not split one food into two entries`() {
        val meals = listOf(
            meal("Chorizo", daysAgo = 3),
            meal("  chorizo ", daysAgo = 4),
            meal("CHORIZO", daysAgo = 5),
        )
        val ranked = rankRecentFoods(meals, now)
        assertEquals(1, ranked.size)
        assertEquals(3, ranked.first().uses)
        // The most recent spelling is the one displayed.
        assertEquals("Chorizo", ranked.first().name)
    }

    @Test
    fun `the newest values win, so a corrected entry is not overwritten by an old one`() {
        val meals = listOf(
            meal("Yoghurt", daysAgo = 8, kcal = 90.0, protein = 5.0),
            meal("Yoghurt", daysAgo = 1, kcal = 140.0, protein = 18.0),
        )
        val ranked = rankRecentFoods(meals, now)
        assertEquals(140.0, ranked.first().kcal, 0.001)
        assertEquals(18.0, ranked.first().protein!!, 0.001)
    }

    @Test
    fun `the limit is respected and blank names are ignored`() {
        val meals = (1..12).map { meal("Food $it", daysAgo = it) } + meal("   ", daysAgo = 1)
        val ranked = rankRecentFoods(meals, now, limit = 4)
        assertEquals(4, ranked.size)
        assertTrue(ranked.none { it.name.isBlank() })
    }

    @Test
    fun `uses label appears only when a food was eaten more than once`() {
        assertNull(recentUsesLabel(1))
        assertEquals("3x", recentUsesLabel(3))
    }

    @Test
    fun `age label reads as a person would say it`() {
        assertEquals("today", recentAgeLabel(0))
        assertEquals("yesterday", recentAgeLabel(1))
        assertEquals("4d ago", recentAgeLabel(4))
        assertEquals("last week", recentAgeLabel(9))
        assertEquals("3w ago", recentAgeLabel(21))
        assertEquals("3mo ago", recentAgeLabel(90))
    }

    // ---- the generic tag (2026-12-17) ----------------------------------------

    @Test
    fun `a generic entry logged before today keeps its badge but loses the suffix`() {
        // Saved as "Chicken breast (Generic)" because ProductResult.displayName used
        // to append the placeholder brand. The name shown is the food, and the badge
        // says the rest.
        val recents = rankRecentFoods(listOf(meal("Chicken breast (Generic)", daysAgo = 1)), now)
        assertEquals(1, recents.size)
        assertTrue(recents.first().isGeneric)
        assertEquals("Chicken breast", foodDisplayName(recents.first().name))
    }

    @Test
    fun `a branded entry is not generic and its brand is split off the name`() {
        // 2026-12-18: the brand moves to the second line. Old entries have it glued
        // to the name in brackets, new ones keep it in its own field - both read the
        // same way on the card.
        val recents = rankRecentFoods(listOf(meal("Crunchy Peanut Butter (Whole Earth)", daysAgo = 1)), now)
        assertTrue(!recents.first().isGeneric)
        assertEquals("Crunchy Peanut Butter", recents.first().name)
        assertEquals("Whole Earth", recents.first().brand)
    }

    // ---- brand out of the name (2026-12-18) ------------------------------------

    @Test
    fun `a brand saved in brackets is split off - the card shows the food only`() {
        val meal = LoggedMeal(name = "Ciabatta (Waitrose)", kcal = 361.0)
        assertEquals("Ciabatta", meal.foodTitle)
        assertEquals("Waitrose", meal.foodBrand)
    }

    @Test
    fun `a chain item written brand first reads the same way`() {
        val meal = LoggedMeal(name = "Costa \u2014 Tuna Melt Panini", kcal = 400.0)
        assertEquals("Tuna Melt Panini", meal.foodTitle)
        assertEquals("Costa", meal.foodBrand)
    }

    @Test
    fun `an explicit brand field wins over anything in the name`() {
        val meal = LoggedMeal(name = "Ciabatta", brand = "Waitrose", kcal = 361.0)
        assertEquals("Ciabatta", meal.foodTitle)
        assertEquals("Waitrose", meal.foodBrand)
    }

    @Test
    fun `a generic entry has no brand to show`() {
        val meal = LoggedMeal(name = "Chicken breast (Generic)", kcal = 106.0)
        assertEquals("Chicken breast", meal.foodTitle)
        assertNull(meal.foodBrand)
    }

    @Test
    fun `a brand that leads the product name is not repeated in the title`() {
        // "Waitrose Free range eggs" arrived with the brand at the front AND in the
        // brand field, so the card said Waitrose twice (Sam, 2026-12-18).
        val meal = LoggedMeal(name = "Waitrose Free range eggs", brand = "Waitrose", kcal = 160.0)
        assertEquals("Free range eggs", meal.foodTitle)
        assertEquals("Waitrose", meal.foodBrand)
    }

    @Test
    fun `a name that repeats its brand is tidied even when the brand is its own field`() {
        val meal = LoggedMeal(name = "Ciabatta (Waitrose)", brand = "Waitrose", kcal = 361.0)
        assertEquals("Ciabatta", meal.foodTitle)
        assertEquals("Waitrose", meal.foodBrand)
        // A bracket that is NOT the brand is a portion note and stays:
        val portion = LoggedMeal(name = "Ciabatta (large)", brand = "Waitrose", kcal = 361.0)
        assertEquals("Ciabatta (large)", portion.foodTitle)
    }

    @Test
    fun `a brand is only taken off the front when it is the whole word`() {
        assertEquals("Waitroseland eggs", stripLeadingBrand("Waitroseland eggs", "Waitrose"))
        // Nothing left to name: the name stays as it was
        assertEquals("Waitrose", stripLeadingBrand("Waitrose", "Waitrose"))
    }

    @Test
    fun `Preset is a placeholder, not a brand`() {
        // MealPreset.toProductResult wrote brands = "Preset" until 2026-12-18, and
        // that showed on the card as a maker. It also stopped the name being split.
        val meal = LoggedMeal(
            name = "Chocolate protein shake (For Goodness Shakes)",
            brand = "Preset",
            kcal = 311.0,
        )
        assertEquals("Chocolate protein shake", meal.foodTitle)
        assertEquals("For Goodness Shakes", meal.foodBrand)
    }

    @Test
    fun `re-logging a preset never writes Preset as a brand`() {
        // Sam, 2026-12-18: "Presets are still saving as 'preset'." A preset with no
        // real brand must come back as a product with NO brand, so the confirm card
        // logs a bare food; one with a brand passes that brand through.
        val bare = LoggedMeal(name = "Strawberry Quark", brand = null, kcal = 166.0)
        val branded = LoggedMeal(name = "Vieve Protein Water", brand = "Vieve", kcal = 85.0)
        val presets = deriveMealPresets(listOf(bare, branded))
        assertEquals(2, presets.size)
        val fromBare = presets.first { it.brand == null }.toProductResult()
        assertEquals(null, fromBare.brands)
        val fromBranded = presets.first { it.brand == "Vieve" }.toProductResult()
        assertEquals("Vieve", fromBranded.brands)

        // An old row with the placeholder in its brand field is clean too.
        val legacy = deriveMealPresets(
            listOf(LoggedMeal(name = "Chocolate protein shake (For Goodness Shakes)", brand = "Preset", kcal = 311.0))
        ).single()
        assertEquals("Chocolate protein shake", legacy.name)
        assertEquals("For Goodness Shakes", legacy.brand)
        assertEquals("For Goodness Shakes", legacy.toProductResult().brands)
    }

    @Test
    fun `a preset and its product rank as one food`() {
        // The two Vieve rows in Recents on 2026-12-18: one re-logged preset with
        // "Preset" as its brand, one scanned product. Same food, two rows.
        val preset = LoggedMeal(
            name = "Vieve Strawberry Rhubarb Protein Water (vieve)",
            brand = "Preset",
            kcal = 85.0,
            timestamp = now - day,
            dayKey = "2026-12-17",
        )
        val scanned = LoggedMeal(
            name = "Vieve Strawberry Rhubarb Protein Water",
            brand = "vieve",
            kcal = 85.0,
            timestamp = now - 2 * day,
            dayKey = "2026-12-16",
        )
        val recents = rankRecentFoods(listOf(preset, scanned), now)
        assertEquals(1, recents.size)
        assertEquals(2, recents.first().uses)
        assertEquals("Strawberry Rhubarb Protein Water", recents.first().name)
        assertEquals("Vieve", recents.first().brand)
    }

    @Test
    fun `a lowercase brand reads as a name`() {
        // OFF brand tags are lowercase slugs: "morrisons" next to "Nando's"
        assertEquals("Morrisons", displayBrand("morrisons"))
        assertEquals("Vieve", displayBrand("vieve"))
        // A brand with capitals of its own is left alone
        assertEquals("Isle Of Wight Tomatoes", displayBrand("Isle Of Wight Tomatoes"))
        assertEquals("Nando's", displayBrand("Nando's"))
    }

    @Test
    fun `a plain food has neither brand nor brackets to trim`() {
        val meal = LoggedMeal(name = "Apple", kcal = 80.0)
        assertEquals("Apple", meal.foodTitle)
        assertNull(meal.foodBrand)
    }

    @Test
    fun `an entry imported from another app keeps its brackets`() {
        // Health Connect rows were named by whichever app wrote them; "(large)" is a
        // portion note, not a brand, and only our own rows ever had the brand baked in.
        val meal = LoggedMeal(name = "Porridge (large)", kcal = 300.0, isLocal = false)
        assertEquals("Porridge (large)", meal.foodTitle)
        assertNull(meal.foodBrand)
    }

    @Test
    fun `the old and new shapes of one food rank as one entry`() {
        val old = LoggedMeal(name = "Ciabatta (Waitrose)", kcal = 361.0, timestamp = now - day, dayKey = "2026-12-17")
        val new = LoggedMeal(name = "Ciabatta", brand = "Waitrose", kcal = 361.0, timestamp = now - 2 * day, dayKey = "2026-12-16")
        val recents = rankRecentFoods(listOf(old, new), now)
        assertEquals(1, recents.size)
        assertEquals(2, recents.first().uses)
        assertEquals("Ciabatta", recents.first().name)
        assertEquals("Waitrose", recents.first().brand)
    }

    // ---- the timeline (2026-12-18) --------------------------------------------

    @Test
    fun `the day is one list in time order, whatever the meal bucket says`() {
        // Before 2026-12-18 this day was four cards - Breakfast, Lunch, Dinner,
        // Snacks - and the bucket decided where a row appeared. Now the clock does.
        val dinner = LoggedMeal(name = "Chicken wrap", kcal = 400.0, timestamp = 3_000L, dayKey = "2026-12-18", mealType = "dinner")
        val breakfast = LoggedMeal(name = "Oats", kcal = 300.0, timestamp = 1_000L, dayKey = "2026-12-18", mealType = "breakfast")
        // A protein bar at 4pm was the awkward one: logged as "snacks" but eaten
        // between lunch and dinner.
        val bar = LoggedMeal(name = "Protein bar", kcal = 200.0, timestamp = 2_000L, dayKey = "2026-12-18", mealType = "snacks")

        val ordered = timelineMeals(listOf(dinner, breakfast, bar))
        assertEquals(listOf("Oats", "Protein bar", "Chicken wrap"), ordered.map { it.name })
    }

    @Test
    fun `an entry with no bucket at all still appears`() {
        val m = LoggedMeal(name = "Apple", kcal = 80.0, timestamp = 500L, dayKey = "2026-12-18", mealType = "")
        assertEquals(listOf("Apple"), timelineMeals(listOf(m)).map { it.name })
    }
}
