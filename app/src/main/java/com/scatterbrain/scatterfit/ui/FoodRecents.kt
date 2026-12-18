package com.scatterbrain.scatterfit.ui

import com.scatterbrain.scatterfit.data.GENERIC_BRAND
import kotlin.math.roundToInt

/**
 * One line in the "Recents" list, with enough evidence to explain why it is there.
 *
 * [uses] is shown on the row ("3x") because an ordering nobody can account for reads
 * as random. If most-used rises to the top, the count has to be visible or the list
 * looks arbitrary the moment a familiar food is not first.
 */
data class RecentFood(
    val name: String,
    val uses: Int,
    val daysAgo: Int,
    val kcal: Double,
    val protein: Double?,
    val carbs: Double?,
    val fat: Double?,
    val portionGrams: Double?,
    val portionLabel: String?,
    val displayName: String?,
    val lastUsedMs: Long,
    /** The brand, split out of the name: "Ciabatta" + "Waitrose", never "Ciabatta (Waitrose)". */
    val brand: String? = null,
    /** Came from the generic library - shown as a badge, never as part of the name. */
    val isGeneric: Boolean = false,
)

/**
 * Rank a food history by how recently AND how often each food was logged.
 *
 * Sam, 2026-11-24: "there should be a dropdown list of 'recently used' with most used
 * foods rising to the top of the list. The recents on the current list just show 4 or
 * 5 food items, of which, only 2 are actually recently used."
 *
 * What was there before was not a recents list at all: the UI took the first five
 * saved presets with `presets.filter { it.kcal > 0 }.take(5)`. Presets are ordered by
 * last use, but they are deduplicated by name+kcal+macros, so a food logged once
 * months ago sat next to a staple. Nothing was counting.
 *
 * Score = uses / (1 + daysAgo / [DECAY_DAYS]).
 *
 * Frequency weighted by recency, rather than plain last-used order, because the
 * question a recents list answers is "what do I eat", not "what did I type last".
 * A food logged four times in the last fortnight is a habit; one logged yesterday and
 * never before is an experiment. Plain recency puts the experiment on top.
 *
 * A one-off older than [staleOneOffDays] is dropped entirely: it is not recent, and it
 * is not a habit, so it has no claim to a slot. That is precisely the "only 2 are
 * actually recently used" complaint.
 */
fun rankRecentFoods(
    meals: List<LoggedMeal>,
    nowMs: Long,
    limit: Int = 8,
    staleOneOffDays: Int = 30,
    decayDays: Double = 7.0,
): List<RecentFood> {
    if (meals.isEmpty() || limit <= 0) return emptyList()

    val grouped = meals
        .filter { it.name.isNotBlank() && it.timestamp > 0L }
        // Grouped on the FOOD, not the stored string: "Ciabatta" (saved with the
        // brand in its own field since 2026-12-18) and "Ciabatta (Waitrose)" (the
        // old shape) are one food, not two.
        .groupBy { normaliseFoodName(it.foodTitle) }

    return grouped.values
        .mapNotNull { entries ->
            val newest = entries.maxByOrNull { it.timestamp } ?: return@mapNotNull null
            val uses = entries.size
            val daysAgo = (((nowMs - newest.timestamp).coerceAtLeast(0L)) / 86_400_000L).toInt()
            if (uses == 1 && daysAgo > staleOneOffDays) return@mapNotNull null

            val score = uses / (1.0 + daysAgo / decayDays)
            RecentFood(
                name = newest.foodTitle,
                uses = uses,
                daysAgo = daysAgo,
                kcal = newest.kcal,
                protein = newest.protein,
                carbs = newest.carbs,
                fat = newest.fat,
                portionGrams = newest.portionGrams,
                portionLabel = newest.portionLabel,
                displayName = newest.displayName,
                lastUsedMs = newest.timestamp,
                brand = newest.foodBrand,
                isGeneric = isGenericFoodName(newest.name),
            ) to score
        }
        .sortedWith(
            compareByDescending<Pair<RecentFood, Double>> { it.second }
                // A stable tie-break: identical scores fall back to the newer use, so
                // the order cannot flip between recompositions and look random.
                .thenByDescending { it.first.lastUsedMs }
                .thenBy { it.first.name.lowercase() }
        )
        .take(limit)
        .map { it.first }
}

/**
 * A generic entry logged before 2026-12-17 was saved as "Chicken breast (Generic)",
 * because ProductResult.displayName appended its placeholder brand. The suffix is
 * stripped for display and a badge carries the same fact instead.
 */
fun isGenericFoodName(raw: String): Boolean =
    raw.trim().endsWith(" ($GENERIC_BRAND)", ignoreCase = true)

/** The logged name with the old "(Generic)" suffix off it. */
fun foodDisplayName(raw: String): String =
    if (isGenericFoodName(raw)) raw.trim().dropLast(" ($GENERIC_BRAND)".length) else raw.trim()

/** A logged food, split back into the food and the brand. */
data class FoodNameParts(val name: String, val brand: String?)

/**
 * "Ciabatta (Waitrose)" -> Ciabatta + Waitrose.
 *
 * Every logged meal used to be saved with the brand glued to the name by
 * ProductResult.displayName, and chain menu items as "Costa - Tuna Melt Panini".
 * Sam, 2026-12-18: the brand belongs on the second line, not in the title. Since
 * that date the brand is stored in [LoggedMeal.brand]; this reads both shapes, so
 * two years of history does not need touching.
 *
 * The bracket is only a brand when it is a trailing " (something)" - "Chicken
 * breast (Generic)" is the placeholder in brackets, so it is dropped instead.
 */
