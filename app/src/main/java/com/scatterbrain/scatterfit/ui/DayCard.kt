package com.scatterbrain.scatterfit.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.scatterbrain.scatterfit.core.MetricId
import com.scatterbrain.scatterfit.core.ScoringSettings
import com.scatterbrain.scatterfit.core.todayKey
import com.scatterbrain.scatterfit.data.AssembledDaily
import com.scatterbrain.scatterfit.data.SettingsStorage
import com.scatterbrain.scatterfit.data.SleepNight
import com.scatterbrain.scatterfit.data.ZoneBounds
import com.scatterbrain.scatterfit.ui.theme.AccentTeal
import com.scatterbrain.scatterfit.ui.theme.AppCardShape
import com.scatterbrain.scatterfit.ui.theme.BorderDefault
import com.scatterbrain.scatterfit.ui.theme.DarkCardSurface
import com.scatterbrain.scatterfit.ui.theme.DomainBody
import com.scatterbrain.scatterfit.ui.theme.DomainDrink
import com.scatterbrain.scatterfit.ui.theme.DomainFuel
import com.scatterbrain.scatterfit.ui.theme.DomainMove
import com.scatterbrain.scatterfit.ui.theme.DomainSleep
import com.scatterbrain.scatterfit.ui.theme.MacroCarbs
import com.scatterbrain.scatterfit.ui.theme.MacroFat
import com.scatterbrain.scatterfit.ui.theme.MacroProtein
import com.scatterbrain.scatterfit.ui.theme.domainSurface
import com.scatterbrain.scatterfit.ui.theme.JudgementGood
import com.scatterbrain.scatterfit.ui.theme.JudgementWarn
import com.scatterbrain.scatterfit.ui.theme.NeutralAttend
import com.scatterbrain.scatterfit.ui.theme.ScatterFitTheme
import com.scatterbrain.scatterfit.ui.theme.SecondaryFill
import com.scatterbrain.scatterfit.ui.theme.StateBad
import com.scatterbrain.scatterfit.ui.theme.StateLocked
import com.scatterbrain.scatterfit.ui.theme.TealHighlight
import com.scatterbrain.scatterfit.ui.theme.TextForeground
import com.scatterbrain.scatterfit.ui.theme.TextMuted
import com.scatterbrain.scatterfit.ui.theme.Track
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

// The My Day checklist counter (DayCardTicks / computeDayCardTicks, "2 of 4 done")
// was removed here on Sam's instruction, 2026-11-25: "let's remove the checklist for
// now. I'm not using it and it's just taking up space." The maths went with the
// pixels rather than sitting unused - a function nobody calls is how DashboardScreen
// survived a redesign. It is recoverable from git at commit 067f5c5 if it returns.

enum class MetricBarColor {
    TEAL,
    GREEN,
    ORANGE,
    RED
}

fun computeCaloriesBarColor(caloriesEaten: Double?, target: Int, greenTolerance: Int = 150): MetricBarColor {
    if (caloriesEaten == null || caloriesEaten <= 0.0 || target <= 0) return MetricBarColor.TEAL
    val overKcal = caloriesEaten - target
    val maxOrangeOverKcal = target * 0.10
    return when {
        overKcal > maxOrangeOverKcal + 0.0001 -> MetricBarColor.RED
        caloriesEaten > target + greenTolerance -> MetricBarColor.ORANGE
        caloriesEaten >= target - greenTolerance -> MetricBarColor.GREEN
        else -> MetricBarColor.TEAL
    }
}

fun computeStepsBarColor(steps: Double?, target: Int): MetricBarColor {
    if (steps == null || steps <= 0.0) return MetricBarColor.TEAL
    return if (steps >= target) MetricBarColor.GREEN else MetricBarColor.TEAL
}

fun computeProteinBarColor(protein: Double?, target: Int): MetricBarColor {
    if (protein == null || protein <= 0.0) return MetricBarColor.TEAL
    return if (protein >= target) MetricBarColor.GREEN else MetricBarColor.TEAL
}

fun isDrinksSectionVisible(drinksCount: Int, units: Double): Boolean {
    return drinksCount > 0 || units > 0.0
}

fun getBarColor(colorType: MetricBarColor): Color = when (colorType) {
    MetricBarColor.TEAL -> AccentTeal
    MetricBarColor.GREEN -> StateLocked
    MetricBarColor.ORANGE -> JudgementWarn
    MetricBarColor.RED -> StateBad
}

