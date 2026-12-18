package com.scatterbrain.scatterfit.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.KeyboardType
import com.scatterbrain.scatterfit.data.DailyRepository
import com.scatterbrain.scatterfit.data.OffNutriments
import com.scatterbrain.scatterfit.data.OpenFoodFactsClient
import com.scatterbrain.scatterfit.data.ProductResult
import com.scatterbrain.scatterfit.data.derivePortionPresets
import com.scatterbrain.scatterfit.data.filterFuzzy
import com.scatterbrain.scatterfit.data.formatAmount
import com.scatterbrain.scatterfit.data.resolvePortionAmount
import com.scatterbrain.scatterfit.data.scaleNutriments
import kotlin.math.abs
import kotlin.math.roundToInt
import java.util.UUID
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scatterbrain.scatterfit.core.ScoringSettings
import com.scatterbrain.scatterfit.core.todayKey
import com.scatterbrain.scatterfit.ui.theme.AccentTeal
import com.scatterbrain.scatterfit.ui.theme.AppBackground
import com.scatterbrain.scatterfit.ui.theme.AppCardShape
import com.scatterbrain.scatterfit.ui.theme.BorderDefault
import com.scatterbrain.scatterfit.ui.theme.BorderInput
import com.scatterbrain.scatterfit.ui.theme.DarkCardSurface
import com.scatterbrain.scatterfit.ui.theme.domainSurface
import com.scatterbrain.scatterfit.ui.theme.JudgementGood
import com.scatterbrain.scatterfit.ui.theme.JudgementWarn
import com.scatterbrain.scatterfit.ui.theme.MacroCarbs
import com.scatterbrain.scatterfit.ui.theme.MacroFat
import com.scatterbrain.scatterfit.ui.theme.MacroProtein
import com.scatterbrain.scatterfit.ui.theme.SecondaryFill
import com.scatterbrain.scatterfit.ui.theme.StateBad
import com.scatterbrain.scatterfit.ui.theme.TealHighlight
import com.scatterbrain.scatterfit.ui.theme.TextForeground
import com.scatterbrain.scatterfit.ui.theme.TextMuted
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

import androidx.compose.ui.platform.LocalContext
import com.scatterbrain.scatterfit.data.SettingsStorage

enum class MacroCardMode { CONSUMED, REMAINING }

fun formatMacroTarget(target: Int?): String =
    if (target != null && target > 0) "${target}g" else "—"

/**
 * Rounds a list of kcal values so the displayed integers ADD UP.
 *
 * Sam, 2026-12-16: the Food tab's meal chips read 727 + 413 + 85 = 1,225 while
 * the hero above them said 1,226. Each chip rounded its own meal's sum and the
 * hero rounded the day's, so three roundings can drift a whole kcal apart from
 * the number the screen is about. Largest-remainder apportionment: floor every
 * value, then hand the leftover units to the values with the biggest fractional
 * parts. The sum is always the rounded day total.
 */
