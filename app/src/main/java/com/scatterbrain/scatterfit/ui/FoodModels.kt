package com.scatterbrain.scatterfit.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.scatterbrain.scatterfit.core.todayKey
import com.scatterbrain.scatterfit.data.HealthRecord
import com.scatterbrain.scatterfit.data.RestaurantMenuItem
import com.scatterbrain.scatterfit.sync.SyncHub
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import java.time.Instant
import java.util.UUID

@Serializable
data class LoggedMeal(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val kcal: Double,
    val protein: Double? = null,
    val carbs: Double? = null,
    val fat: Double? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val dayKey: String = "",
    val mealType: String = "snacks", // breakfast | lunch | dinner | snacks
    val isLocal: Boolean = true,
    val portionGrams: Double? = null,
    val portionLabel: String? = null,
    val displayName: String? = null,
    /**
     * The brand, kept apart from the name (Sam, 2026-12-18). Until this date the
     * name was saved as "Ciabatta (Waitrose)" because ProductResult.displayName
     * appended the brand; the card put the whole string on the first line and there
     * was nothing left to show on the second. Null for anything that is just a food
     * (a recipe, a manual entry) and for every entry logged before the split.
     */
    val brand: String? = null,
    val note: String? = null,
) {
    fun toHealthRecord(): HealthRecord {
        val startIso = Instant.ofEpochMilli(timestamp).toString()
        val data = buildJsonObject {
            put("name", JsonPrimitive(name.ifBlank { "Meal" }))
            // `meal` is the meal TYPE (breakfast/lunch/dinner/snacks) - the same field
            // Health Connect records carry, and the one Daily's cross-source dedupe
            // compares. It used to hold the food name, so a local copy could never
            // match a Health Connect copy of the same food.
            put("meal", JsonPrimitive(mealType))
            put("kcal", JsonPrimitive(kcal))
            protein?.let { put("protein", JsonPrimitive(it)) }
            carbs?.let { put("carbs", JsonPrimitive(it)) }
            fat?.let { put("fat", JsonPrimitive(it)) }
            put("mealType", JsonPrimitive(mealType))
            // The day this food belongs to. Daily files records by their start time;
            // carrying the day too means a stamp can never move a food to another day.
            if (dayKey.isNotBlank()) put("dayKey", JsonPrimitive(dayKey))
            portionGrams?.let { put("portionGrams", JsonPrimitive(it)) }
            portionLabel?.let { put("portionLabel", JsonPrimitive(it)) }
        }
        return HealthRecord(
            app = "app",
            start = startIso,
            end = startIso,
            data = data
        )
    }
}

/**
 * Timestamp for a meal logged onto [dayKey]: now when it is today, noon on that day
 * otherwise. ONE rule for every log path - the confirm card used to build its
 * LoggedMeal without a timestamp and take the default (now), so a food added while
 * viewing another day was saved on that day but bucketed to today by the Daily
 * pipeline (which files foods by start time).
 */
fun timestampForDay(dayKey: String): Long {
    val zone = java.time.ZoneId.systemDefault()
    if (dayKey.isBlank() || dayKey == todayKey(zone)) return System.currentTimeMillis()
    val date = runCatching { java.time.LocalDate.parse(dayKey) }.getOrNull()
        ?: return System.currentTimeMillis()
    return date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
}

fun guessMealType(hour: Int): String = when {
    hour < 11 -> "breakfast"
    hour < 15 -> "lunch"
    hour < 21 -> "dinner"
    else -> "snacks"
}

fun com.scatterbrain.scatterfit.data.MealEntry.toLoggedMeal(dayKey: String): LoggedMeal {
    val guessedType = when (meal.lowercase()) {
        "breakfast", "lunch", "dinner", "snacks" -> meal.lowercase()
        else -> guessMealType(
            time?.let {
                runCatching {
                    java.time.Instant.parse(it).atZone(java.time.ZoneId.systemDefault()).hour
                }.getOrNull()
            } ?: 12
        )
    }
    val isAppLocal = source.equals("local", ignoreCase = true) ||
            source.equals("app", ignoreCase = true) ||
            source.contains("scatterfit", ignoreCase = true)
    return LoggedMeal(
        id = "pipeline-$dayKey-${name.hashCode()}-${kcal.toInt()}",
        name = name,
        kcal = kcal,
        protein = protein,
        carbs = carbs,
        fat = fat,
        timestamp = time?.let { com.scatterbrain.scatterfit.data.parseMillis(it) } ?: System.currentTimeMillis(),
        dayKey = dayKey,
        mealType = guessedType,
        isLocal = isAppLocal
    )
}

data class MealPreset(
    val name: String,
    val kcal: Double,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?,
    val lastUsedTimestamp: Long,
    val portionGrams: Double? = null,
    val portionLabel: String? = null,
    val displayName: String? = null,
    val brand: String? = null,
    val note: String? = null,
)