fun splitFoodBrand(raw: String): FoodNameParts {
    val s = raw.trim()
    if (isGenericFoodName(s)) return FoodNameParts(foodDisplayName(s), null)

    // "Costa - Tuna Melt Panini": the chain first, then the item.
    val dash = s.indexOf(" \u2014 ")
    if (dash > 0 && dash + 3 < s.length) {
        return FoodNameParts(s.substring(dash + 3).trim(), s.substring(0, dash).trim())
    }

    // "Ciabatta (Waitrose)": the brand was appended in brackets.
    if (s.endsWith(")")) {
        val open = s.lastIndexOf(" (")
        if (open > 0 && open + 2 < s.length - 1) {
            return FoodNameParts(s.substring(0, open).trim(), s.substring(open + 2, s.length - 1).trim())
        }
    }

    return FoodNameParts(s, null)
}

/**
 * "Preset" is not a maker.
 *
 * MealPreset.toProductResult wrote brands = "Preset" until 2026-12-18, so every
 * re-logged preset was saved with Preset in the brand field - and it showed on the
 * card as one ("Vieve ... Protein Water / 85 kcal - 500 ml - Preset"). Worse, a
 * non-blank brand told foodTitle to leave the name alone, so the bracketed brand
 * the preset had copied in stayed in the title and the row sat next to its own
 * product. Dropping the placeholder hands the name back to splitFoodBrand, which
 * merges the two rows.
 */
fun isPlaceholderBrand(raw: String?): Boolean {
    val b = raw?.trim()?.lowercase() ?: return false
    return b == "preset" || b == GENERIC_BRAND.lowercase()
}

/**
 * An Open Food Facts name often carries its own brand ("Waitrose Free range eggs")
 * and the brand field carries it too, so the card said it twice. Move a leading
 * brand off the name when it is the same word, whole: "Waitrose" comes off
 * "Waitrose Free range eggs", never off "Waitroseland".
 */
fun stripLeadingBrand(name: String, brand: String?): String {
    val n = name.trim()
    val b = brand?.trim().orEmpty()
    if (b.isEmpty() || !n.startsWith(b, ignoreCase = true)) return n
    val rest = n.substring(b.length)
    if (rest.isEmpty()) return n
    val sep = rest.first()
    if (!(sep.isWhitespace() || sep == ',' || sep == '-' || sep == '\u2013' || sep == '\u2014' || sep == '\u00b7')) return n
    val trimmed = rest.trimStart { it.isWhitespace() || it == ',' || it == '-' || it == '\u2013' || it == '\u2014' || it == '\u00b7' }.trim()
    return trimmed.ifEmpty { n }
}

/**
 * Open Food Facts brand tags are lowercase slugs - "morrisons", "vieve" - and that
 * looked like a typo next to "Nando's". Only an all-lowercase brand is touched, so a
 * brand that already has its own capitals ("Isle Of Wight Tomatoes") is left alone.
 */
fun displayBrand(raw: String): String {
    val b = raw.trim()
    if (b != b.lowercase()) return b
    return b.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}

/** The food, without the brand. */
val LoggedMeal.foodTitle: String
    get() {
        val stored = brand?.takeIf { it.isNotBlank() && !isPlaceholderBrand(it) }
        if (stored != null) {
            // A name that still repeats the brand - in brackets ("Ciabatta (Waitrose)")
            // or at the front ("Waitrose Free range eggs") - saved alongside a brand
            // field is tidied here, so the card never says it twice.
            val parts = if (isLocal) splitFoodBrand(name) else FoodNameParts(name.trim(), null)
            val base = if (parts.brand != null && parts.brand.equals(stored, ignoreCase = true)) parts.name else name.trim()
            return stripLeadingBrand(base, stored)
        }
        if (!isLocal) return name.trim()
        val parts = splitFoodBrand(name)
        return stripLeadingBrand(parts.name, parts.brand)
    }

/** The maker: a field since 2026-12-18, inside the name before that. */
val LoggedMeal.foodBrand: String?
    get() {
        val stored = brand?.takeIf { it.isNotBlank() && !isPlaceholderBrand(it) }
        val raw = stored ?: (if (isLocal) splitFoodBrand(name).brand else null)
        return raw?.takeIf { it.isNotBlank() }?.let { displayBrand(it) }
    }

/** "Chorizo", " chorizo ", "CHORIZO" are one food, not three. */
fun normaliseFoodName(raw: String): String =
    raw.trim().lowercase().replace(Regex("\\s+"), " ")

/** "3x" for a habit, nothing for a first-time entry. */
fun recentUsesLabel(uses: Int): String? = if (uses > 1) "${uses}x" else null

/** "Today" / "Yesterday" / "5d ago" - the second half of why a row is where it is. */
fun recentAgeLabel(daysAgo: Int): String = when {
    daysAgo <= 0 -> "today"
    daysAgo == 1 -> "yesterday"
    daysAgo < 7 -> "${daysAgo}d ago"
    daysAgo < 14 -> "last week"
    daysAgo < 60 -> "${(daysAgo / 7.0).roundToInt()}w ago"
    else -> "${(daysAgo / 30.0).roundToInt()}mo ago"
}

/**
 * The day's food as one list, earliest first.
 *
 * On 2026-12-18 the four cards (Breakfast / Lunch / Dinner / Snacks) became one
 * timeline. [LoggedMeal.mealType] is still on every entry - Health Connect
 * carries it and Daily's dedupe compares it - but it no longer decides where a
 * row appears. The clock does.
 */
fun timelineMeals(meals: List<LoggedMeal>): List<LoggedMeal> =
    meals.sortedBy { it.timestamp }