fun apportionRounded(values: List<Double>): List<Int> {
    if (values.isEmpty()) return emptyList()
    val floors = values.map { kotlin.math.floor(it).toInt() }.toMutableList()
    var leftover = values.sum().roundToInt() - floors.sum()
    val byRemainder = values.indices.sortedByDescending { values[it] - kotlin.math.floor(values[it]) }
    var i = 0
    while (leftover > 0) {
        floors[byRemainder[i % byRemainder.size]]++
        leftover--
        i++
    }
    while (leftover < 0) {
        floors[byRemainder[byRemainder.size - 1 - (i % byRemainder.size)]]--
        leftover++
        i++
    }
    return floors
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FoodHomeScreen(
    viewModel: FoodTrackerViewModel,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    settings: ScoringSettings? = null,
) {
    BackHandler(onBack = onBackClick)

    val context = LocalContext.current
    val currentSettings = remember(settings) {
        settings ?: SettingsStorage(context).loadSettings()
    }

    val storedMeals by viewModel.mealsForDay.collectAsState()
    val mealHistory by viewModel.mealHistory.collectAsState()
    // Sampled once per composition: recomputed inside the item loop it would drift
    // mid-scroll and shuffle the order under the finger.
    val nowMs = remember { System.currentTimeMillis() }
    val recipes by viewModel.recipes.collectAsState()
    val favourites by viewModel.favourites.collectAsState()
    val repoDaily by DailyRepository.daily.collectAsState()

    val activeDay = viewModel.activeDayKey
    val today = remember { todayKey() }

    val pipelineMeals = repoDaily?.meals?.get(activeDay) ?: emptyList()

    // External third-party HC meals (e.g. MyFitnessPal) that are NOT local to ScatterFit:
    val externalHcMeals = remember(pipelineMeals, activeDay) {
        pipelineMeals
            .filterNot { entry ->
                val src = entry.source.lowercase()
                src == "local" || src == "app" || src.contains("scatterfit")
            }
            .map { it.toLoggedMeal(activeDay) }
    }

    // Single source of truth: every food list on Food home derives from storedMeals (+ external entries)
    val displayMeals = remember(storedMeals, externalHcMeals) {
        storedMeals + externalHcMeals
    }

    // Pending delete + undo state (5 second timeout)
    var pendingDeletedMeal by remember { mutableStateOf<LoggedMeal?>(null) }
    var undoSecondsRemaining by remember { mutableIntStateOf(5) }

    LaunchedEffect(pendingDeletedMeal) {
        if (pendingDeletedMeal != null) {
            undoSecondsRemaining = 5
            while (undoSecondsRemaining > 0 && pendingDeletedMeal != null) {
                delay(1000L)
                undoSecondsRemaining--
            }
            if (pendingDeletedMeal != null) {
                pendingDeletedMeal = null
            }
        }
    }

    var macroMode by remember { mutableStateOf(MacroCardMode.CONSUMED) }

    // Inline logging / entry mode
    var editingMealId by remember { mutableStateOf<String?>(null) }

    // Search bar & OFF states
    var searchQuery by remember { mutableStateOf("") }
    val canonicalQuery = com.scatterbrain.scatterfit.data.normaliseQuery(searchQuery)
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var barcodeNotFound by viewModel::barcodeNotFound
    var pendingConfirmProduct by viewModel::pendingConfirmProduct

    // A single funnel for every path that opens the confirm card (barcode,
    // preset, OFF product, recents, generic, and editing an existing row).
    //
    // It used to also carry the meal SECTION the card belonged to, so a food
    // picked for Snacks appeared under Snacks rather than off-screen above the
    // FOOD LOG header (Sam, 2026-11-24). The four sections are one timeline now,
    // so there is one place the card can go - the top of the list, where the "+"
    // is tapped.
    fun showConfirm(product: ProductResult) {
        pendingConfirmProduct = product
    }
    var offResults by remember { mutableStateOf<List<ProductResult>>(emptyList()) }
    var offUnavailable by remember { mutableStateOf(false) }
    var isSearchingOff by remember { mutableStateOf(false) }
    var searchHasExecuted by remember { mutableStateOf(false) }

    // Bottom sheet state for the "+" button
    var isSheetOpen by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    // The search results scroll inside a ModalBottomSheet, and the sheet reads a
    // downward drag as "swipe to dismiss". Anything the list cannot consume - the
    // drag left over once it reaches its top, and the fling after a scroll to the
    // bottom - is handed straight to the sheet, so scrolling back up closed the
    // sheet and threw the query away (Sam, 2026-12-15, and again 2026-12-17).
    //
    // Swallowing the leftover here keeps it inside the list. Closing is still the
    // scrim, the drag handle and Back, so the sheet loses nothing it should have.
    val sheetScrollGuard = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (available.y > 0f) Offset(0f, available.y) else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                Velocity(0f, available.y)
        }
    }

    // Debounced text search to Open Food Facts (400ms)
    LaunchedEffect(canonicalQuery) {
        offUnavailable = false
        if (canonicalQuery.length >= 2) {
            delay(400L)
            isSearchingOff = true
            when (val outcome = OpenFoodFactsClient.searchWithFallback(canonicalQuery)) {
                is com.scatterbrain.scatterfit.data.OffSearchOutcome.Results -> {
                    offResults = outcome.items.take(8)
                    offUnavailable = false
                }
                is com.scatterbrain.scatterfit.data.OffSearchOutcome.NoMatches -> {
                    offResults = emptyList()
                    offUnavailable = false
                }
                is com.scatterbrain.scatterfit.data.OffSearchOutcome.Unavailable -> {
                    offResults = emptyList()
                    offUnavailable = true
                }
            }
            isSearchingOff = false
            searchHasExecuted = true
        } else {
            offResults = emptyList()
            offUnavailable = false
            isSearchingOff = false
            searchHasExecuted = false
        }
    }

    // Full screen camera overlay for barcode scanning
    if (showBarcodeScanner) {
        BarcodeScannerOverlay(
            onBarcodeDetected = { barcode ->
                showBarcodeScanner = false
                scope.launch {
                    val product = OpenFoodFactsClient.lookupBarcode(barcode)
                    if (product != null) {
                        showConfirm(product)
                        barcodeNotFound = false
                    } else {
                        barcodeNotFound = true
                    }
                    searchQuery = "" // Clear the query field in both cases
                }
            },
            onDismiss = { showBarcodeScanner = false }
        )
        return
    }

    // Date formatting for Day Header: e.g. "Today, Oct 17"
    val dateHeaderLabel = remember(activeDay, today) {
        runCatching {
            val date = LocalDate.parse(activeDay)
            val todayDate = LocalDate.parse(today)
            val formatted = date.format(DateTimeFormatter.ofPattern("MMM d", Locale.US))
            when (date) {
                todayDate -> "Today, $formatted"
                todayDate.minusDays(1) -> "Yesterday, $formatted"
                todayDate.plusDays(1) -> "Tomorrow, $formatted"
                else -> "${date.format(DateTimeFormatter.ofPattern("EEE", Locale.US))}, $formatted"
            }
        }.getOrDefault(activeDay)
    }

    // Totals for active day derived directly from displayMeals for immediate 0ms updates.
    //
    // Drink kcal joins the ENERGY total only. The food log used to show food alone
    // while My Day and the scoring layer used food + alcohol, so one day read two
    // different ways and the smaller number sat above the add button. Macros stay
    // food-only: alcohol carries no protein, carbs or fat, so padding them would be
    // inventing grams that were never eaten.
    val dayAlcoholKcal = (repoDaily?.alcoholKcal?.get(activeDay) ?: 0.0).roundToInt()
    val totalKcal = totalIntakeKcal(displayMeals.sumOf { it.kcal }.roundToInt(), dayAlcoholKcal)

    // What each meal's row and its section's chip print (run 255). Apportioned
    // so the chips add up to the hero and the rows add up to the chip: the day
    // total stays roundToInt(sum) - the same number My Day prints - and the
    // parts are made to agree with it instead of each rounding on its own.
    val shownMealKcal = remember(displayMeals) {
        val apportioned = apportionRounded(displayMeals.map { it.kcal })
        displayMeals.mapIndexed { i, m -> m.id to apportioned[i] }.toMap()
    }
    val totalProtein = displayMeals.sumOf { it.protein ?: 0.0 }.roundToInt()
    val totalCarbs = displayMeals.sumOf { it.carbs ?: 0.0 }.roundToInt()
    val totalFat = displayMeals.sumOf { it.fat ?: 0.0 }.roundToInt()

    val kcalTarget = currentSettings.kcalTarget
    val proteinTarget = currentSettings.proteinTarget
    val carbTarget = currentSettings.carbTargetG.takeIf { it > 0 }
    val fatTarget = currentSettings.fatTargetG.takeIf { it > 0 }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = AppBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = TextForeground
                    )
                }
                Text(
                    text = "Food",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextForeground
                )
                // Spacer for balanced center alignment
                Spacer(modifier = Modifier.size(48.dp))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. DAY HEADER: "< Today, Oct 17 >"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val prevDay = runCatching {
                                LocalDate.parse(activeDay).minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE)
                            }.getOrDefault(activeDay)
                            viewModel.setDayKey(prevDay)
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Text("‹", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextForeground)
                    }

                    Text(
                        text = dateHeaderLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextForeground
                    )

                    IconButton(
                        onClick = {
                            val nextDay = runCatching {
                                LocalDate.parse(activeDay).plusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE)
                            }.getOrDefault(activeDay)
                            viewModel.setDayKey(nextDay)
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Text("›", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = TextForeground)
                    }
                }

                // 2. MACRO CARD (the BWS hero)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppCardShape,
                    colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
                    border = BorderStroke(1.dp, BorderDefault)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Toggle: CONSUMED | REMAINING
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(SecondaryFill)
                                .border(BorderStroke(1.dp, BorderDefault), RoundedCornerShape(8.dp))
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (macroMode == MacroCardMode.CONSUMED) TealHighlight else Color.Transparent)
                                    .clickable { macroMode = MacroCardMode.CONSUMED }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "CONSUMED",
                                    fontSize = 12.sp,
                                    fontWeight = if (macroMode == MacroCardMode.CONSUMED) FontWeight.Bold else FontWeight.Medium,
                                    color = if (macroMode == MacroCardMode.CONSUMED) Color.Black else TextMuted
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (macroMode == MacroCardMode.REMAINING) TealHighlight else Color.Transparent)
                                    .clickable { macroMode = MacroCardMode.REMAINING }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "REMAINING",
                                    fontSize = 12.sp,
                                    fontWeight = if (macroMode == MacroCardMode.REMAINING) FontWeight.Bold else FontWeight.Medium,
                                    color = if (macroMode == MacroCardMode.REMAINING) Color.Black else TextMuted
                                )
                            }
                        }

                        // HERO - the BAND, not the point (2026-12-16, run 255).
                        //
                        // Sam, looking at 254: "My day and the food page show
                        // different amounts left in the calorie pool." The Day
                        // card read "324 below range" (1,550 - 1,226, the floor
                        // of the band); this card read "474 of 1,700 kcal"
                        // (1,700 - 1,226, the point). Both sums were right and
                        // they answered different questions, because this code
                        // never read kcalGreen at all - and isOverGoal was
                        // totalKcal > kcalTarget, so at 1,701 it turned StateBad
                        // red and read "1 kcal over 1,700" while squareBand()
                        // and My Day still said in range until 1,850. The same
                        // defect run 236 fixed on the Day card, never fixed here.
                        //
                        // Both screens now print the SAME SENTENCE from the same
                        // helpers in DayCard.kt (calorieHeroCaption,
                        // calorieBandLabel, calorieCaptionState). Sam picked the
                        // sentence over "624 left": two screens, one ruler.
                        val kcalGreen = currentSettings.tolerances.kcalGreen
                        val isRemaining = macroMode == MacroCardMode.REMAINING
                        val bandLabel = calorieBandLabel(kcalTarget, kcalGreen)
                        val captionState = calorieCaptionState(totalKcal, kcalTarget, kcalGreen)
                        val captionColor = calorieCaptionFg(captionState)
                        val bandSentence = calorieHeroCaption(totalKcal, kcalTarget, kcalGreen)
                        val remainingHeadline = calorieRemainingHeadline(totalKcal, kcalTarget, kcalGreen)

                        // The bar is "how far through the band am I" - the same
                        // reading in both modes - and it is FULL at the top of the
                        // band (1,850), not at the point (1,700): a bar reaching
                        // 100% while the caption still says "in range" would be
                        // the same disagreement in pixels.
                        val bandCeiling = kcalTarget + kcalGreen.coerceAtLeast(0)
                        val barFillFraction = if (bandCeiling > 0) {
                            (totalKcal.toFloat() / bandCeiling.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        val barFillColor = when (captionState) {
                            CalorieCaptionState.OVER -> JudgementWarn
                            CalorieCaptionState.IN_RANGE -> JudgementGood
                            else -> AccentTeal
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                if (isRemaining && remainingHeadline.big == null) {
                                    // "in range" / "nothing logged yet": no number
                                    // to print, so the words are the headline.
                                    Text(
                                        text = remainingHeadline.label,
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = captionColor,
                                        lineHeight = 38.sp
                                    )
                                } else if (isRemaining) {
                                    Text(
                                        text = remainingHeadline.big!!,
                                        fontSize = 48.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextForeground,
                                        lineHeight = 52.sp
                                    )
                                    Text(
                                        text = remainingHeadline.label,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = captionColor,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                } else {
                                    Text(
                                        text = String.format(Locale.US, "%,d", totalKcal),
                                        fontSize = 48.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextForeground,
                                        lineHeight = 52.sp
                                    )
                                    Text(
                                        text = bandSentence,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = captionColor,
                                        modifier = Modifier.padding(bottom = 6.dp)
                                    )
                                }
                            }

                            // The band on its own line, as on the Day card, in
                            // place of "of 1,700 kcal".
                            if (bandLabel != null) {
                                Text(
                                    text = bandLabel,
                                    fontSize = 13.sp,
                                    color = TextMuted
                                )
                            }

                            // 6dp progress bar on 8% white track
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(Color.White.copy(alpha = 0.08f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction = barFillFraction)
                                        .widthIn(min = 2.dp)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(barFillColor)
                                )
                            }
                        }

                        // Macro bars carry the macro's OWN hue on both screens
                        // (run 255). Sam, 2026-12-16: "fix the other 3 problems"
                        // - the Food tab was the last place a macro was judged by
                        // colour: protein went StateLocked green at target, carbs
                        // and fat went StateBad red over it, while the My Day
                        // tiles say "nothing turns red for being over a macro".
                        // The stated rule (Color.kt v4) is category colour on
                        // macros, judgement colour only for calories vs the band.
                        // Protein = MacroProtein, Carbs = MacroCarbs, Fat =
                        // MacroFat, exactly as the tiles above them.
                        // Three macro mini-rows: Protein / Carbs / Fat
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Protein Row
                            val protColor = MacroProtein
                            val protFraction = if (proteinTarget > 0) (totalProtein.toFloat() / proteinTarget.toFloat()).coerceIn(0f, 1f) else 0f
                            MacroMiniRow(
                                label = "Protein",
                                currentGrams = totalProtein,
                                targetText = "$proteinTarget" + "g+",
                                progressFraction = protFraction,
                                fillColor = protColor
                            )

                            // Carbs Row
                            val carbFraction = if (carbTarget != null && carbTarget > 0) {
                                (totalCarbs.toFloat() / carbTarget.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            val carbColor = MacroCarbs
                            MacroMiniRow(
                                label = "Carbs",
                                currentGrams = totalCarbs,
                                targetText = formatMacroTarget(carbTarget),
                                progressFraction = carbFraction,
                                fillColor = carbColor
                            )

                            // Fat Row
                            val fatFraction = if (fatTarget != null && fatTarget > 0) {
                                (totalFat.toFloat() / fatTarget.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            val fatColor = MacroFat
                            MacroMiniRow(
                                label = "Fat",
                                currentGrams = totalFat,
                                targetText = formatMacroTarget(fatTarget),
                                progressFraction = fatFraction,
                                fillColor = fatColor
                            )

                            // Fourth row: Alcohol (CONSUMED view only, and only when alcohol kcal > 0)
                            if (macroMode == MacroCardMode.CONSUMED && dayAlcoholKcal > 0) {
                                AlcoholMiniRow(
                                    alcoholKcal = dayAlcoholKcal,
                                    kcalTarget = kcalTarget
                                )
                            }
                        }
                    }
                }

                // Inline Undo Bar for Deletes
                if (pendingDeletedMeal != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(containerColor = SecondaryFill),
                        border = BorderStroke(1.dp, TealHighlight.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Item deleted (${undoSecondsRemaining}s)",
                                color = TextForeground,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(onClick = {
                                pendingDeletedMeal?.let { viewModel.logCustomMeal(it) }
                                pendingDeletedMeal = null
                            }) {
                                Text("Undo", color = TealHighlight, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                // Remove the old Logger UI block completely.
                // 3. "FOOD LOG" section header (Bold, 20sp)
                Text(
                    text = "FOOD LOG",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextForeground,
                    letterSpacing = 1.sp
                )

                // 4. SEARCH BAR POSITION: Moved to bottom sheet

                if (barcodeNotFound) {
                    Text(
                        text = "Barcode not found",
                        color = TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp)
                    )
                }

                // The confirm card. It used to be rendered inside the meal
                // section it was destined for, so a food picked from "Snacks" did
                // not appear off-screen above the page (Sam, 2026-11-24). One
                // timeline means one place: right under the FOOD LOG header, where
                // the "+" is.
                val confirmCard: @Composable (Modifier) -> Unit = { cardModifier ->
                    pendingConfirmProduct?.let { product ->
                        ConfirmProductCard(
                            product = product,
                            dayKey = activeDay,
                            existingMealId = editingMealId,
                            onConfirm = { mealToLog ->
                                if (editingMealId != null) {
                                    viewModel.updateMeal(editingMealId!!, mealToLog)
                                    editingMealId = null
                                } else {
                                    viewModel.logCustomMeal(mealToLog)
                                }
                                pendingConfirmProduct = null
                                searchQuery = ""
                            },
                            onCancel = {
                                editingMealId = null
                                pendingConfirmProduct = null
                            },
                            modifier = cardModifier
                        )
                    }
                }

                if (pendingConfirmProduct != null) {
                    confirmCard(Modifier.fillMaxWidth())
                }

                // One list in time order instead of Breakfast / Lunch / Dinner /
                // Snacks (Sam, 2026-12-18: "the four chips" are gone). A protein
                // bar at 4pm is not a decision about whether it is lunch or a
                // snack, and asking it was friction on the action repeated most.
                //
                // The bucket still exists in the data: Health Connect records carry
                // a meal type and Daily's dedupe compares it. It is derived from
                // the clock now (guessMealType) rather than chosen.
                val orderedMeals = remember(displayMeals) {
                    timelineMeals(displayMeals)
                }

                MealTimelineCard(
                    title = if (activeDay == today) "TODAY" else "LOGGED",
                    meals = orderedMeals,
                    shownKcal = shownMealKcal,
                    onAddClick = {
                        editingMealId = null
                        searchQuery = ""
                        isSheetOpen = true
                    },
                    onEditMeal = { mealToEdit ->
                        editingMealId = mealToEdit.id

                        val portion = mealToEdit.portionGrams ?: 100.0
                        val ratio = if (portion > 0) 100.0 / portion else 1.0

                        val derivedNutriments = OffNutriments(
                            energyKcal_100g = mealToEdit.kcal * ratio,
                            proteins_100g = mealToEdit.protein?.let { it * ratio },
                            carbohydrates_100g = mealToEdit.carbs?.let { it * ratio },
                            fat_100g = mealToEdit.fat?.let { it * ratio }
                        )

                        showConfirm(
                            ProductResult(
                                code = mealToEdit.id,
                                // Editing reopens the same confirm card: the food without
                                // its brand, so the brand lands in the brand slot and not
                                // back in the name.
                                productName = mealToEdit.foodTitle,
                                brands = mealToEdit.foodBrand,
                                nutriments = derivedNutriments,
                                servingQuantity = kotlinx.serialization.json.JsonPrimitive(portion)
                            )
                        )
                    },
                    onDeleteMeal = { mealToDelete ->
                        viewModel.deleteMeal(mealToDelete.id)
                        pendingDeletedMeal = mealToDelete
                    }
                )

                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }

    if (isSheetOpen) {
        val sheetState = androidx.compose.material3.rememberModalBottomSheetState(
            skipPartiallyExpanded = true
        )
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { isSheetOpen = false },
            sheetState = sheetState,
            containerColor = DarkCardSurface,
            dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle(color = BorderDefault) },
            contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .imePadding()
                    .nestedScroll(sheetScrollGuard)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Log food",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextForeground
                )

                SearchBarField(
                    query = searchQuery,
                    onQueryChange = {
                        searchQuery = it
                        barcodeNotFound = false
                    },
                    onCameraClick = {
                        isSheetOpen = false
                        showBarcodeScanner = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = { /* Quick Log logic to come */ },
                    enabled = false,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SecondaryFill,
                        contentColor = TextMuted,
                        disabledContainerColor = SecondaryFill,
                        disabledContentColor = TextMuted.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Quick Log (Coming Soon)", fontWeight = FontWeight.SemiBold)
                }

                if (canonicalQuery.isNotBlank()) {
                    LiveFoodSearchResults(
                        query = canonicalQuery,
                        favourites = favourites,
                        recipes = recipes,
                        mealHistory = mealHistory,
                        nowMs = nowMs,
                        offResults = offResults,
                        offUnavailable = offUnavailable,
                        isSearchingOff = isSearchingOff,
                        searchHasExecuted = searchHasExecuted,
                        onSelectMenuItem = { item ->
                            viewModel.logRestaurantItem(item, viewModel.mealTypeInput)
                            isSheetOpen = false
                            searchQuery = ""
                        },
                        onSelectPreset = { preset ->
                            showConfirm(preset.toProductResult())
                            isSheetOpen = false
                            searchQuery = ""
                        },
                        onSelectFavourite = { fav ->
                            viewModel.logFavourite(fav, viewModel.mealTypeInput)
                            isSheetOpen = false
                            searchQuery = ""
                        },
                        onSelectRecipe = { recipe ->
                            viewModel.logRecipePortion(recipe, viewModel.mealTypeInput)
                            isSheetOpen = false
                            searchQuery = ""
                        },
                        onSelectOffProduct = { product ->
                            showConfirm(product)
                            isSheetOpen = false
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    // "Recents" - ranked by how often AND how recently each food was
                    // logged. See rankRecentFoods: this used to be the first five saved
                    // presets, which is why only a couple of them were ever actually
                    // recent. Rows rather than chips, because a row has space to say
                    // why it is there ("3x - yesterday") and a chip does not.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val recents = remember(mealHistory, nowMs) {
                            rankRecentFoods(mealHistory, nowMs, limit = 8)
                        }
                        Text("Recents", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextForeground)
                        if (recents.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                recents.forEach { food ->
                                    // One card per food, MyFitnessPal's shape: the name
                                    // owns the first line at full width and the numbers
                                    // sit under it. Sam, 2026-12-17: putting kcal beside
                                    // the name squeezed "Vieve Strawberry Rhubarb Protein"
                                    // into an ellipsis with half the card unused.
                                    FoodEntryCard(
                                        name = food.name,
                                        kcal = "${food.kcal.toInt()} kcal",
                                        detail = recentDetailLine(food.portionLabel, food.brand),
                                        generic = food.isGeneric,
                                        onClick = {
                                            showConfirm(
                                                MealPreset(
                                                    name = food.name,
                                                    kcal = food.kcal,
                                                    protein = food.protein,
                                                    carbs = food.carbs,
                                                    fat = food.fat,
                                                    lastUsedTimestamp = food.lastUsedMs,
                                                    portionGrams = food.portionGrams,
                                                    portionLabel = food.portionLabel,
                                                    displayName = food.displayName,
                                                    brand = food.brand
                                                ).toProductResult()
                                            )
                                            isSheetOpen = false
                                        }
                                    )
                                }
                            }
                        } else {
                            Text(
                                "Nothing logged yet - your foods will collect here",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }
                    }
                }

                // Which build this is, right where the food is being logged. Three
                // times a fix was reported "still wrong" because the old APK was
                // still on the phone; Settings had the version since 0.1.267 but
                // nobody opens Settings to answer a question about this sheet.
                Text(
                    text = "ScatterFit " + com.scatterbrain.scatterfit.BuildConfig.VERSION_NAME,
                    fontSize = 10.sp,
                    color = TextMuted.copy(alpha = 0.5f),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
            }
        }
    }

/**
 * Serving, brand and protein for a result card's second line, in that order:
 * "100 g · Waitrose · 24g P" (Sam, 2026-12-17). The portion comes first because
 * it is what changes the number;
 * the brand is the least important of the three.
 */
/** "140 g · Waitrose" - what a recents row says under the name. */
private fun recentDetailLine(portion: String?, brand: String?): String? =
    listOfNotNull(
        portion?.takeIf { it.isNotBlank() },
        brand?.takeIf { it.isNotBlank() }
    ).joinToString(" \u00b7 ").takeIf { it.isNotBlank() }

private fun foodDetailLine(brand: String? = null, serving: String? = null, protein: Double? = null): String? =
    listOfNotNull(
        serving?.takeIf { it.isNotBlank() },
        brand?.takeIf { it.isNotBlank() },
        protein?.let { String.format(Locale.US, "%.1f", it) + "g P" }
    ).joinToString(" · ").takeIf { it.isNotBlank() }

@Composable
private fun MacroMiniRow(
    label: String,
    currentGrams: Int,
    targetText: String,
    progressFraction: Float,
    fillColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontSize = 12.sp, color = TextForeground, fontWeight = FontWeight.Medium)
            Text(
                text = if (targetText == "—") "$currentGrams / —" else "$currentGrams / $targetText",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextForeground
            )
        }

        // 4dp bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.08f))
        ) {
            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = progressFraction.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(fillColor)
                )
            }
        }
    }
}