@Composable
fun DayCard(
    daily: AssembledDaily?,
    modifier: Modifier = Modifier,
    dayKey: String = remember { todayKey() },
    settings: ScoringSettings? = null,
    drinksCount: Int? = null,
    onMetricClick: (MetricId) -> Unit = {},
    onDrinksClick: (() -> Unit)? = null,
    onResetToToday: (() -> Unit)? = null,
    consumedKcal: Double? = null,
    consumedProtein: Double? = null,
    // Null means "no meal today carries macro data", which is different from 0 g.
    // The pill shows an em dash for null and "0 g" for a real zero.
    consumedCarbs: Double? = null,
    consumedFat: Double? = null,
    // Steps arrive as a TOTAL, because DailyRepository already folds hand-entered
    // entries in. estimatedSteps is here only to explain the total in the breakdown
    // line ("8,412 device + 3,000 estimated") — it is NOT added to it again.
    stepsTotal: Double? = null,
    estimatedSteps: Int = 0,
    onAdjustStepsClick: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val effectiveSettings = remember(settings) {
        settings ?: SettingsStorage(context).loadSettings()
    }

    val totalSteps = stepsTotal ?: daily?.steps?.get(dayKey) ?: 0.0
    val deviceStepsVal = (totalSteps - estimatedSteps.toDouble()).coerceAtLeast(0.0)

    val isCurrentToday = dayKey == remember { todayKey() }

    // Hero calculations. Eaten now includes alcohol, so the hero agrees with the
    // food total rather than quietly excluding a drink.
    val kcalTarget = effectiveSettings.kcalTarget
    val kcalGreen = effectiveSettings.tolerances.kcalGreen
    val alcoholKcal = daily?.alcoholKcal?.get(dayKey) ?: 0.0
    val foodKcal = consumedKcal
        ?: foodKcalFromTotals(daily?.caloriesEaten?.get(dayKey), alcoholKcal)
    val totalKcal = foodKcal + alcoholKcal
    val kcalEaten = totalKcal.roundToInt()
    val heroSplitText = calorieSplitLabel(foodKcal, alcoholKcal)
    // Over the band's CEILING, not over the point target. Sam, 2026-11-25: "Band. For
    // sure. Better to have a range as a target than a fixed number or you can end up
    // obsessing over it." The app already judged with a band (kcalTarget +- kcalGreen);
    // it was only the DISPLAY that used a point, which is why 2,098 against 2,000 read
    // "98 over" in amber while squareBand() called the same day green.

    // HERO, 2026-11-24: "big n/n calories eaten Vs calorie target" (Sam).
    // Before this the card showed kcal-remaining as the hero AND kcal-eaten in a
    // Calories row underneath, so 1,934 appeared twice and 2,000 twice on one
    // screen. The hero owns calories outright now; the row is gone.
    //
    // The band sits on its own line rather than after a slash ("2,098 / 1,850-2,150")
    // because that string at 52sp + 20sp is wider than a phone. A line break cannot
    // overflow; a bet on font metrics I cannot measure here can.
    val heroEatenText = String.format(Locale.US, "%,d", kcalEaten)
    val heroBandText = calorieBandLabel(kcalTarget, kcalGreen)
    val heroCaptionText = calorieHeroCaption(kcalEaten, kcalTarget, kcalGreen)
    // The caption is a pill in EVERY range state now, not only over (2026-12-16,
    // run 254). Sam: "the 'x below/above range' needs to be in a pill regardless
    // of whether it's above range." Run 252 had given the badge to the overshoot
    // only, on the argument that a badge on "400 below range" at 8am is a
    // verdict on the clock. True, but it left the line changing SHAPE as the day
    // went on - a pill after 9pm and plain text before it, the same words in two
    // different kinds of box - and the card is supposed to read the same at any
    // hour. So the pill is constant; only its COLOUR follows the state: amber
    // over, green in range, neutral below. The colour is a judgement
    // (JudgementWarn/Good on text and badge only), the shape is not.
    val heroCaptionState = calorieCaptionState(kcalEaten, kcalTarget, kcalGreen)
    val heroCaptionFg: Color = calorieCaptionFg(heroCaptionState)
    val heroCaptionBg: Color = when (heroCaptionState) {
        CalorieCaptionState.OVER -> JudgementWarn.copy(alpha = 0.18f)
        CalorieCaptionState.IN_RANGE -> JudgementGood.copy(alpha = 0.15f)
        CalorieCaptionState.BELOW -> NeutralAttend.copy(alpha = 0.10f)
        CalorieCaptionState.NONE -> Color.Transparent
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppCardShape,
        colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
        // 1dp rim (run 254). With the page down to #0B0D10 the card is found by
        // this edge, not by being lighter than the page - the same hairline as
        // the day-streak pill and the divider inside the activity card.
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Column {
            // HERO TOP: eaten / target, the ticked counter, and Back to today
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    // Left: eyebrow + "eaten / target" + caption. Weighted so the
                    // tick counter on the right cannot be pushed off a narrow screen
                    // by a long calorie figure - the counter is the thing that would
                    // vanish.
                    Column(modifier = Modifier.weight(1f)) {
                        // Sam, 2026-11-24: "Can we have a 'Calories' eyebrow above
                        // the hero number too? Feels like a floating number
                        // otherwise." He is right - 66 / 2,000 is a big pair of
                        // numbers with nothing saying what they count. Sentence case
                        // and 12sp, per the v3 direction: an eyebrow is a label, not a
                        // section shout.
                        Text(
                            text = "Calories",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            // The fuel hue: the same colour the meal cards and the
                            // carbs pill use, so the top of Today and the food log
                            // read as the same subject.
                            color = DomainFuel,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                        // "727 kcal" on ONE line (2026-12-16, run 253, Gemini's
                        // mock). It was the number alone with the unit only in
                        // the band underneath, so the biggest figure on the
                        // screen had no unit of its own. The 52sp-plus-unit
                        // overflow that made us split it in November was a bet
                        // on 52sp + a 20sp band on one line with a tick counter
                        // beside it; the counter is gone and this is a 17sp
                        // unit on the same baseline, which fits a 360dp screen
                        // with room over.
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = heroEatenText,
                                fontSize = 52.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextForeground,
                                lineHeight = 52.sp
                            )
                            Text(
                                text = "kcal",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextMuted,
                                lineHeight = 22.sp,
                                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                            )
                        }
                        if (heroBandText != null) {
                            Text(
                                text = heroBandText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextMuted,
                                lineHeight = 22.sp
                            )
                        }
                        // "136 over range" as a pill (run 252; pill in every range
                        // state since run 254). Non-range captions ("nothing logged
                        // yet", "kcal eaten" with no target) stay plain text: they
                        // are not a statement about a band and have no state to
                        // colour.
                        if (heroCaptionState != CalorieCaptionState.NONE) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(heroCaptionBg)
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = heroCaptionText,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = heroCaptionFg
                                )
                            }
                        } else {
                            Text(
                                text = heroCaptionText,
                                fontSize = 13.sp,
                                color = TextMuted
                            )
                        }
                        // "1,391 food + 443 alcohol", only on days with a drink.
                        //
                        // Sam, 2026-11-26: "I don't think the alcohol calories are
                        // being added to the total any more? I can't see anywhere they
                        // are." They were being added - this line is what he used to be
                        // able to check it against, and run 226 deleted it with the
                        // calorie bar. A total that jumps 400 kcal with nothing on
                        // screen accounting for the jump is indistinguishable from a
                        // bug, whatever the arithmetic says.
                        if (heroSplitText != null) {
                            Text(
                                text = heroSplitText,
                                fontSize = 13.sp,
                                color = DomainDrink,
                                lineHeight = 17.sp
                            )
                        }
                    }

                    // Right: Back to today if this is not today.
                    //
                    // The checklist counter ("2 of 4 / done") was removed from here on
                    // Sam's instruction, 2026-11-25: "let's remove the checklist for
                    // now. I'm not using it and it's just taking up space." The counter
                    // was the only visible remnant of the checklist: it scored the day
                    // and made him work out the items.
                    if (!isCurrentToday && onResetToToday != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(SecondaryFill)
                                .border(BorderStroke(1.dp, BorderDefault), RoundedCornerShape(12.dp))
                                .clickable(onClick = onResetToToday)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Back to today",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextForeground
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // CONTINUOUS METRIC ROWS (Steps) + MACRO PILLS
                //
                // The Calories row was removed 2026-11-24: the hero now shows eaten /
                // target, so the row was printing the same two numbers again. Sam's
                // complaint was "too many numbers... hard to parse", and the row was
                // literally the hero in lower case.
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    // MACRO PILLS (Protein / Carbs / Fat)
                    //
                    // Sam, 2026-11-24: "I like the different coloured pills for the
                    // Protein, Carbs and Fats in BWS." Pills rather than three more
                    // rows because a macro is a category, not a sequence — rows made
                    // the card read as a list of chores. Colour here is a *category*
                    // cue, never a verdict: nothing turns red for being over a macro,
                    // same as the Progress report never judges direction.
                    val protRaw = consumedProtein ?: daily?.protein?.get(dayKey) ?: 0.0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MacroPill(
                            modifier = Modifier.weight(1f),
                            label = "Protein",
                            value = macroPillParts(protRaw, effectiveSettings.proteinTarget).first,
                            suffix = macroPillParts(protRaw, effectiveSettings.proteinTarget).second,
                            accent = MacroProtein,
                            fraction = macroFraction(protRaw, effectiveSettings.proteinTarget),
                            onClick = { onMetricClick(MetricId.PROTEIN) }
                        )
                        MacroPill(
                            modifier = Modifier.weight(1f),
                            label = "Carbs",
                            value = macroPillParts(consumedCarbs, effectiveSettings.carbTargetG).first,
                            suffix = macroPillParts(consumedCarbs, effectiveSettings.carbTargetG).second,
                            accent = MacroCarbs,
                            fraction = macroFraction(consumedCarbs, effectiveSettings.carbTargetG),
                            onClick = { onMetricClick(MetricId.CALORIES_EATEN) }
                        )
                        MacroPill(
                            modifier = Modifier.weight(1f),
                            label = "Fat",
                            value = macroPillParts(consumedFat, effectiveSettings.fatTargetG).first,
                            suffix = macroPillParts(consumedFat, effectiveSettings.fatTargetG).second,
                            accent = MacroFat,
                            fraction = macroFraction(consumedFat, effectiveSettings.fatTargetG),
                            onClick = { onMetricClick(MetricId.CALORIES_EATEN) }
                        )
                    }

                    // Steps LAST, below the macro pills.
                    //
                    // Sam, 2026-11-24: "move the steps and it's bar below the p/c/f."
                    // Order is now hero -> macros -> steps: the pills are what he acts
                    // on while eating, steps are what happens to him in the background.
                    // Steps row — keeps its bar. A step count is an accumulation
                    // you finish, so a bar genuinely answers "how far through the day
                    // am I".
                    val stepRaw = totalSteps
                    val stepTarget = effectiveSettings.stepTarget
                    val stepFraction = if (stepRaw > 0 && stepTarget > 0) (stepRaw.toFloat() / stepTarget.toFloat()).coerceIn(0f, 1f) else 0f
                    val stepColor = getBarColor(computeStepsBarColor(stepRaw, stepTarget))
                    DayCardBarRow(
                        icon = { FootstepsIcon(modifier = Modifier.size(14.dp), tint = DomainMove) },
                        // "Steps: 1,480 of 8,000" on the left, the link on the
                        // right (run 253). The label, the link and the numbers
                        // used to sit either side of a gap that put the link in
                        // the middle of a sentence - "Steps  Adjust steps ...
                        // 1,480 of 8,000".
                        label = "Steps:",
                        valueInline = true,
                        currentText = String.format(Locale.US, "%,d", totalSteps.roundToInt()),
                        targetText = "of %,d".format(Locale.US, stepTarget),
                        progressFraction = stepFraction,
                        fillColor = stepColor,
                        labelColor = DomainMove,
                        breakdownText = if (estimatedSteps > 0) {
                            "${String.format(Locale.US, "%,d", deviceStepsVal.roundToInt())} device + ${String.format(Locale.US, "%,d", estimatedSteps)} estimated"
                        } else null,
                        trailingAffordance = if (onAdjustStepsClick != null) {
                            {
                                Text(
                                    text = "Adjust steps",
                                    color = AccentTeal,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.clickable { onAdjustStepsClick() }
                                )
                            }
                        } else null,
                        onClick = { onMetricClick(MetricId.STEPS) }
                    )
                }
            }

            // PART 5 — DRINKS SECTION (hidden until >= 1 drink logged today)
            val todayUnits = daily?.alcoholUnits?.get(dayKey) ?: 0.0
            val todayKcal = daily?.alcoholKcal?.get(dayKey) ?: 0.0
            val todayDrinksCount = drinksCount ?: if (todayUnits > 0.0) kotlin.math.ceil(todayUnits).toInt() else 0

            if (isDrinksSectionVisible(todayDrinksCount, todayUnits)) {
                HorizontalDivider(color = BorderDefault, thickness = 1.dp)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDrinksClick?.invoke() ?: onMetricClick(MetricId.ALCOHOL_UNITS) }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WineIcon(modifier = Modifier.size(16.dp), tint = DomainDrink)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            // Sentence case, and the alcohol section's own hue. It
                            // was SHOUTING in grey, which is the same treatment as a
                            // form field label and the reason this block read as a
                            // warning rather than as part of the day.
                            text = "Drinks today",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DomainDrink,
                            letterSpacing = 0.sp
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DrinksStatChip(
                            modifier = Modifier.weight(1f),
                            value = "$todayDrinksCount",
                            label = "DRINKS"
                        )
                        DrinksStatChip(
                            modifier = Modifier.weight(1f),
                            value = if (todayUnits % 1.0 == 0.0) "${todayUnits.toInt()}" else "%.1f".format(Locale.US, todayUnits),
                            label = "UNITS"
                        )
                        DrinksStatChip(
                            modifier = Modifier.weight(1f),
                            value = String.format(Locale.US, "%,d", todayKcal.roundToInt()),
                            label = "KCAL"
                        )
                    }
                }
            }
        }
    }
}