fun deriveMealPresets(meals: List<LoggedMeal>, limit: Int = 8): List<MealPreset> {
    return meals
        .sortedByDescending { it.timestamp }
        .distinctBy { Triple(it.name.trim().lowercase(), it.kcal, Triple(it.protein, it.carbs, it.fat)) }
        .take(limit)
        .map {
            MealPreset(
                // foodTitle/foodBrand rather than the raw fields: an old row may carry
                // the brand in its name, or the literal "Preset" in its brand field,
                // and a preset has to hold the clean pair or re-logging it writes both
                // shapes back ("Ciabatta (Waitrose)" with brand Waitrose).
                name = it.foodTitle,
                kcal = it.kcal,
                protein = it.protein,
                carbs = it.carbs,
                fat = it.fat,
                lastUsedTimestamp = it.timestamp,
                portionGrams = it.portionGrams,
                portionLabel = it.portionLabel,
                displayName = it.displayName,
                brand = it.foodBrand,
                note = it.note,
            )
        }
}

fun MealPreset.toProductResult(): com.scatterbrain.scatterfit.data.ProductResult {
    val portion = portionGrams?.takeIf { it > 0.0 } ?: 100.0
    val unit = portionLabel?.let { com.scatterbrain.scatterfit.data.parseServingSize(it)?.unit }
        ?: com.scatterbrain.scatterfit.data.inferPortionUnit(name, servingSize = portionLabel)
    val ratio = 100.0 / portion
    val nutriments = com.scatterbrain.scatterfit.data.OffNutriments(
        energyKcal_100g = kcal * ratio,
        proteins_100g = protein?.let { it * ratio },
        carbohydrates_100g = carbs?.let { it * ratio },
        fat_100g = fat?.let { it * ratio }
    )
    val sSize = portionLabel ?: "${com.scatterbrain.scatterfit.data.formatAmount(portion)} $unit"
    return com.scatterbrain.scatterfit.data.ProductResult(
        code = "preset_${name.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
        productName = name,
        // "Preset" was never a brand - it showed on the confirm card as one. The
        // real brand rides along when the food has one, and is simply absent when not.
        brands = brand,
        categories = if (unit == "ml") "beverage" else null,
        servingSize = sSize,
        servingQuantity = kotlinx.serialization.json.JsonPrimitive(portion),
        nutriments = nutriments
    )
}