@Composable
private fun AlcoholMiniRow(
    alcoholKcal: Int,
    kcalTarget: Int,
    modifier: Modifier = Modifier,
) {
    val progressFraction = if (kcalTarget > 0) {
        (alcoholKcal.toFloat() / kcalTarget.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Alcohol", fontSize = 12.sp, color = TextForeground, fontWeight = FontWeight.Medium)
            Text(
                text = "$alcoholKcal kcal",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextForeground
            )
        }

        // 4dp bar in TextMuted/neutral colour (information, not judgement)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.08f))
        ) {
            if (progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = progressFraction.coerceIn(0f, 1f))
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(TextMuted)
                )
            }
        }
    }
}

/**
 * The day's food, one list in time order.
 *
 * Replaces MealSectionCard (four cards: Breakfast / Lunch / Dinner / Snacks) on
 * 2026-12-18. Sam: "we were going to do away with that and move to a more Macro
 * Factor style weren't we?" Their shape is one 24-hour timeline, and the reason
 * is the same one that put the foods at the top of search: every decision the
 * logger asks for is a log that sometimes does not happen.
 *
 * The rows keep their swipe-left actions (Edit / Delete), so the one interaction
 * that could not come from a plain card stays.
 */
@Composable
private fun MealTimelineCard(
    title: String,
    meals: List<LoggedMeal>,
    shownKcal: Map<String, Int> = emptyMap(),
    onAddClick: () -> Unit,
    onEditMeal: (LoggedMeal) -> Unit,
    onDeleteMeal: (LoggedMeal) -> Unit,
    modifier: Modifier = Modifier,
) {
    val localMeals = meals.filter { it.isLocal }
    val otherAppMeals = meals.filter { !it.isLocal }
    var isOtherAppsExpanded by remember { mutableStateOf(false) }
    val surface = domainSurface(TealHighlight)
    val accent = TealHighlight

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppCardShape,
        colors = CardDefaults.cardColors(containerColor = surface),
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    val countText = when (meals.size) {
                        0 -> null
                        1 -> "1 item"
                        else -> "${meals.size} items"
                    }
                    if (countText != null) {
                        Text(text = countText, fontSize = 13.sp, color = TextMuted)
                    }
                }

                // "+" to add to the day. Bare glyph on the card, no filled circle
                // (2026-12-16, run 252): a grey disc behind a plus is a button that
                // looks like a badge.
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .clickable { onAddClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TealHighlight)
                }
            }

            if (localMeals.isEmpty() && otherAppMeals.isEmpty()) {
                Text(
                    text = "Nothing logged yet",
                    fontSize = 12.sp,
                    color = TextMuted,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                // Rows sit straight on the card, split by hairlines; no box inside
                // a box (2026-12-16). rowSurface is the card's own colour - the
                // swipe foreground needs an opaque fill so the Edit/Delete buttons
                // stay hidden behind it.
                val rowSurface = surface
                Column {
                    localMeals.forEachIndexed { index, meal ->
                        if (index > 0) {
                            HorizontalDivider(
                                color = BorderDefault,
                                thickness = 1.dp,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        SwipeableMealRow(
                            meal = meal,
                            surface = rowSurface,
                            shownKcal = shownKcal[meal.id],
                            onEditClick = { onEditMeal(meal) },
                            onDeleteClick = { onDeleteMeal(meal) }
                        )
                    }

                    // HC-SOURCED ENTRIES: hidden by default with a disclosure line
                    if (otherAppMeals.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isOtherAppsExpanded = !isOtherAppsExpanded }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${otherAppMeals.size} ${if (otherAppMeals.size == 1) "item" else "items"} from other apps (included in totals)",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                            Text(
                                text = if (isOtherAppsExpanded) "\u25B4" else "\u25BE",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }

                        if (isOtherAppsExpanded) {
                            otherAppMeals.forEach { hcMeal ->
                                HorizontalDivider(
                                    color = BorderDefault,
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                                ReadonlyMealRow(meal = hcMeal, surface = rowSurface, shownKcal = shownKcal[hcMeal.id])
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SwipeableMealRow(
    meal: LoggedMeal,
    onEditClick: (LoggedMeal) -> Unit,
    onDeleteClick: (LoggedMeal) -> Unit,
    modifier: Modifier = Modifier,
    /** The colour behind the row - the meal card's own surface. Required so
     *  the foreground can cover the revealed Edit/Delete buttons. */
    surface: Color = DarkCardSurface,
    /** The kcal this row prints, apportioned with the rest of the day (run 255). */
    shownKcal: Int? = null,
) {
    var swipeOffset by remember { mutableFloatStateOf(0f) }
    val maxRevealWidth = 140.dp
    val maxRevealPx = with(LocalDensity.current) { maxRevealWidth.toPx() }
    val animatedOffset by animateFloatAsState(targetValue = swipeOffset, label = "swipeOffset")

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(surface)
    ) {
        // Underneath: Actions revealed on swipe left
        Row(
            modifier = Modifier
                .matchParentSize()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // EDIT button
            Box(
                modifier = Modifier
                    .size(width = 62.dp, height = 48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(TealHighlight)
                    .clickable {
                        swipeOffset = 0f
                        onEditClick(meal)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Edit", color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.width(6.dp))

            // DELETE button
            Box(
                modifier = Modifier
                    .size(width = 62.dp, height = 48.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(StateBad)
                    .clickable {
                        swipeOffset = 0f
                        onDeleteClick(meal)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Delete", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Foreground: The meal card itself, shifts left when swiped
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = animatedOffset }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { delta ->
                        val newOffset = (swipeOffset + delta).coerceIn(-maxRevealPx, 0f)
                        swipeOffset = newOffset
                    },
                    onDragStopped = {
                        swipeOffset = if (swipeOffset < -maxRevealPx / 2f) -maxRevealPx else 0f
                    }
                )
                .clip(RoundedCornerShape(8.dp))
                .background(surface)
                .padding(vertical = 8.dp)
        ) {
            MealItemContent(meal = meal, shownKcal = shownKcal)
        }
    }
}

@Composable
fun ReadonlyMealRow(
    meal: LoggedMeal,
    modifier: Modifier = Modifier,
    surface: Color = DarkCardSurface,
    shownKcal: Int? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(surface)
            .padding(vertical = 8.dp)
    ) {
        MealItemContent(meal = meal, tag = "External", shownKcal = shownKcal)
    }
}

@Composable
private fun MealItemContent(
    meal: LoggedMeal,
    tag: String? = null,
    shownKcal: Int? = null,
) {
    val timeFormat = SimpleDateFormat("HH:mm", Locale.US)
    val timeStr = timeFormat.format(Date(meal.timestamp))

    // The same shape as a search result card (Sam, 2026-12-18):
    //
    //     Chicken Caesar Wrap            12:30
    //     356 kcal  ·  100 g · Waitrose · 24g P
    //
    // The time sits at the right of the name line as a timestamp. It led the second
    // line until 2026-12-18, when the brand joined it: four facts plus a right-pinned
    // calorie count did not fit a phone width. The calories now start the line (see
    // FoodDetailLine) and the whole width is free for serving, brand and protein.
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = meal.foodTitle.ifBlank { "Meal" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isGenericFoodName(meal.name)) {
                    GenericBadge(Modifier.padding(start = 6.dp))
                }
                if (tag != null) {
                    Text(
                        text = tag,
                        fontSize = 11.sp,
                        color = TextMuted,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(DarkCardSurface)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Text(
                text = timeStr,
                fontSize = 12.sp,
                color = TextMuted,
                maxLines = 1,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        FoodDetailLine(
            kcal = "${shownKcal ?: meal.kcal.roundToInt()} kcal",
            detail = listOfNotNull(
                meal.portionLabel?.takeIf { it.isNotBlank() },
                meal.foodBrand,
                meal.protein?.let { "${it.toInt()}g P" }
            ).joinToString(" \u00b7 ").takeIf { it.isNotBlank() },
            fontSize = 13.sp
        )
    }
}

@Composable
private fun SearchBarField(
    query: String,
    onQueryChange: (String) -> Unit,
    onCameraClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text("Search for a food", color = TextMuted, fontSize = 13.sp) },
        singleLine = true,
        trailingIcon = {
            IconButton(onClick = onCameraClick) {
                CameraIcon(modifier = Modifier.size(20.dp), tint = TealHighlight)
            }
        },
        shape = RoundedCornerShape(24.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = TextForeground,
            unfocusedTextColor = TextForeground,
            focusedBorderColor = TealHighlight,
            unfocusedBorderColor = BorderInput,
            focusedContainerColor = SecondaryFill,
            unfocusedContainerColor = SecondaryFill
        ),
        modifier = modifier
    )
}

@Composable
fun ConfirmProductCard(
    product: ProductResult,
    onConfirm: (LoggedMeal) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    dayKey: String = remember { todayKey() },
    existingMealId: String? = null,
) {
    val defaultUnit = remember(product) { product.inferredUnit }
    val servingQuantity = remember(product) { product.servingQuantityOrFallback }
    val presets = remember(product) { derivePortionPresets(product) }

    var amountText by remember(product) {
        mutableStateOf(formatAmount(servingQuantity))
    }
    var selectedUnit by remember(product) {
        mutableStateOf(defaultUnit)
    }
    var activePortionLabel by remember(product) {
        val initialPreset = presets.firstOrNull { abs(it.amount - servingQuantity) < 0.1 }
        mutableStateOf(initialPreset?.portionLabel ?: "${formatAmount(servingQuantity)} $defaultUnit")
    }
    // The meal type is no longer chosen. It is derived from the clock at the
    // moment of logging, which is all Health Connect's mealType is worth: the
    // four buckets are gone from the UI (2026-12-18), the field stays because
    // Daily's dedupe compares it.
    val loggedMealType = remember { guessMealType(java.time.LocalTime.now().hour) }

    val enteredAmount = amountText.toDoubleOrNull() ?: 0.0
    val resolvedGramsOrMl = resolvePortionAmount(enteredAmount, selectedUnit, servingQuantity)
    val scaled = remember(product, resolvedGramsOrMl) {
        scaleNutriments(product.basePer100g, resolvedGramsOrMl)
    }

    val isManualEntry = product.code == "manual_entry" || (product.nutriments.energyKcal_100g == null && product.nutriments.energyKcal == null && product.nutriments.energy_100g == null)
    var manualName by remember(product) { mutableStateOf(product.productName ?: "") }
    var manualKcal by remember(product) { mutableStateOf(if (scaled.kcal > 0) scaled.kcal.roundToInt().toString() else "") }
    var manualProtein by remember(product) { mutableStateOf(if ((scaled.protein ?: 0.0) > 0) scaled.protein?.roundToInt()?.toString() ?: "" else "") }
    var manualCarbs by remember(product) { mutableStateOf(if ((scaled.carbs ?: 0.0) > 0) scaled.carbs?.roundToInt()?.toString() ?: "" else "") }
    var manualFat by remember(product) { mutableStateOf(if ((scaled.fat ?: 0.0) > 0) scaled.fat?.roundToInt()?.toString() ?: "" else "") }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
        border = BorderStroke(1.dp, TealHighlight)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isManualEntry) {
                // Direct Entry Mode
                OutlinedTextField(
                    value = manualName,
                    onValueChange = { manualName = it },
                    label = { Text("Name", color = TextMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextForeground,
                        unfocusedTextColor = TextForeground,
                        focusedBorderColor = TealHighlight,
                        unfocusedBorderColor = BorderDefault,
                        focusedContainerColor = SecondaryFill,
                        unfocusedContainerColor = SecondaryFill
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualKcal,
                        onValueChange = { if (it.isEmpty() || it.matches(Regex("""^\d*$"""))) manualKcal = it },
                        label = { Text("Kcal", color = TextMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextForeground,
                            unfocusedTextColor = TextForeground,
                            focusedBorderColor = TealHighlight,
                            unfocusedBorderColor = BorderDefault,
                            focusedContainerColor = SecondaryFill,
                            unfocusedContainerColor = SecondaryFill
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = manualProtein,
                        onValueChange = { if (it.isEmpty() || it.matches(Regex("""^\d*$"""))) manualProtein = it },
                        label = { Text("Protein (g)", color = TextMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextForeground,
                            unfocusedTextColor = TextForeground,
                            focusedBorderColor = TealHighlight,
                            unfocusedBorderColor = BorderDefault,
                            focusedContainerColor = SecondaryFill,
                            unfocusedContainerColor = SecondaryFill
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = manualCarbs,
                        onValueChange = { if (it.isEmpty() || it.matches(Regex("""^\d*$"""))) manualCarbs = it },
                        label = { Text("Carbs (g)", color = TextMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextForeground,
                            unfocusedTextColor = TextForeground,
                            focusedBorderColor = TealHighlight,
                            unfocusedBorderColor = BorderDefault,
                            focusedContainerColor = SecondaryFill,
                            unfocusedContainerColor = SecondaryFill
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = manualFat,
                        onValueChange = { if (it.isEmpty() || it.matches(Regex("""^\d*$"""))) manualFat = it },
                        label = { Text("Fat (g)", color = TextMuted) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextForeground,
                            unfocusedTextColor = TextForeground,
                            focusedBorderColor = TealHighlight,
                            unfocusedBorderColor = BorderDefault,
                            focusedContainerColor = SecondaryFill,
                            unfocusedContainerColor = SecondaryFill
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                // Header (Name, Brand, Serving)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stripLeadingBrand(product.productName ?: "Product", product.brands),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextForeground
                        )
                        product.brands?.takeIf { it.isNotBlank() && !product.isGeneric }?.let {
                            Text(text = displayBrand(it), fontSize = 12.sp, color = TextMuted)
                        }
                        if (product.isGeneric) GenericBadge(Modifier.padding(top = 2.dp))
                        val servingInfo = remember(product, defaultUnit, servingQuantity) {
                            product.servingSize?.takeIf { it.isNotBlank() }?.let { raw ->
                                if (raw.contains("g", ignoreCase = true) || raw.contains("ml", ignoreCase = true)) {
                                    raw
                                } else {
                                    "$raw $defaultUnit"
                                }
                            } ?: "${formatAmount(servingQuantity)} $defaultUnit"
                        }
                        Text(text = "Serving: $servingInfo", fontSize = 12.sp, color = TealHighlight)
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "${scaled.kcal.roundToInt()} kcal",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TealHighlight
                        )
                        Text(
                            text = "${scaled.protein.roundToInt()}g protein",
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                }

                // Macros row (scaled live, rounded to ints)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SecondaryFill)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    Text("C: ${scaled.carbs.roundToInt()}g", fontSize = 12.sp, color = TextForeground)
                    Text("F: ${scaled.fat.roundToInt()}g", fontSize = 12.sp, color = TextForeground)
                    Text("P: ${scaled.protein.roundToInt()}g", fontSize = 12.sp, color = TextForeground)
                }

                // PORTION UI: 1. Quick Presets Row
                if (presets.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { preset ->
                            val isPresetActive = (selectedUnit.equals(preset.unit, ignoreCase = true) ||
                                    (selectedUnit.equals("servings", ignoreCase = true) && abs(resolvedGramsOrMl - preset.amount) < 0.1)) &&
                                    abs(resolvedGramsOrMl - preset.amount) < 0.1
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isPresetActive) TealHighlight else SecondaryFill)
                                    .border(
                                        BorderStroke(1.dp, if (isPresetActive) TealHighlight else BorderDefault),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        amountText = formatAmount(preset.amount)
                                        selectedUnit = preset.unit
                                        activePortionLabel = preset.portionLabel
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = preset.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (isPresetActive) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isPresetActive) Color.Black else TextForeground
                                )
                            }
                        }
                    }
                }

                // PORTION UI: 2. Free Entry Row [ amount ] [ g | ml | servings ]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { newText ->
                            if (newText.isEmpty() || newText.matches(Regex("""^\d*\.?\d*$"""))) {
                                amountText = newText
                                val amt = newText.toDoubleOrNull() ?: 0.0
                                activePortionLabel = if (selectedUnit.equals("servings", ignoreCase = true)) {
                                    val resolved = amt * servingQuantity
                                    if (amt == 1.0) "${formatAmount(servingQuantity)} $defaultUnit"
                                    else "${formatAmount(amt)} servings (${formatAmount(resolved)} $defaultUnit)"
                                } else {
                                    "${formatAmount(amt)} $selectedUnit"
                                }
                            }
                        },
                        placeholder = { Text("Portion", color = TextMuted, fontSize = 13.sp) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextForeground,
                            unfocusedTextColor = TextForeground,
                            focusedBorderColor = TealHighlight,
                            unfocusedBorderColor = BorderDefault,
                            focusedContainerColor = SecondaryFill,
                            unfocusedContainerColor = SecondaryFill
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    // Compact unit selector: [ g | ml | servings ]
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(SecondaryFill)
                            .border(BorderStroke(1.dp, BorderDefault), RoundedCornerShape(8.dp))
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        listOf("g", "ml", "servings").forEach { u ->
                            val isSelected = selectedUnit.equals(u, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (isSelected) TealHighlight else Color.Transparent)
                                    .clickable {
                                        if (!selectedUnit.equals(u, ignoreCase = true)) {
                                            if (u == "servings") {
                                                val currentAmt = amountText.toDoubleOrNull() ?: servingQuantity
                                                val s = if (servingQuantity > 0.0) currentAmt / servingQuantity else 1.0
                                                amountText = formatAmount(s)
                                            } else if (selectedUnit.equals("servings", ignoreCase = true)) {
                                                val s = amountText.toDoubleOrNull() ?: 1.0
                                                amountText = formatAmount(s * servingQuantity)
                                            }
                                            selectedUnit = u
                                            val amt = amountText.toDoubleOrNull() ?: 0.0
                                            val resolved = if (u == "servings") amt * servingQuantity else amt
                                            activePortionLabel = if (u == "servings") {
                                                if (amt == 1.0) "${formatAmount(servingQuantity)} $defaultUnit"
                                                else "${formatAmount(amt)} servings (${formatAmount(resolved)} $defaultUnit)"
                                            } else {
                                                "${formatAmount(amt)} $u"
                                            }
                                        }
                                    }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = u,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.Black else TextForeground
                                )
                            }
                        }
                    }
                }
            }

            // Action buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel", color = TextMuted)
                }

                Button(
                    onClick = {
                        val mealId = existingMealId ?: UUID.randomUUID().toString()
                        // Same day rule as every other log path: noon on the chosen
                        // day, not 'now', so the Daily pipeline files it on that day.
                        val timestamp = timestampForDay(dayKey)
                        val meal = if (isManualEntry) {
                            LoggedMeal(
                                id = mealId,
                                name = manualName.ifBlank { "Custom Meal" },
                                kcal = manualKcal.toDoubleOrNull() ?: 0.0,
                                protein = manualProtein.toDoubleOrNull(),
                                carbs = manualCarbs.toDoubleOrNull(),
                                fat = manualFat.toDoubleOrNull(),
                                timestamp = timestamp,
                                mealType = loggedMealType,
                                isLocal = true,
                                dayKey = dayKey,
                                portionGrams = null,
                                portionLabel = null,
                                displayName = manualName.ifBlank { "Custom Meal" }
                            )
                        } else {
                            val matchedPreset = presets.firstOrNull {
                                abs(it.amount - resolvedGramsOrMl) < 0.1 && selectedUnit.equals(it.unit, ignoreCase = true)
                            }
                            val resolvedLabel = when {
                                selectedUnit.equals("servings", ignoreCase = true) -> {
                                    if (enteredAmount == 1.0) "${formatAmount(servingQuantity)} $defaultUnit"
                                    else "${formatAmount(enteredAmount)} servings (${formatAmount(resolvedGramsOrMl)} $defaultUnit)"
                                }
                                matchedPreset != null -> matchedPreset.portionLabel
                                else -> "${formatAmount(enteredAmount)} $selectedUnit"
                            }

                            LoggedMeal(
                                id = mealId,
                                // The food on its own; the brand is its own field now
                                // (Sam, 2026-12-18). displayName is kept for search, so
                                // typing "waitrose" still finds the Ciabatta.
                                name = stripLeadingBrand(
                                    product.productName?.takeIf { it.isNotBlank() } ?: "Unknown Product",
                                    product.brands
                                ),
                                brand = product.brands?.takeIf { it.isNotBlank() && !product.isGeneric && !isPlaceholderBrand(it) }?.let { displayBrand(it) },
                                kcal = scaled.kcal,
                                protein = scaled.protein,
                                carbs = scaled.carbs,
                                fat = scaled.fat,
                                timestamp = timestamp,
                                mealType = loggedMealType,
                                isLocal = true,
                                dayKey = dayKey,
                                portionGrams = resolvedGramsOrMl,
                                portionLabel = resolvedLabel,
                                displayName = product.displayName
                            )
                        }
                        onConfirm(meal)
                    },
                    enabled = if (isManualEntry) manualName.isNotBlank() && (manualKcal.toDoubleOrNull() ?: -1.0) >= 0 else resolvedGramsOrMl > 0.0,
                    colors = ButtonDefaults.buttonColors(containerColor = TealHighlight, contentColor = Color.Black),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Confirm", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LiveFoodSearchResults(
    query: String,
    favourites: List<FavouriteFood>,
    recipes: List<Recipe>,
    mealHistory: List<LoggedMeal>,
    nowMs: Long,
    offResults: List<ProductResult>,
    offUnavailable: Boolean = false,
    isSearchingOff: Boolean,
    searchHasExecuted: Boolean,
    onSelectPreset: (MealPreset) -> Unit,
    onSelectFavourite: (FavouriteFood) -> Unit,
    onSelectRecipe: (Recipe) -> Unit,
    onSelectOffProduct: (ProductResult) -> Unit,
    onSelectMenuItem: (com.scatterbrain.scatterfit.data.RestaurantMenuItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val q = com.scatterbrain.scatterfit.data.normaliseQuery(query).lowercase()
    val context = androidx.compose.ui.platform.LocalContext.current
    val genericFoodsList = remember(context) { OpenFoodFactsClient.loadGenericFoods(context) }

    // Chain menus ship inside the APK: instant, offline, and the only way to know
    // what a Costa tuna melt actually is (it has no barcode for OFF to hold).
    val restaurantMenu = remember(context) {
        com.scatterbrain.scatterfit.data.RestaurantMenu.load(context)
    }
    val menuMatches = remember(restaurantMenu, q) {
        if (q.length < 2) emptyList()
        else com.scatterbrain.scatterfit.data.RestaurantMenu.search(restaurantMenu, q, limit = 5)
    }

    // Your own log, searched by name. This is the whole history, not the eight
    // most recent presets the chips used to read from: a barcoded product logged
    // yesterday was simply not in that pool (Sam, 2026-12-17).
    val recentMatches = remember(mealHistory, nowMs, q) {
        if (q.length < 2) emptyList()
        else filterFuzzy(
            rankRecentFoods(mealHistory, nowMs, limit = 200, staleOneOffDays = 365),
            q,
            limit = 5,
            { it.name },
            { it.displayName },
            // The brand is out of the name now, so it has to be searchable on its
            // own: typing "pret" still has to find the Pret sandwich.
            { it.brand },
        )
    }
    val matchedFavourites = filterFuzzy(favourites, q, limit = 8, { it.name })
    val matchedRecipes = filterFuzzy(
        recipes, q, limit = 8,
        { it.name },
        { it.note }
    )
    val genericSearchResults = filterFuzzy(
        genericFoodsList, q, limit = 8,
        { it.productName },
        { it.brands },
        { it.categories }
    )

    val searchScrollState = rememberScrollState()

    Card(
        modifier = modifier
            .fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SecondaryFill),
        border = BorderStroke(1.dp, TealHighlight.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(searchScrollState)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("MATCHING FOODS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TealHighlight)

            // Everything already in the log answers first: it has the values you
            // actually ate, and it is one tap to the confirm card.
            if (recentMatches.isNotEmpty()) {
                Text("RECENTLY LOGGED", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    recentMatches.forEach { food ->
                        FoodEntryCard(
                            name = food.name,
                            kcal = "${food.kcal.roundToInt()} kcal",
                            detail = recentDetailLine(food.portionLabel, food.brand),
                            generic = food.isGeneric,
                            onClick = {
                                onSelectPreset(
                                    MealPreset(
                                        name = food.name,
                                        kcal = food.kcal,
                                        protein = food.protein,
                                        carbs = food.carbs,
                                        fat = food.fat,
                                        lastUsedTimestamp = food.lastUsedMs,
                                        portionGrams = food.portionGrams,
                                        portionLabel = food.portionLabel,
                                        displayName = food.displayName,
                                        brand = food.brand,
                                    )
                                )
                            }
                        )
                    }
                }
            }

            // Local curated items
            if (matchedFavourites.isNotEmpty() || matchedRecipes.isNotEmpty()) {
                Text("LOCAL FOODS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    matchedFavourites.forEach { fav ->
                        FoodEntryCard(
                            name = "★ ${fav.name}",
                            kcal = "${fav.kcalPerServing} kcal",
                            onClick = { onSelectFavourite(fav) }
                        )
                    }

                    matchedRecipes.forEach { r ->
                        FoodEntryCard(
                            name = r.name,
                            kcal = "${r.perPortionKcal} kcal",
                            detail = r.note,
                            onClick = { onSelectRecipe(r) }
                        )
                    }
                }
            }

            if (genericSearchResults.isNotEmpty()) {
                Text("GENERIC FOODS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    genericSearchResults.forEach { product: ProductResult ->
                        FoodEntryCard(
                            // OFF names often start with their own brand ("Waitrose
                            // Free range eggs"); the brand is on the second line, so
                            // it comes off the name here.
                            name = stripLeadingBrand(product.productName ?: "Product", product.brands),
                            kcal = "${product.kcalPerServing} kcal",
                            detail = foodDetailLine(
                                serving = product.servingSize ?: product.servingQuantityGrams?.let { "${it.toInt()}g" },
                                protein = product.proteinPerServing
                            ),
                            generic = product.isGeneric,
                            onClick = { onSelectOffProduct(product) }
                        )
                    }
                }
            }

            // Open Food Facts results
            val offFallbackLevel = offResults.firstOrNull()?.fallbackLevel ?: 1
            val isWidened = offFallbackLevel > 1
            val hasLocalMatches = recentMatches.isNotEmpty() || matchedFavourites.isNotEmpty() || matchedRecipes.isNotEmpty() || genericSearchResults.isNotEmpty() || menuMatches.isNotEmpty()

            // Chain menus first: they answer "I'm in a Costa" better than anything
            // Open Food Facts can, and they're already on the device.
            if (menuMatches.isNotEmpty()) {
                Text("RESTAURANT MENUS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    menuMatches.forEach { item ->
                        FoodEntryCard(
                            name = item.name,
                            kcal = "${item.kcal.toInt()} kcal",
                            detail = foodDetailLine(brand = item.brand, serving = item.serving, protein = item.protein),
                            onClick = { onSelectMenuItem(item) }
                        )
                    }
                }
            }

            if (isSearchingOff) {
                Text("Searching Open Food Facts…", color = TextMuted, fontSize = 12.sp)
            } else if (offResults.isNotEmpty() && (!isWidened || !hasLocalMatches)) {
                val displayOffResults = filterFuzzy(
                    offResults, q, limit = 8,
                    { it.productName },
                    { it.brands },
                    { it.categories }
                ).ifEmpty { offResults.take(8) }
                val headerText = if (isWidened) "OPEN FOOD FACTS — WIDER MATCHES" else "OPEN FOOD FACTS"
                Text(headerText, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    displayOffResults.forEach { product ->
                        FoodEntryCard(
                            name = stripLeadingBrand(product.productName ?: "Product", product.brands),
                            kcal = "${product.kcalPerServing} kcal",
                            detail = foodDetailLine(
                                brand = product.brands?.takeIf { !product.isGeneric && !isPlaceholderBrand(it) }?.let { displayBrand(it) },
                                serving = product.servingSize ?: product.servingQuantityGrams?.let { "${it.toInt()}g" },
                                protein = product.proteinPerServing
                            ),
                            generic = product.isGeneric,
                            onClick = { onSelectOffProduct(product) }
                        )
                    }
                }
            } else if (offUnavailable && !hasLocalMatches) {
                Text("Open Food Facts is busy — try again in a moment", fontSize = 12.sp, color = TextMuted)
            } else if (searchHasExecuted && !hasLocalMatches) {
                Text("No matches for '$query' — try a brand name", fontSize = 12.sp, color = TextMuted)
            }
        }
    }
}