/**
 * The second card on My Day: today's session, then Sleep | Weight.
 *
 * 2026-12-16: this used to be the bottom half of ONE card (hero + macros +
 * steps + training + sleep/weight + drinks all in a single Card). Gemini's
 * mock - which Sam asked to actually look like - splits it in two, and it
 * reads better: the first card is what he EATS, the second is the day's
 * context, which is what the screen is for. Nothing was added; the block is
 * the same code, moved into its own Card.
 */
@Composable
fun DayActivityCard(
    daily: AssembledDaily?,
    modifier: Modifier = Modifier,
    dayKey: String = remember { todayKey() },
    planName: String? = null,
    onMetricClick: (MetricId) -> Unit = {},
    onPlanEditorClick: (() -> Unit)? = null,
    onWeighInClick: (() -> Unit)? = null,
) {
    val isTrainingDay = planName != null && !planName.equals("Rest day", ignoreCase = true)

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppCardShape,
        colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Column {
            // PART 3 — TRAINING ROW
            DayCardTrainingRow(
                isTrainingDay = isTrainingDay,
                planName = planName,
                onClick = onPlanEditorClick
            )

            HorizontalDivider(color = BorderDefault, thickness = 1.dp)

            // PART 4 — CONTEXT TILES (two side-by-side)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Sleep Card
                val sleepNight = daily?.sleep?.get(dayKey)
                val hasSleepData = sleepNight != null && sleepNight.totalMin > 0
                val sleepPrimary = if (hasSleepData) {
                    val mins = sleepNight.totalMin.roundToInt()
                    "${mins / 60}h ${mins % 60}m"
                } else {
                    "—"
                }
                // Secondary used to read "last night", which told Sam nothing he did
                // not already know from the word "Sleep" above it. Deep sleep is a
                // real stage value already in the record and never shown anywhere;
                // "1h 4m deep" is a fact worth glancing at. Falls back to the old line
                // when the watch did not share stages (deepMin == 0).
                val sleepSecondary = when {
                    !hasSleepData -> "syncs overnight"
                    else -> sleepDeepLabel(sleepNight.deepMin) ?: "last night"
                }

                DayCardContextCard(
                    modifier = Modifier.weight(1f),
                    icon = { MoonIcon(modifier = Modifier.size(14.dp), tint = DomainSleep) },
                    label = "Sleep",
                    value = sleepPrimary,
                    secondaryText = sleepSecondary,
                    accent = DomainSleep,
                    onClick = { onMetricClick(MetricId.SLEEP) }
                )

                // Hairline between the two tiles, not a card edge.
                Box(
                    modifier = Modifier
                        .padding(horizontal = 14.dp)
                        .width(1.dp)
                        .height(40.dp)
                        .background(BorderDefault)
                )

                // Weight Card
                val todayWeight = daily?.weight?.get(dayKey)
                val todayBf = daily?.bodyFat?.get(dayKey)
                val hasWeightToday = todayWeight != null && todayWeight > 0.0

                // "No weigh-in yet" as the *value* needed 14sp to fit and still read
                // as a sentence where a figure belongs. The value slot now always
                // holds a figure-shaped thing; the explanation moved below it.
                val weightPrimary = if (hasWeightToday) "%.1f kg".format(Locale.US, todayWeight) else "—"
                val weightSecondary = if (hasWeightToday && todayBf != null && todayBf > 0.0) {
                    "%.1f%% body fat".format(Locale.US, todayBf)
                } else if (hasWeightToday) {
                    "Logged"
                } else {
                    "Tap to weigh in"
                }

                DayCardContextCard(
                    modifier = Modifier.weight(1f),
                    icon = { ScaleIcon(modifier = Modifier.size(14.dp), tint = DomainBody) },
                    label = "Weight",
                    value = weightPrimary,
                    secondaryText = weightSecondary,
                    accent = DomainBody,
                    onClick = onWeighInClick
                )
            }
        }
    }
}