class FoodStorage(private val context: Context) {
    private val prefs = context.getSharedPreferences("scatterfit_food_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun loadLoggedMeals(dayKey: String): List<LoggedMeal> {
        val raw = prefs.getString("logged_meals_$dayKey", null) ?: return emptyList()
        return try {
            json.decodeFromString<List<LoggedMeal>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveLoggedMeals(dayKey: String, meals: List<LoggedMeal>) {
        val raw = json.encodeToString(meals)
        prefs.edit().putString("logged_meals_$dayKey", raw).apply()
    }

    fun getMealsForDay(dayKey: String): List<LoggedMeal> = loadLoggedMeals(dayKey)

    fun saveMeal(meal: LoggedMeal) {
        val current = loadLoggedMeals(meal.dayKey).toMutableList()
        val index = current.indexOfFirst { it.id == meal.id }
        if (index >= 0) {
            current[index] = meal
        } else {
            current.add(meal)
        }
        saveLoggedMeals(meal.dayKey, current)
    }

    fun removeMeal(dayKey: String, id: String) {
        val current = loadLoggedMeals(dayKey).filterNot { it.id == id }
        saveLoggedMeals(dayKey, current)
    }

    fun loadAll(): Map<String, List<LoggedMeal>> {
        val result = mutableMapOf<String, List<LoggedMeal>>()
        val allEntries = prefs.all ?: return emptyMap()
        for (key in allEntries.keys) {
            if (key.startsWith("logged_meals_")) {
                val dayKey = key.removePrefix("logged_meals_")
                result[dayKey] = loadLoggedMeals(dayKey)
            }
        }
        return result
    }

    fun getAllMeals(): List<LoggedMeal> {
        return loadAll().values.flatten()
    }

    fun getLoggedDays(): Map<String, Int> {
        val result = mutableMapOf<String, Int>()
        val allEntries = prefs.all ?: return emptyMap()
        for (key in allEntries.keys) {
            if (key.startsWith("logged_meals_")) {
                val dayKey = key.removePrefix("logged_meals_")
                val meals = loadLoggedMeals(dayKey)
                if (meals.isNotEmpty()) {
                    result[dayKey] = meals.size
                }
            }
        }
        return result
    }
}

class FoodTrackerViewModel(
    val storage: FoodStorage? = null,
    val savedFoodStore: SavedFoodStore? = null,
    initialDayKey: String = todayKey(),
) : ViewModel() {
    var activeDayKey by mutableStateOf(initialDayKey)
        private set
    val inMemoryStorage = mutableMapOf<String, MutableList<LoggedMeal>>()

    var mealName by mutableStateOf("")
    var kcalInput by mutableStateOf("")
    var proteinInput by mutableStateOf("")
    var carbsInput by mutableStateOf("")
    var fatInput by mutableStateOf("")
    var portionGramsInput by mutableStateOf<Double?>(null)
    var portionLabelInput by mutableStateOf<String?>(null)

    /**
     * The meal bucket for whatever is logged now.
     *
     * It used to be a piece of state the user set with four chips. The chips are
     * gone (2026-12-18: one timeline, not Breakfast/Lunch/Dinner/Snacks), so this
     * is read from the clock every time it is needed. The field still exists on
     * every entry: Health Connect records carry a meal type and Daily's dedupe
     * compares it, so the bucket is derived rather than dropped.
     */
    val mealTypeInput: String
        get() = guessMealType(java.time.LocalTime.now().hour)

    var pendingConfirmProduct by mutableStateOf<com.scatterbrain.scatterfit.data.ProductResult?>(null)
    var barcodeNotFound by mutableStateOf(false)

    private val _mealsForDay = MutableStateFlow<List<LoggedMeal>>(emptyList())
    val mealsForDay: StateFlow<List<LoggedMeal>> = _mealsForDay.asStateFlow()

    private val _presets = MutableStateFlow<List<MealPreset>>(emptyList())
    val presets: StateFlow<List<MealPreset>> = _presets.asStateFlow()

    /**
     * Every meal ever logged, newest first.
     *
     * The "Recents" list needs the whole history, not just today's meals, and it needs
     * to COUNT: how often a food was eaten decides its position, so a deduplicated
     * preset list cannot answer the question. Exposed separately from [presets] rather
     * than replacing it - presets are still the right shape for the "Quick add" chips.
     */
    private val _mealHistory = MutableStateFlow<List<LoggedMeal>>(emptyList())
    val mealHistory: StateFlow<List<LoggedMeal>> = _mealHistory.asStateFlow()

    private val _recipes = MutableStateFlow<List<Recipe>>(emptyList())
    val recipes: StateFlow<List<Recipe>> = _recipes.asStateFlow()

    private val _favourites = MutableStateFlow<List<FavouriteFood>>(emptyList())
    val favourites: StateFlow<List<FavouriteFood>> = _favourites.asStateFlow()

    init {
        setDayKey(initialDayKey)
        refreshPresets()
        refreshSavedFoods()
        syncStorageToPipeline()
    }

    fun refreshSavedFoods() {
        savedFoodStore?.let {
            _recipes.value = it.allRecipes()
            _favourites.value = it.allFavourites()
        }
    }

    fun logFavourite(favourite: FavouriteFood, targetMealType: String = mealTypeInput) {
        val timestamp = timestampForDay(activeDayKey)
        val meal = LoggedMeal(
            name = favourite.name,
            kcal = favourite.kcalPerServing.toDouble(),
            protein = favourite.proteinPerServing.toDouble(),
            timestamp = timestamp,
            dayKey = activeDayKey,
            mealType = targetMealType
        )
        if (storage != null) {
            storage.saveMeal(meal)
            syncStorageToPipeline()
        } else {
            val list = inMemoryStorage.getOrPut(activeDayKey) { mutableListOf() }
            list.add(meal)
        }
        setDayKey(activeDayKey)
        refreshPresets()
    }

    /**
     * One-tap log of a chain menu item. No confirm sheet on purpose: the whole
     * point is that a café lunch is one tap, and the portion is already exact
     * because the figures are published per portion. Undo still lives on the
     * meal row for the times it's the wrong item.
     */
    fun logRestaurantItem(item: RestaurantMenuItem, targetMealType: String = mealTypeInput) {
        val timestamp = timestampForDay(activeDayKey)
        val meal = LoggedMeal(
            name = item.name,
            brand = item.brand,
            // Kept whole for search: typing "costa" has to find the tuna melt,
            // and it is no longer in the name.
            displayName = item.displayName,
            kcal = item.kcal,
            protein = item.protein,
            carbs = item.carbs,
            fat = item.fat,
            timestamp = timestamp,
            dayKey = activeDayKey,
            mealType = targetMealType,
            portionLabel = item.serving
        )
        if (storage != null) {
            storage.saveMeal(meal)
            syncStorageToPipeline()
        } else {
            val list = inMemoryStorage.getOrPut(activeDayKey) { mutableListOf() }
            list.add(meal)
        }
        setDayKey(activeDayKey)
        refreshPresets()
    }

    fun logRecipePortion(recipe: Recipe, targetMealType: String = mealTypeInput) {
        val timestamp = timestampForDay(activeDayKey)
        val meal = LoggedMeal(
            name = recipe.name,
            kcal = recipe.perPortionKcal.toDouble(),
            protein = recipe.perPortionProtein.toDouble(),
            carbs = recipe.perPortionCarbs?.toDouble(),
            fat = recipe.perPortionFat?.toDouble(),
            timestamp = timestamp,
            dayKey = activeDayKey,
            mealType = targetMealType
        )
        if (storage != null) {
            storage.saveMeal(meal)
            syncStorageToPipeline()
        } else {
            val list = inMemoryStorage.getOrPut(activeDayKey) { mutableListOf() }
            list.add(meal)
        }
        if (recipe.portionsInPool > 0) {
            savedFoodStore?.decrementPool(recipe.id)
            refreshSavedFoods()
        }
        setDayKey(activeDayKey)
        refreshPresets()
    }

    fun logCustomMeal(meal: LoggedMeal) {
        val targetDay = if (meal.dayKey.isNotBlank()) meal.dayKey else activeDayKey
        val mealWithDay = meal.copy(dayKey = targetDay)
        if (storage != null) {
            storage.saveMeal(mealWithDay)
            syncStorageToPipeline()
        } else {
            val list = inMemoryStorage.getOrPut(targetDay) { mutableListOf() }
            val index = list.indexOfFirst { it.id == mealWithDay.id }
            if (index >= 0) {
                list[index] = mealWithDay
            } else {
                list.add(mealWithDay)
            }
        }
        setDayKey(activeDayKey)
        refreshPresets()
    }

    fun updateMeal(id: String, meal: LoggedMeal) {
        val updatedMeal = meal.copy(id = id)
        logCustomMeal(updatedMeal)
    }

    fun setDayKey(dayKey: String) {
        activeDayKey = dayKey
        _mealsForDay.value = (storage?.getMealsForDay(dayKey) ?: inMemoryStorage[dayKey] ?: emptyList())
            .sortedByDescending { it.timestamp }
    }

    fun refreshPresets() {
        val allMeals = storage?.getAllMeals() ?: inMemoryStorage.values.flatten()
        _presets.value = deriveMealPresets(allMeals, limit = 8)
        _mealHistory.value = allMeals.sortedByDescending { it.timestamp }
    }

    fun applyPreset(preset: MealPreset) {
        mealName = preset.name
        kcalInput = if (preset.kcal % 1.0 == 0.0) preset.kcal.toInt().toString() else preset.kcal.toString()
        proteinInput = preset.protein?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: ""
        carbsInput = preset.carbs?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: ""
        fatInput = preset.fat?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString() } ?: ""
        portionGramsInput = preset.portionGrams
        portionLabelInput = preset.portionLabel
    }

    fun saveCurrentMeal(saveAsFavourite: Boolean = false): Boolean {
        val kcal = kcalInput.toDoubleOrNull() ?: return false
        val cleanName = mealName.trim().ifBlank { "Meal" }
        val timestamp = timestampForDay(activeDayKey)
        val p = proteinInput.toDoubleOrNull()
        val meal = LoggedMeal(
            name = cleanName,
            kcal = kcal,
            protein = p,
            carbs = carbsInput.toDoubleOrNull(),
            fat = fatInput.toDoubleOrNull(),
            timestamp = timestamp,
            dayKey = activeDayKey,
            mealType = mealTypeInput,
            portionGrams = portionGramsInput,
            portionLabel = portionLabelInput
        )
        if (storage != null) {
            storage.saveMeal(meal)
            syncStorageToPipeline()
        } else {
            val list = inMemoryStorage.getOrPut(activeDayKey) { mutableListOf() }
            list.add(meal)
        }

        if (saveAsFavourite) {
            savedFoodStore?.toggleFavourite(
                FavouriteFood(
                    name = cleanName,
                    kcalPerServing = kcal.toInt(),
                    proteinPerServing = p?.toInt() ?: 0
                )
            )
            refreshSavedFoods()
        }

        mealName = ""
        kcalInput = ""
        proteinInput = ""
        carbsInput = ""
        fatInput = ""
        portionGramsInput = null
        portionLabelInput = null

        setDayKey(activeDayKey)
        refreshPresets()
        return true
    }

    fun deleteMeal(id: String) {
        if (storage != null) {
            storage.removeMeal(activeDayKey, id)
            syncStorageToPipeline()
        } else {
            inMemoryStorage[activeDayKey]?.removeAll { it.id == id }
        }
        setDayKey(activeDayKey)
        refreshPresets()
    }

    private fun syncStorageToPipeline() {
        val allMeals = storage?.getAllMeals() ?: emptyList()
        val records = allMeals.map { it.toHealthRecord() }
        SyncHub.updateLocalFoodLog(records)
    }
}
