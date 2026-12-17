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
import androidx.compose.foundation.layout.FlowRow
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
import com.scatterbrain.scatterfit.ui.theme.mealSlotAccent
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

/**
 * Derives the initial set of expanded meal section keys (lowercase) from the day's meals.
 */
fun deriveInitialExpandedSections(meals: List<LoggedMeal>): Set<String> =
    meals.map { it.mealType.lowercase() }.toSet()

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

    var expandedSections by remember { mutableStateOf<Set<String>>(emptySet()) }
    var sectionsSeeded by remember(activeDay) { mutableStateOf(false) }

    LaunchedEffect(activeDay, storedMeals.size) {
        if (!sectionsSeeded && storedMeals.isNotEmpty()) {
            expandedSections = deriveInitialExpandedSections(storedMeals)
            sectionsSeeded = true
        }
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

    // Which meal section the confirm card belongs to. Sam, 2026-11-24: "you
    // select the food item from the search list, then it 'disappears', when in
    // reality it's jumped to the top of the page." It had, literally - the
    // confirm card was rendered above the FOOD LOG header, so tapping "+" on
    // Snacks put the card off-screen above the section he was looking at.
    // It now renders inside its own section, so the item lands where he tapped.
    var pendingConfirmMealType by remember { mutableStateOf<String?>(null) }

    // A single funnel for every path that opens the confirm card (barcode,
    // preset, OFF product, recents, generic, and editing an existing row). Six
    // call sites setting two pieces of state separately is how one of them ends
    // up disagreeing with the others.
    fun showConfirm(product: ProductResult, mealType: String) {
        // confirmSectionFor guarantees a section key that actually exists, so the
        // card can never be set to a slot with no section to render it in.
        val key = confirmSectionFor(mealType, viewModel.mealTypeInput)
        pendingConfirmMealType = key
        pendingConfirmProduct = product
        expandedSections = expandedSections + key
    }
    var offResults by remember { mutableStateOf<List<ProductResult>>(emptyList()) }
    var offUnavailable by remember { mutableStateOf(false) }
    var isSearchingOff by remember { mutableStateOf(false) }
    var searchHasExecuted by remember { mutableStateOf(false) }

    // Bottom sheet state for the "+" button
    var activeBottomSheetMealType by remember { mutableStateOf<String?>(null) }
    val isBottomSheetOpen = activeBottomSheetMealType != null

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
                        showConfirm(product, viewModel.mealTypeInput)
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

                // The confirm card, composed once and then rendered WHERE IT
                // BELONGS - inside the meal section it is destined for, rather
                // than above the FOOD LOG header. See pendingConfirmMealType.
                val confirmCard: @Composable (Modifier) -> Unit = { cardModifier ->
                    pendingConfirmProduct?.let { product ->
                        ConfirmProductCard(
                            product = product,
                            defaultMealType = pendingConfirmMealType ?: viewModel.mealTypeInput,
                            dayKey = activeDay,
                            existingMealId = editingMealId,
                            onConfirm = { mealToLog ->
                                if (editingMealId != null) {
                                    viewModel.updateMeal(editingMealId!!, mealToLog)
                                    editingMealId = null
                                } else {
                                    viewModel.logCustomMeal(mealToLog)
                                }
                                expandedSections = expandedSections + mealToLog.mealType.lowercase()
                                pendingConfirmProduct = null
                                pendingConfirmMealType = null
                                searchQuery = ""
                            },
                            onCancel = {
                                editingMealId = null
                                pendingConfirmProduct = null
                                pendingConfirmMealType = null
                            },
                            modifier = cardModifier
                        )
                    }
                }

                // Meal Sections: BREAKFAST / LUNCH / DINNER / SNACKS
                //
                // Guard for a product set WITHOUT going through showConfirm (which
                // always supplies a section). Unreachable today, deliberately kept:
                // a card rendered in the wrong place is recoverable, a card rendered
                // nowhere loses the food the user just picked, and that is the exact
                // complaint being fixed here.
                if (pendingConfirmProduct != null && pendingConfirmMealType == null) {
                    confirmCard(Modifier.fillMaxWidth())
                }

                MEAL_SECTIONS.forEach { sectionKey ->
                    val isExpanded = expandedSections.contains(sectionKey)
                    val sectionMeals = displayMeals.filter { it.mealType.equals(sectionKey, ignoreCase = true) }

                    val sectionKcal = sectionMeals.sumOf { shownMealKcal[it.id] ?: it.kcal.roundToInt() }
                    val sectionProtein = sectionMeals.sumOf { it.protein ?: 0.0 }.roundToInt()
                    val sectionCarbs = sectionMeals.sumOf { it.carbs ?: 0.0 }.roundToInt()
                    val sectionFat = sectionMeals.sumOf { it.fat ?: 0.0 }.roundToInt()

                    // Declared as an explicitly typed val rather than a conditional
                    // inline lambda: expected-type inference for a composable lambda
                    // inside an if-expression is exactly the kind of thing that
                    // fails the build for a reason unrelated to the change.
                    val confirmSlotForThisSection: (@Composable () -> Unit)? =
                        if (pendingConfirmMealType == sectionKey) {
                            { confirmCard(Modifier.fillMaxWidth()) }
                        } else {
                            null
                        }

                    MealSectionCard(
                        sectionTitle = sectionKey.uppercase(),
                        accent = mealSlotAccent(sectionKey),
                        isExpanded = isExpanded,
                        totalKcal = sectionKcal,
                        totalProtein = sectionProtein,
                        totalCarbs = sectionCarbs,
                        totalFat = sectionFat,
                        meals = sectionMeals,
                        shownKcal = shownMealKcal,
                        onToggleExpand = {
                            expandedSections = if (isExpanded) {
                                expandedSections - sectionKey
                            } else {
                                expandedSections + sectionKey
                            }
                        },
                        onAddClick = {
                            viewModel.mealTypeInput = sectionKey
                            editingMealId = null
                            searchQuery = "" // Reset search for new sheet
                            activeBottomSheetMealType = sectionKey
                        },
                        onEditMeal = { mealToEdit ->
                            viewModel.mealTypeInput = mealToEdit.mealType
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
                                productName = mealToEdit.name,
                                nutriments = derivedNutriments,
                                servingQuantity = kotlinx.serialization.json.JsonPrimitive(portion)
                                ),
                                mealToEdit.mealType
                            )
                        },
                        onDeleteMeal = { mealToDelete ->
                            viewModel.deleteMeal(mealToDelete.id)
                            pendingDeletedMeal = mealToDelete
                        },
                        pendingConfirm = confirmSlotForThisSection
                    )
                }

                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }

    if (isBottomSheetOpen) {
        val sheetState = androidx.compose.material3.rememberModalBottomSheetState(
            skipPartiallyExpanded = true
        )
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { activeBottomSheetMealType = null },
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
                val mealTypeDisplay = activeBottomSheetMealType?.replaceFirstChar { it.uppercase() } ?: "Meal"
                Text(
                    text = "Log $mealTypeDisplay",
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
                        activeBottomSheetMealType = null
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
                            val targetMeal = activeBottomSheetMealType ?: viewModel.mealTypeInput
                            viewModel.logRestaurantItem(item, targetMeal)
                            expandedSections = expandedSections + targetMeal.lowercase()
                            activeBottomSheetMealType = null
                            searchQuery = ""
                        },
                        onSelectPreset = { preset ->
                            val targetMeal = activeBottomSheetMealType ?: viewModel.mealTypeInput
                            showConfirm(preset.toProductResult(), targetMeal)
                            activeBottomSheetMealType = null
                            searchQuery = ""
                        },
                        onSelectFavourite = { fav ->
                            val targetMeal = activeBottomSheetMealType ?: viewModel.mealTypeInput
                            viewModel.logFavourite(fav)
                            expandedSections = expandedSections + targetMeal.lowercase()
                            activeBottomSheetMealType = null
                            searchQuery = ""
                        },
                        onSelectRecipe = { recipe ->
                            val targetMeal = activeBottomSheetMealType ?: viewModel.mealTypeInput
                            viewModel.logRecipePortion(recipe)
                            expandedSections = expandedSections + targetMeal.lowercase()
                            activeBottomSheetMealType = null
                            searchQuery = ""
                        },
                        onSelectOffProduct = { product ->
                            val targetMeal = activeBottomSheetMealType ?: viewModel.mealTypeInput
                            showConfirm(product, targetMeal)
                            activeBottomSheetMealType = null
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
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                recents.forEach { food ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                val targetMeal = activeBottomSheetMealType ?: viewModel.mealTypeInput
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
                                                    displayName = food.displayName
                                                ).toProductResult(),
                                                targetMeal
                                                )
                                                activeBottomSheetMealType = null
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            // lineHeight is set explicitly on both lines.
                                            //
                                            // It used to be inherited, and Material3's
                                            // LocalTextStyle is bodyLarge: a 24sp line box for
                                            // 16sp text. A 14sp name inside a 24sp box carries
                                            // ~5dp of slack above and below the glyphs it draws,
                                            // so each row reserved ~10dp of nothing before any
                                            // padding at all. Measured against Sam's BWS
                                            // screenshot (374.jpg) the rows came out ~77dp
                                            // against BWS's ~64dp: 21% taller while looking
                                            // smaller. Bigger type, tighter rows.
                                            Text(
                                                text = food.name,
                                                fontSize = 16.sp,
                                                lineHeight = 20.sp,
                                                color = TextForeground,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            // "3x . yesterday": the two facts that explain
                                            // the position. Without them the order looks
                                            // arbitrary the first time a staple is not top.
                                            Text(
                                                text = listOfNotNull(
                                                    recentUsesLabel(food.uses),
                                                    recentAgeLabel(food.daysAgo)
                                                ).joinToString(" \u00b7 "),
                                                fontSize = 13.sp,
                                                lineHeight = 16.sp,
                                                color = TextMuted,
                                                maxLines = 1
                                            )
                                        }
                                        Text(
                                            text = "${food.kcal.toInt()} kcal",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TealHighlight
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                "Nothing logged yet - your foods will collect here",
                                fontSize = 12.sp,
                                color = TextMuted
                            )
                        }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Generic Foods", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextForeground)
                    val genericContext = androidx.compose.ui.platform.LocalContext.current
                    val sampleGeneric = remember(genericContext) {
                        OpenFoodFactsClient.loadGenericFoods(genericContext).take(6)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        sampleGeneric.forEach { g ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SecondaryFill)
                                    .border(BorderStroke(1.dp, BorderDefault), RoundedCornerShape(12.dp))
                                    .clickable {
                                        val targetMeal = activeBottomSheetMealType ?: viewModel.mealTypeInput
                                        showConfirm(g, targetMeal)
                                        activeBottomSheetMealType = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text("${g.productName} · ${g.kcalPerServing} kcal", fontSize = 12.sp, color = TextForeground)
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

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

@Composable
private fun MealSectionCard(
    sectionTitle: String,
    accent: Color,
    isExpanded: Boolean,
    totalKcal: Int,
    totalProtein: Int,
    totalCarbs: Int,
    totalFat: Int,
    meals: List<LoggedMeal>,
    shownKcal: Map<String, Int> = emptyMap(),
    onToggleExpand: () -> Unit,
    onAddClick: () -> Unit,
    onEditMeal: (LoggedMeal) -> Unit,
    onDeleteMeal: (LoggedMeal) -> Unit,
    // Rendered at the top of the expanded body. This is where the confirm card
    // goes when the item is being added to THIS section, so it lands under the
    // section header the user just tapped instead of jumping to the page top.
    pendingConfirm: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val localMeals = meals.filter { it.isLocal }
    val otherAppMeals = meals.filter { !it.isLocal }
    var isOtherAppsExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = AppCardShape,
        // One hue per meal slot: Breakfast, Lunch, Dinner and Snacks are four
        // stacked lists that were previously identical grey blocks. The hue is
        // the only thing that has to differ - the layout already matches.
        colors = CardDefaults.cardColors(containerColor = domainSurface(accent)),
        border = BorderStroke(1.dp, BorderDefault)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Section Header
            //
            // Two lines, 2026-12-16: the title and the kcal pill on line one,
            // the macro split on line two. Before this, title + kcal + P + C + F
            // were all on one Row, and a day with 4 items squeezed the macro
            // chips into a wrapped pile beside the title (visible in Sam's
            // 15 Dec screenshot).
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = sectionTitle,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )

                        // e.g. the "733 kcal" pill beside the slot name
                        if (totalKcal > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accent.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "$totalKcal kcal",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accent
                                )
                            }
                        }
                    }

                    // "P: 25g · C: 79g · F: 34g" - a macro with nothing in it is
                    // left out rather than printed as 0g, the same rule the old
                    // inline chips followed.
                    val macroParts = listOfNotNull(
                        if (totalProtein > 0) "P: ${totalProtein}g" else null,
                        if (totalCarbs > 0) "C: ${totalCarbs}g" else null,
                        if (totalFat > 0) "F: ${totalFat}g" else null,
                    )
                    if (totalKcal > 0 && macroParts.isNotEmpty()) {
                        Text(
                            text = macroParts.joinToString("  \u00b7  "),
                            fontSize = 13.sp,
                            color = TextMuted
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // "+" button to add meal to this section. Bare glyph on the
                    // card, no filled circle (2026-12-16, run 252): the mock has
                    // it as a plain teal plus, and a grey disc behind a plus is
                    // a button that looks like a badge.
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onAddClick() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("+", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TealHighlight)
                    }

                    // Chevron expand/collapse
                    Text(
                        text = if (isExpanded) "▴" else "▾",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                }
            }

            // Expanded Meal Items inside
            if (isExpanded) {
                // Before the empty-state branch: the card must appear even when
                // the section has nothing in it yet, which is the common case for
                // adding a first item to Snacks.
                pendingConfirm?.invoke()

                if (localMeals.isEmpty() && otherAppMeals.isEmpty()) {
                    Text(
                        text = "No $sectionTitle logged yet",
                        fontSize = 12.sp,
                        color = TextMuted,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    // Rows sit straight on the meal card, split by hairlines; no
                    // box inside a box (2026-12-16). rowSurface is the card's own
                    // colour - the swipe foreground needs an opaque fill so the
                    // Edit/Delete buttons stay hidden behind it.
                    val rowSurface = domainSurface(accent)
                    Column {
                        // LOCAL MEALS: swipe-left to reveal actions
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

                        // HC-SOURCED ENTRIES: Hidden by default with disclosure one-liner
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
                                    text = if (isOtherAppsExpanded) "▴" else "▾",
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

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Line 1: the food. Line 2: portion and time. 2026-12-16: the serving
        // used to sit inline after the name with a leading dot ("9 pieces" +
        // "391 kcal" on the right ran together as "9 pieces391 kcal" in Sam's
        // 15 Dec screenshot); the portion has its own line now, which is also
        // where MFP puts it.
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = meal.name.ifBlank { "Meal" },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextForeground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tag != null) {
                    Text(
                        text = tag,
                        fontSize = 11.sp,
                        color = TextMuted,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(DarkCardSurface)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            val subLine = listOfNotNull(
                meal.portionLabel?.takeIf { it.isNotBlank() },
                timeStr
            ).joinToString("  \u00b7  ")
            Text(
                text = subLine,
                fontSize = 13.sp,
                color = TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "${shownKcal ?: meal.kcal.roundToInt()} kcal",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = TextForeground
            )
            meal.protein?.let {
                Text(
                    text = "${it.toInt()}g P",
                    fontSize = 13.sp,
                    // The protein hue, not the page teal: the My Day protein
                    // tile is MacroProtein and this is the same word.
                    color = MacroProtein
                )
            }
        }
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
    defaultMealType: String,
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
    var selectedMealType by remember { mutableStateOf(defaultMealType) }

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
                            text = product.productName ?: "Product",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextForeground
                        )
                        product.brands?.takeIf { it.isNotBlank() }?.let {
                            Text(text = it, fontSize = 12.sp, color = TextMuted)
                        }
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

            // Meal Type Selector Chips
            val mealTypes = listOf("breakfast", "lunch", "dinner", "snacks")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                mealTypes.forEach { type ->
                    val isSelected = selectedMealType.equals(type, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) TealHighlight else SecondaryFill)
                            .border(
                                BorderStroke(1.dp, if (isSelected) TealHighlight else BorderDefault),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable { selectedMealType = type }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = type.replaceFirstChar { it.uppercase() },
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) Color.Black else TextForeground
                        )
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
                                mealType = selectedMealType,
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
                                name = product.displayName,
                                kcal = scaled.kcal,
                                protein = scaled.protein,
                                carbs = scaled.carbs,
                                fat = scaled.fat,
                                timestamp = timestamp,
                                mealType = selectedMealType,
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    recentMatches.forEach { food ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(DarkCardSurface)
                                .border(BorderStroke(1.dp, TealHighlight), RoundedCornerShape(12.dp))
                                .clickable {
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
                                        )
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${food.name} · ${food.kcal.roundToInt()} kcal · ${recentAgeLabel(food.daysAgo)}",
                                fontSize = 12.sp,
                                color = TextForeground
                            )
                        }
                    }
                }
            }

            // Local curated items
            if (matchedFavourites.isNotEmpty() || matchedRecipes.isNotEmpty()) {
                Text("LOCAL FOODS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    matchedFavourites.forEach { fav ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(DarkCardSurface)
                                .border(BorderStroke(1.dp, TealHighlight), RoundedCornerShape(12.dp))
                                .clickable { onSelectFavourite(fav) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("★ ${fav.name} · ${fav.kcalPerServing} kcal", fontSize = 12.sp, color = TextForeground)
                        }
                    }

                    matchedRecipes.forEach { r ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(DarkCardSurface)
                                .border(BorderStroke(1.dp, BorderDefault), RoundedCornerShape(12.dp))
                                .clickable { onSelectRecipe(r) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("${r.name} · ${r.perPortionKcal} kcal", fontSize = 12.sp, color = TealHighlight)
                        }
                    }
                }
            }

            if (genericSearchResults.isNotEmpty()) {
                Text("GENERIC FOODS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextMuted)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    genericSearchResults.forEach { product: ProductResult ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectOffProduct(product) },
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
                            border = BorderStroke(1.dp, BorderDefault)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = product.productName ?: "Product",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextForeground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subtitle = listOfNotNull(
                                        product.brands?.takeIf { it.isNotBlank() },
                                        product.servingSize ?: product.servingQuantityGrams?.let { "${it.toInt()}g" }
                                    ).joinToString(" · ")
                                    if (subtitle.isNotBlank()) {
                                        Text(text = subtitle, fontSize = 12.sp, color = TextMuted, maxLines = 1)
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${product.kcalPerServing} kcal",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TealHighlight
                                    )
                                    Text(
                                        text = "${String.format(Locale.US, "%.1f", product.proteinPerServing)}g P",
                                        fontSize = 12.sp,
                                        color = TextMuted
                                    )
                                }
                            }
                        }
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
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMenuItem(item) },
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
                            border = BorderStroke(1.dp, TealHighlight.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextForeground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.brand} · ${item.serving}",
                                        fontSize = 12.sp,
                                        color = TextMuted,
                                        maxLines = 1
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${item.kcal.toInt()} kcal",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TealHighlight
                                    )
                                    Text(
                                        text = item.protein?.let { String.format(Locale.US, "%.0f", it) + "g P" } ?: "tap to log",
                                        fontSize = 12.sp,
                                        color = TextMuted
                                    )
                                }
                            }
                        }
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
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectOffProduct(product) },
                            shape = RoundedCornerShape(8.dp),
                            colors = CardDefaults.cardColors(containerColor = DarkCardSurface),
                            border = BorderStroke(1.dp, BorderDefault)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = product.productName ?: "Product",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TextForeground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val subtitle = listOfNotNull(
                                        product.brands?.takeIf { it.isNotBlank() },
                                        product.servingSize ?: product.servingQuantityGrams?.let { "${it.toInt()}g" }
                                    ).joinToString(" · ")
                                    if (subtitle.isNotBlank()) {
                                        Text(text = subtitle, fontSize = 12.sp, color = TextMuted, maxLines = 1)
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "${product.kcalPerServing} kcal",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = TealHighlight
                                    )
                                    Text(
                                        text = "${String.format(Locale.US, "%.1f", product.proteinPerServing)}g P",
                                        fontSize = 12.sp,
                                        color = TextMuted
                                    )
                                }
                            }
                        }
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