/**
 * Food calories recovered from a snapshot total that already includes alcohol.
 *
 * Daily.caloriesEaten deliberately adds drink kcal ("a pint is energy in, MFP
 * parity"), so the alcohol rollup has to come back out before alcohol is added
 * again — otherwise a four-pint Saturday counts its beer twice. The coerceAtLeast
 * matters: a snapshot whose alcohol exceeds its own total (a rollup that outran a
 * sync) would otherwise produce negative food intake.
 */
fun foodKcalFromTotals(caloriesEaten: Double?, alcoholKcal: Double): Double =
    ((caloriesEaten ?: 0.0) - alcoholKcal).coerceAtLeast(0.0)

/**
 * "1,391 food + 443 alcohol", or null when the day has no drinks.
 *
 * The composition, not a second total: it exists so a hero that jumps by 400 kcal
 * says why. Null rather than "1,391 food + 0 alcohol" because a breakdown that is
 * always on screen is the "too many numbers" problem (Sam, 2026-11-24) again.
 */
fun calorieSplitLabel(foodKcal: Double, alcoholKcal: Double): String? {
    if (alcoholKcal <= 0.0) return null
    return String.format(
        Locale.US,
        "%,d food + %,d alcohol",
        foodKcal.roundToInt(),
        alcoholKcal.roundToInt()
    )
}

