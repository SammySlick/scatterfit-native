package com.scatterbrain.scatterfit.ui

import com.scatterbrain.scatterfit.data.SettingsStorage
import com.scatterbrain.scatterfit.ui.theme.JudgementGood
import com.scatterbrain.scatterfit.ui.theme.JudgementWarn
import com.scatterbrain.scatterfit.ui.theme.MacroCarbs
import com.scatterbrain.scatterfit.ui.theme.MacroFat
import com.scatterbrain.scatterfit.ui.theme.MacroProtein
import com.scatterbrain.scatterfit.ui.theme.StateBad
import com.scatterbrain.scatterfit.ui.theme.StateLocked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroTargetsTest {

    @Test
    fun `formatMacroTarget returns dash when target is null or non-positive`() {
        assertEquals("—", formatMacroTarget(null))
        assertEquals("—", formatMacroTarget(0))
        assertEquals("—", formatMacroTarget(-10))
    }

    @Test
    fun `formatMacroTarget returns grams string when target is positive`() {
        assertEquals("200g", formatMacroTarget(200))
        assertEquals("70g", formatMacroTarget(70))
        assertEquals("150g", formatMacroTarget(150))
    }

    @Test
    fun `macro hues are distinct and none of them is a judgement colour`() {
        // Sam, 2026-12-16 (run 255): the Food tab was the last place a macro was
        // judged by colour (protein green at target, carbs and fat red over it).
        // Macros are category colour on both screens now - the same three hues
        // as the My Day tiles - so a macro over target must not reach for any
        // good/warn/bad colour.
        val hues = listOf(MacroProtein, MacroCarbs, MacroFat)
        assertEquals(3, hues.toSet().size)
        val judgement = listOf(StateBad, StateLocked, JudgementGood, JudgementWarn)
        assertTrue(hues.none { it in judgement })
    }

    @Test
    fun `SettingsStorage defaults carb and fat targets to 0 when no goal is set`() {
        val storage = SettingsStorage()
        val settings = storage.loadSettings()
        assertEquals(0, settings.carbTargetG)
        assertEquals(0, settings.fatTargetG)
        assertEquals("—", formatMacroTarget(settings.carbTargetG.takeIf { it > 0 }))
        assertEquals("—", formatMacroTarget(settings.fatTargetG.takeIf { it > 0 }))
    }

    // --- run 255: the meal chips have to add up to the hero ---

    @Test
    fun `apportioned kcal sums to the rounded day total`() {
        // Sam's 16 Dec screenshot: chips 727 + 413 + 85 = 1,225, hero 1,226.
        val shown = apportionRounded(listOf(727.4, 413.2, 85.3))
        assertEquals(1226, shown.sum())
        assertEquals(listOf(728, 413, 85), shown)
    }

    @Test
    fun `apportionment hands leftover units to the biggest remainders`() {
        // Three .6s: floor to 100 each (300), round the total to 302, so two of
        // the three get the extra kcal rather than all three rounding up to 303.
        val shown = apportionRounded(listOf(100.6, 100.6, 100.6))
        assertEquals(302, shown.sum())
        assertEquals(2, shown.count { it == 101 })
    }

    @Test
    fun `apportionment leaves whole numbers alone and handles an empty day`() {
        assertEquals(listOf(450, 300), apportionRounded(listOf(450.0, 300.0)))
        assertEquals(emptyList<Int>(), apportionRounded(emptyList()))
        assertEquals(listOf(1, 0), apportionRounded(listOf(0.4, 0.4)))
    }
}