/**
 * Total intake for the food log's big number: food plus drink kcal.
 *
 * The food log used to show food only while My Day showed food + alcohol, so the
 * same day read differently on two screens and the smaller figure was the one
 * above the add button. Alcohol has no protein, carbs or fat, so the macro rows
 * stay food-only - only the energy total is additive.
 */
fun totalIntakeKcal(foodKcal: Int, alcoholKcal: Int): Int =
    foodKcal + alcoholKcal.coerceAtLeast(0)

/**
 * The calorie target as the range the app already judges against: target +- green.
 *
 * Sam, 2026-11-25: "Band. For sure. Better to have a range as a target than a fixed
 * number or you can end up obsessing over it." The band is not a new policy - it is
 * the one squareBand() has used since 2026-10-14 (|v - kcalTarget| <= kcalGreen is
 * green). The card was the only place still pretending the target was a point.
 *
 * Null when there is no target. A zero tolerance collapses to a single value rather
 * than printing "2,000-2,000", which would look like a bug rather than a setting.
 */
fun calorieBandLabel(target: Int, green: Int): String? {
    if (target <= 0) return null
    val g = green.coerceAtLeast(0)
    if (g == 0) return "%,d kcal".format(Locale.US, target)
    val lower = (target - g).coerceAtLeast(0)
    return "%,d\u2013%,d kcal".format(Locale.US, lower, target + g)
}

/**
 * The line under the calorie band: where today sits relative to it.
 *
 * Three states, and "in range" is deliberately the ordinary one. 2,098 against a
 * 2,000 target with a 150 band is inside it - the old caption called that same day
 * "98 over" while squareBand() called it green, so the card was judging him more
 * harshly than its own maths. The display now agrees with the judgement.
 *
 * "nothing logged yet" rather than a figure, because "1,850 below range" at 8am reads
 * as a failure when it is simply the start of a day.
 */
fun calorieHeroCaption(eaten: Int, target: Int, green: Int = 150): String {
    if (target <= 0) return "kcal eaten"
    if (eaten <= 0) return "nothing logged yet"
    val g = green.coerceAtLeast(0)
    val lower = (target - g).coerceAtLeast(0)
    val upper = target + g
    return when {
        eaten > upper -> "%,d over range".format(Locale.US, eaten - upper)
        eaten < lower -> "%,d below range".format(Locale.US, lower - eaten)
        else -> "in range"
    }
}

/**
 * Which of the three band states the hero caption is describing, or NONE when
 * there is no band to describe (no target, or nothing logged yet).
 *
 * Exists so the pill's COLOUR can be chosen from the state without the caption
 * text being parsed back out of a formatted string.
 */
enum class CalorieCaptionState { OVER, IN_RANGE, BELOW, NONE }

fun calorieCaptionState(eaten: Int, target: Int, green: Int = 150): CalorieCaptionState {
    if (target <= 0 || eaten <= 0) return CalorieCaptionState.NONE
    val g = green.coerceAtLeast(0)
    val lower = (target - g).coerceAtLeast(0)
    val upper = target + g
    return when {
        eaten > upper -> CalorieCaptionState.OVER
        eaten < lower -> CalorieCaptionState.BELOW
        else -> CalorieCaptionState.IN_RANGE
    }
}

/**
 * The colour of a band statement for a given state - the ONE rule, shared by the
 * Day card's pill and the Food tab's hero (run 255).
 *
 * Amber over, green in range, neutral below. Colour is the judgement; the shape
 * of the pill is not (run 254).
 */
fun calorieCaptionFg(state: CalorieCaptionState): Color = when (state) {
    CalorieCaptionState.OVER -> JudgementWarn
    CalorieCaptionState.IN_RANGE -> JudgementGood
    CalorieCaptionState.BELOW -> NeutralAttend
    CalorieCaptionState.NONE -> TextMuted
}

/**
 * The Food tab's REMAINING headline, in the same words the Day card's pill uses.
 *
 * Sam, 2026-12-16: "My day and the food page show different amounts left in the
 * calorie pool" - My Day read "324 below range" and the Food tab "474 of 1,700
 * kcal", because the Food tab never read kcalGreen at all. Both now measure
 * against the band and print the same sentence.
 *
 * [big] is the number to set large (null when there is no number to print: in
 * range, or nothing logged yet); [label] is the words that follow it.
 */
data class RemainingHeadline(val big: String?, val label: String)

fun calorieRemainingHeadline(eaten: Int, target: Int, green: Int = 150): RemainingHeadline {
    if (target <= 0) {
        val big = if (eaten > 0) String.format(Locale.US, "%,d", eaten) else null
        return RemainingHeadline(big, "kcal eaten")
    }
    if (eaten <= 0) return RemainingHeadline(null, "nothing logged yet")
    val g = green.coerceAtLeast(0)
    val lower = (target - g).coerceAtLeast(0)
    val upper = target + g
    return when {
        eaten > upper -> RemainingHeadline(String.format(Locale.US, "%,d", eaten - upper), "over range")
        eaten < lower -> RemainingHeadline(String.format(Locale.US, "%,d", lower - eaten), "below range")
        else -> RemainingHeadline(null, "in range")
    }
}

/**
 * "1h 04m deep", or null when the watch did not share sleep stages.
 *
 * A sleep tile that says "last night" is telling Sam something he already knows from
 * the word "Sleep" directly above it. Deep sleep is in the record and never shown
 * anywhere, so it earns the line. Null rather than "0m deep" when the source has no
 * stage data - zero minutes of deep sleep is a claim about his sleep, not the data.
 */
fun sleepDeepLabel(deepMin: Double): String? {
    if (deepMin <= 0.0) return null
    val total = deepMin.roundToInt()
    return "%dh %02dm deep".format(Locale.US, total / 60, total % 60)
}

/**
 * What a macro pill says. "92 / 160 g" when there is a target, just "92 g" when
 * there is not, and "—" when nothing has been logged with macro data at all.
 *
 * The em dash matters: a card full of meals logged before macro capture existed
 * would otherwise claim 0 g of carbs, which reads as a fact about Sam's diet
 * rather than a fact about the data.
 */
fun macroPillValue(consumed: Double?, target: Int): String {
    val (numerator, suffix) = macroPillParts(consumed, target)
    return if (suffix != null) "$numerator $suffix" else numerator
}

/**
 * The macro tile's value as two pieces, so the tile can set them at two sizes.
 *
 * Sam, 2026-12-16 (run 254 screenshot): the protein tile read "142 / 15…" -
 * the one macro with a three-digit target was the one that lost it, because
 * the whole string was 15sp bold in an ~80dp tile with maxLines = 1. Split, the
 * eaten number keeps 15sp and "/ 157 g" steps down to 12sp muted, which fits
 * with room to spare (Compose 1.7 has no auto-size to fall back on).
 *
 * Returns (numerator, suffix); suffix is null when there is no target to show.
 */
fun macroPillParts(consumed: Double?, target: Int): Pair<String, String?> {
    val grams = consumed?.roundToInt()
    return when {
        grams == null -> if (target > 0) "\u2014" to "/ %,d g".format(Locale.US, target) else "\u2014" to null
        target > 0 -> "%,d".format(Locale.US, grams) to "/ %,d g".format(Locale.US, target)
        else -> "%,d g".format(Locale.US, grams) to null
    }
}


@Composable
private fun MacroPill(
    label: String,
    value: String,
    /** "/ 157 g" or null - set at 12sp muted under the 15sp value (run 255). */
    suffix: String?,
    accent: Color,
    /** Consumed / target, clamped; null when there is no target or no data. */
    fraction: Float?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) 0.65f else 1f,
        animationSpec = tween(80),
        label = "macroPillAlpha"
    )

    Column(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(14.dp))
            // A tinted PANEL, not a wash (2026-12-16, run 252). The pill was
            // accent at 13% alpha over the card, which is a difference of about
            // eight RGB points - present in the code, invisible on the phone.
            // Sam: "the UI doesn't really look any different". The mock's tiles
            // are solid panels of the macro's own hue, and that is what makes
            // the row read as three coloured blocks instead of three grey ones.
            // 0.22 is the strength: enough to be a block, low enough that the
            // 15sp value still clears it on contrast.
            .background(domainSurface(accent, 0.22f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = accent
        )
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextForeground,
                maxLines = 1
            )
            if (suffix != null) {
                Text(
                    text = suffix,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextMuted,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 3.dp, bottom = 1.dp)
                )
            }
        }
        // Progress bar, 4dp, in the macro's OWN hue and never a judgement colour.
        //
        // Sam, 2026-11-24: "nothing turns red for being over a macro" - the pill
        // has always been a category cue, and a bar under a number is the one
        // thing most likely to be read as a scoreboard. The bar says "how far
        // through the day's protein am I", which is the same job the steps bar
        // does, and it stops at the end of the track whether or not the target
        // was met. The track is the hue at low alpha so an empty day still looks
        // like a tile rather than a hole.
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.26f))
        ) {
            if (fraction != null && fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = fraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(accent)
                )
            }
        }
    }
}

/**
 * Consumed / target as the fill fraction of a macro bar.
 *
 * Null when there is no target (a bar can only be "how full" against
 * something) or no data at all - which is a different thing from 0 g, the
 * same distinction macroPillValue makes with its em dash. Over target is 1.0,
 * not more: the bar has no room to say "400% of protein" and trying to would
 * just paint over the tile.
 */
fun macroFraction(consumed: Double?, target: Int): Float? {
    if (consumed == null || target <= 0) return null
    return (consumed / target).toFloat().coerceIn(0f, 1f)
}

@Composable
private fun DayCardBarRow(
    icon: @Composable () -> Unit,
    label: String,
    currentText: String,
    targetText: String,
    progressFraction: Float,
    fillColor: Color,
    secondaryFraction: Float = 0f,
    secondaryColor: Color = TextMuted,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    breakdownText: String? = null,
    trailingAffordance: (@Composable () -> Unit)? = null,
    // Steps put the count beside the label ("Steps: 1,480 of 8,000") and the
    // link at the far right. Every other row keeps the count right-aligned.
    valueInline: Boolean = false,
    // Steps keep their bar: a step count is an accumulation you finish, so a bar
    // genuinely answers "how far through the day am I". Calories and protein do not
    // — a half-full calorie bar at 6pm reads as a verdict on a target you may not
    // even be chasing, and two of them side by side turn Today into a scoreboard.
    // Those rows show the two numbers and what's left, and nothing else.
    showBar: Boolean = true,
    quietNote: String? = null,
    // Optional domain hue for the label. Steps pass DomainMove so the row is
    // findable at a glance; the fill colour stays threshold-based, because a bar
    // is a judgement about progress and a hue is not.
    labelColor: Color = TextForeground,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (isPressed) 0.70f else 1f,
        animationSpec = tween(80),
        label = "rowAlpha"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val valueCluster: @Composable () -> Unit = {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = currentText,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextForeground
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = targetText,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        color = TextMuted
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                icon()
                Text(
                    text = label,
                    fontSize = 13.sp,
                    color = labelColor,
                    fontWeight = FontWeight.SemiBold
                )
                if (valueInline) {
                    valueCluster()
                } else if (trailingAffordance != null) {
                    trailingAffordance()
                }
            }

            if (valueInline) {
                if (trailingAffordance != null) trailingAffordance()
            } else {
                valueCluster()
            }
        }

        if (showBar) {
            Spacer(modifier = Modifier.height(8.dp))

            // 6dp Progress Bar with Track token
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Track)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    val rawPrimary = progressFraction.coerceAtLeast(0f)
                    val rawSecondary = secondaryFraction.coerceAtLeast(0f)
                    val total = rawPrimary + rawSecondary
                    val scale = if (total > 1f) 1f / total else 1f
                    val primary = if (rawPrimary > 0f) maxOf(rawPrimary * scale, 0.02f) else 0f
                    val secondary = if (rawSecondary > 0f) maxOf(rawSecondary * scale, 0.02f) else 0f
                    val rest = (1f - primary - secondary).coerceAtLeast(0f)
                    if (primary > 0f) Box(Modifier.fillMaxHeight().weight(primary).background(fillColor))
                    if (secondary > 0f) Box(Modifier.fillMaxHeight().weight(secondary).background(secondaryColor))
                    if (rest > 0f) Box(Modifier.fillMaxHeight().weight(rest))
                }
            }
        }

        val note = listOfNotNull(quietNote, breakdownText).joinToString("  ·  ").ifEmpty { null }
        if (note != null) {
            Spacer(modifier = Modifier.height(if (showBar) 4.dp else 3.dp))
            Text(
                text = note,
                fontSize = 12.sp,
                color = TextMuted,
                fontWeight = FontWeight.Normal
            )
        }
    }
}

@Composable
private fun DayCardTrainingRow(
    isTrainingDay: Boolean,
    planName: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (isPressed && isTrainingDay) 0.70f else 1f,
        animationSpec = tween(80),
        label = "trainingRowAlpha"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .graphicsLayer { this.alpha = alpha }
            .then(
                if (isTrainingDay && onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (isTrainingDay) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(SecondaryFill),
                    contentAlignment = Alignment.Center
                ) {
                    DashedCircleIcon(
                        modifier = Modifier.size(40.dp),
                        tint = TextMuted.copy(alpha = 0.5f)
                    )
                    DumbbellIcon(
                        modifier = Modifier.size(16.dp),
                        tint = TextMuted
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(SecondaryFill),
                    contentAlignment = Alignment.Center
                ) {
                    BedIcon(
                        modifier = Modifier.size(16.dp),
                        tint = TextMuted
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text(
                    text = if (isTrainingDay) (planName ?: "Training") else "Rest day",
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isTrainingDay) "Tap to log your session" else "No session planned",
                    fontSize = 12.sp,
                    lineHeight = 14.sp,
                    color = TextMuted
                )
            }
        }

        if (isTrainingDay) {
            ChevronRightIcon(
                modifier = Modifier.size(16.dp),
                tint = TextMuted.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun DayCardContextCard(
    icon: @Composable () -> Unit,
    label: String,
    value: String,
    secondaryText: String,
    accent: Color,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.70f else 1f,
        animationSpec = tween(80),
        label = "contextCardAlpha"
    )

    // NOT a Card any more (2026-12-16): a column on the parent card, split from
    // its neighbour by a hairline. See the comment at the call site.
    Column(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Icon + label on one line. They were stacked (icon above the number, no
            // label at all), which is why these two cards read as mystery tiles: a
            // moon and a pair of scales, then a number, then a fragment of context.
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    // The domain hue on the label, at full strength: this is the
                    // name of the card, so it is the one element that should say
                    // "I am the sleep card" from across the room.
                    color = accent,
                    maxLines = 1
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            // 20sp, up from 15sp. On the hero card the divider between "a number you
            // glance at" and "a number you read" was size, and these were on the
            // wrong side of it. No length-based size hack any more - the strings are
            // built here, so a long one is a bug to fix, not a font size to shrink.
            Text(
                text = value,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                color = TextForeground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = secondaryText,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DrinksStatChip(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = TextForeground
            )
            Text(
                text = label.uppercase(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextMuted,
                letterSpacing = 1.sp
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DayCardEmptyPreview() {
    ScatterFitTheme {
        DayCard(
            daily = null,
            dayKey = "2026-10-14"
        )
    }
}

@Preview(showBackground = true)
@Composable
fun DayCardPartialPreview() {
    ScatterFitTheme {
        val today = "2026-10-14"
        val mockDaily = AssembledDaily(
            steps = mapOf(today to 8400.0),
            caloriesEaten = mapOf(today to 1950.0),
            protein = mapOf(today to 92.0),
            sleep = mapOf(today to SleepNight(today, 460.0, 60.0, 90.0, 260.0, 50.0, "${today}T07:00:00Z")),
            trainingMinutes = mapOf(today to 0.0),
            alcoholUnits = mapOf(today to 2.0),
            alcoholKcal = mapOf(today to 140.0),
            weight = mapOf("2026-10-12" to 76.4),
            zoneBounds = ZoneBounds(130, 145, 160, 175),
            zone = ZoneId.of("UTC")
        )
        DayCard(
            daily = mockDaily,
            dayKey = today
        )
        DayActivityCard(
            daily = mockDaily,
            dayKey = today,
            planName = "Hypertrophy Push"
        )
    }
}

@Preview(showBackground = true)
@Composable
fun DayCardCompletePreview() {
    ScatterFitTheme {
        val today = "2026-10-14"
        val mockDaily = AssembledDaily(
            steps = mapOf(today to 10500.0),
            caloriesEaten = mapOf(today to 2000.0),
            protein = mapOf(today to 160.0),
            sleep = mapOf(today to SleepNight(today, 490.0, 80.0, 100.0, 260.0, 50.0, "${today}T07:00:00Z")),
            trainingMinutes = mapOf(today to 45.0),
            weight = mapOf(today to 76.4),
            bodyFat = mapOf(today to 18.2),
            zoneBounds = ZoneBounds(130, 145, 160, 175),
            zone = ZoneId.of("UTC")
        )
        DayCard(
            daily = mockDaily,
            dayKey = today
        )
        DayActivityCard(
            daily = mockDaily,
            dayKey = today,
            planName = "Rest day"
        )
    }
}
