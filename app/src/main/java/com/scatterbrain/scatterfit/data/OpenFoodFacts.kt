package com.scatterbrain.scatterfit.data

import android.content.Context
import android.util.Log
import com.scatterbrain.scatterfit.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * A field Open Food Facts is not consistent about.
 *
 * OFF's newer search index returns `categories` and `brands` as ARRAYS
 * (["en:meats", "en:chorizos"]) while its older API returns the same fields as
 * plain strings ("Meats, Chorizos"). The app declared them as String, so a single
 * array-shaped hit threw a SerializationException for the WHOLE response - and
 * parseSaSearchJson caught it, returned null, and the search silently fell through
 * to the legacy endpoint, whose first page is sorted by popularity rather than
 * relevance. That is why searching "chorizo" (2026-11-24) produced nothing at all:
 * the new search had 100 hits and 29 of them usable, and none of them were read.
 *
 * This deserialises either shape into one joined string, strips the "en:" language
 * prefix from category tags, and never throws for a scalar/array mismatch.
 */
object FlexibleTextSerializer : KSerializer<String?> {
    override val descriptor = PrimitiveSerialDescriptor("FlexibleText", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String? {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeString()
        return flexibleText(jsonDecoder.decodeJsonElement())
    }

    override fun serialize(encoder: Encoder, value: String?) {
        encoder.encodeString(value ?: "")
    }
}

/** One joined string from a JSON scalar or array, or null when there is nothing. */
fun flexibleText(element: JsonElement?): String? {
    if (element == null) return null
    if (element is JsonArray) {
        val parts = element.mapNotNull { item ->
            (item as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }
        return parts
            .map { stripTaxonomyPrefix(it) }
            .filter { it.isNotBlank() }
            .joinToString(", ")
            .takeIf { it.isNotBlank() }
    }
    return (element as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
}

/**
 * OFF's new search index prefixes every tag with its language: `en:chorizos`, but also
 * `xx:Gusto del sol` (xx = no language stated) and `es:...` for Spanish-only entries.
 * We used to strip only `en:`, so brands reached the screen as "xx:Gusto del sol".
 * Stripping the prefix rather than a fixed list of languages because the set is open -
 * there is one per language OFF is translated into - and it is a fixed shape: two
 * lowercase letters, a colon, then the value.
 */
private val TAXONOMY_PREFIX = Regex("^[a-z]{2}:")

private fun stripTaxonomyPrefix(value: String): String = value.replaceFirst(TAXONOMY_PREFIX, "")

@Serializable
data class OffNutriments(
    val energy_100g: Double? = null,
    @SerialName("energy-kcal_100g")
    val energyKcal_100g: Double? = null,
    @SerialName("energy-kcal")
    val energyKcal: Double? = null,

    val energy_serving: Double? = null,
    @SerialName("energy-kcal_serving")
    val energyKcal_serving: Double? = null,

    val proteins_100g: Double? = null,
    val proteins_serving: Double? = null,

    val carbohydrates_100g: Double? = null,
    val carbohydrates_serving: Double? = null,

    val fat_100g: Double? = null,
    val fat_serving: Double? = null,
)

@Serializable
data class BaseNutrimentsPer100g(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val carbs: Double = 0.0,
    val fat: Double = 0.0,
)

data class ParsedPortion(
    val amount: Double,
    val unit: String,
)

data class ScaledNutriments(
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
)

data class PortionPreset(
    val id: String,
    val label: String,
    val amount: Double,
    val unit: String,
    val portionLabel: String,
)

private val LIQUID_KEYWORDS = listOf(
    "water", "drink", "juice", "milk", "beverage",
    "tea", "coffee", "soda", "cola", "smoothie",
    "shake", "beer", "wine", "cider"
)

fun parseServingSize(servingSize: String?): ParsedPortion? {
    if (servingSize.isNullOrBlank()) return null
    val match = Regex("""(?i)(\d+(?:\.\d+)?)\s*(g|ml|cl|dl|l|kg|oz)\b""").find(servingSize)
    if (match != null) {
        val rawNum = match.groupValues[1].toDoubleOrNull() ?: return null
        val rawUnit = match.groupValues[2].lowercase()
        return when (rawUnit) {
            "kg" -> ParsedPortion(rawNum * 1000.0, "g")
            "l" -> ParsedPortion(rawNum * 1000.0, "ml")
            "cl" -> ParsedPortion(rawNum * 10.0, "ml")
            "dl" -> ParsedPortion(rawNum * 100.0, "ml")
            else -> ParsedPortion(rawNum, rawUnit)
        }
    }
    val numMatch = Regex("""(\d+(?:\.\d+)?)""").find(servingSize)
    if (numMatch != null) {
        val num = numMatch.value.toDoubleOrNull() ?: return null
        return ParsedPortion(num, "g")
    }
    return null
}

fun inferPortionUnit(
    name: String?,
    category: String? = null,
    servingSize: String? = null,
    quantity: String? = null
): String {
    val sizeText = listOfNotNull(servingSize, quantity).joinToString(" ").lowercase()
    if (Regex("""\b(ml|cl|dl|fl\s*oz)\b""").containsMatchIn(sizeText) ||
        Regex("""\d+\s*l\b""").containsMatchIn(sizeText)
    ) {
        return "ml"
    }
    if (Regex("""\b(g|kg)\b""").containsMatchIn(sizeText)) {
        return "g"
    }

    val textToSearch = listOfNotNull(name, category).joinToString(" ").lowercase()
    val isLiquid = LIQUID_KEYWORDS.any { keyword ->
        textToSearch.contains(keyword)
    }

    return if (isLiquid) "ml" else "g"
}

fun computeBasePer100g(
    nutriments: OffNutriments,
    servingQuantity: Double? = null,
    isLiquid: Boolean = false,
): BaseNutrimentsPer100g {
    val sq = if (servingQuantity != null && servingQuantity > 0.0) servingQuantity else 100.0
    val scale = sq / 100.0

    // 1. Serving values
    val kcalServing = when {
        nutriments.energyKcal_serving != null && nutriments.energyKcal_serving > 0.0 -> nutriments.energyKcal_serving
        nutriments.energy_serving != null && nutriments.energy_serving > 0.0 -> nutriments.energy_serving / 4.184
        else -> null
    }
    val protServing = nutriments.proteins_serving?.takeIf { it >= 0.0 }
    val carbsServing = nutriments.carbohydrates_serving?.takeIf { it >= 0.0 }
    val fatServing = nutriments.fat_serving?.takeIf { it >= 0.0 }

    // 2. Raw 100g values
    val rawKcal100 = when {
        nutriments.energyKcal_100g != null && nutriments.energyKcal_100g > 0.0 -> nutriments.energyKcal_100g
        nutriments.energy_100g != null && nutriments.energy_100g > 0.0 -> nutriments.energy_100g / 4.184
        else -> null
    }
    val rawProt100 = nutriments.proteins_100g?.takeIf { it >= 0.0 }
    val rawCarbs100 = nutriments.carbohydrates_100g?.takeIf { it >= 0.0 }
    val rawFat100 = nutriments.fat_100g?.takeIf { it >= 0.0 }

    // Resolve Kcal (sanity check: liquid cannot have per-100ml > per-serving when serving > 100ml)
    val kcal100 = when {
        rawKcal100 != null && kcalServing != null -> {
            if (sq > 100.0 && isLiquid && rawKcal100 > kcalServing * 1.05) {
                debugLog("OFF", "Sanity fallback: per-100ml ($rawKcal100) > per-serving ($kcalServing) for liquid of $sq ml")
                kcalServing / scale
            } else {
                rawKcal100
            }
        }
        rawKcal100 != null -> rawKcal100
        kcalServing != null -> kcalServing / scale
        nutriments.energyKcal != null && nutriments.energyKcal > 0.0 -> {
            if (sq > 100.0 && isLiquid) nutriments.energyKcal / scale else nutriments.energyKcal
        }
        else -> 0.0
    }

    // Resolve Protein
    val prot100 = when {
        rawProt100 != null && protServing != null -> {
            if (sq > 100.0 && isLiquid && rawProt100 > protServing * 1.05) {
                debugLog("OFF", "Sanity fallback: per-100ml protein ($rawProt100) > per-serving ($protServing)")
                protServing / scale
            } else {
                rawProt100
            }
        }
        rawProt100 != null -> rawProt100
        protServing != null -> protServing / scale
        else -> 0.0
    }

    // Resolve Carbs
    val carbs100 = when {
        rawCarbs100 != null && carbsServing != null -> {
            if (sq > 100.0 && isLiquid && rawCarbs100 > carbsServing * 1.05) {
                carbsServing / scale
            } else {
                rawCarbs100
            }
        }
        rawCarbs100 != null -> rawCarbs100
        carbsServing != null -> carbsServing / scale
        else -> 0.0
    }

    // Resolve Fat
    val fat100 = when {
        rawFat100 != null && fatServing != null -> {
            if (sq > 100.0 && isLiquid && rawFat100 > fatServing * 1.05) {
                fatServing / scale
            } else {
                rawFat100
            }
        }
        rawFat100 != null -> rawFat100
        fatServing != null -> fatServing / scale
        else -> 0.0
    }

    return BaseNutrimentsPer100g(
        kcal = kcal100,
        protein = prot100,
        carbs = carbs100,
        fat = fat100
    )
}

fun scaleNutriments(base: BaseNutrimentsPer100g, portionGramsOrMl: Double): ScaledNutriments {
    val factor = portionGramsOrMl / 100.0
    return ScaledNutriments(
        kcal = base.kcal * factor,
        protein = base.protein * factor,
        carbs = base.carbs * factor,
        fat = base.fat * factor
    )
}

fun resolvePortionAmount(enteredAmount: Double, unit: String, servingQuantity: Double): Double {
    return if (unit.equals("servings", ignoreCase = true)) {
        enteredAmount * servingQuantity
    } else {
        enteredAmount
    }
}

fun formatAmount(value: Double): String {
    return if (value % 1.0 == 0.0) {
        value.toInt().toString()
    } else {
        String.format(java.util.Locale.US, "%.1f", value)
    }
}

fun derivePortionPresets(product: ProductResult): List<PortionPreset> {
    val unit = product.inferredUnit
    val list = mutableListOf<PortionPreset>()

    // 1. 50
    list.add(
        PortionPreset(
            id = "50",
            label = "50 $unit",
            amount = 50.0,
            unit = unit,
            portionLabel = "50 $unit"
        )
    )

    // 2. 100
    list.add(
        PortionPreset(
            id = "100",
            label = "100 $unit",
            amount = 100.0,
            unit = unit,
            portionLabel = "100 $unit"
        )
    )

    // 3. 250
    list.add(
        PortionPreset(
            id = "250",
            label = "250 $unit",
            amount = 250.0,
            unit = unit,
            portionLabel = "250 $unit"
        )
    )

    // 4. Sane household serving from serving_size (e.g. "2 slices (60g)")
    val parsed = parseServingSize(product.servingSize)
    if (parsed != null && parsed.amount > 0.0) {
        val raw = product.servingSize?.trim() ?: "${formatAmount(parsed.amount)} ${parsed.unit}"
        val alreadyCovered = list.any { kotlin.math.abs(it.amount - parsed.amount) < 0.5 }
        if (!alreadyCovered) {
            list.add(
                PortionPreset(
                    id = "household",
                    label = raw,
                    amount = parsed.amount,
                    unit = parsed.unit,
                    portionLabel = raw
                )
            )
        }
    }

    return list
}

private fun debugLog(tag: String, msg: String) {
    try {
        Log.d(tag, msg)
    } catch (_: Throwable) {
        println("[$tag] $msg")
    }
}

fun normaliseQuery(raw: String): String =
    raw.trim().replace(Regex("\\s+"), " ")

fun levenshteinDistance(s1: String, s2: String): Int {
    val m = s1.length
    val n = s2.length
    val dp = IntArray(n + 1) { it }
    for (i in 1..m) {
        var prev = dp[0]
        dp[0] = i
        for (j in 1..n) {
            val temp = dp[j]
            dp[j] = if (s1[i - 1] == s2[j - 1]) {
                prev
            } else {
                minOf(prev + 1, minOf(dp[j] + 1, dp[j - 1] + 1))
            }
            prev = temp
        }
    }
    return dp[n]
}

fun fuzzyScore(query: String, target: String): Double {
    val qClean = normaliseQuery(query).lowercase()
    val tClean = target.trim().lowercase()
    if (qClean.isEmpty() || tClean.isEmpty()) return 0.0

    val qTokens = qClean.split(Regex("\\s+")).filter { it.isNotBlank() }
    val stopWords = setOf("and", "the", "a", "of", "with", "in")
    val filteredQTokens = qTokens.filter { it !in stopWords }
    if (filteredQTokens.isEmpty()) return 0.0

    // An exact substring has to outrank anything the fuzzy path below can score.
    // That path reaches 1.286 for a single near-miss token (0.857 similarity plus
    // the 0.5 quality bonus), so the old 1.0/1.2 sat BELOW it: on 2026-12-17 a
    // search for "walkers" ranked "Chocolate With Johnnie Walker" and "Double
    // Moon Walker" above Walkers crisps, because "walker" scored as a typo of
    // "walkers" and the brand match did not.
    if (tClean.contains(qClean)) {
        return 1.5 + if (tClean.startsWith(qClean)) 0.2 else 0.0
    }

    val tTokens = tClean.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
    if (tTokens.isEmpty()) return 0.0

    var matchedTokensCount = 0
    var totalTokenScore = 0.0

    for (qTok in filteredQTokens) {
        var bestTokenScore = 0.0
        for (tTok in tTokens) {
            if (tTok == qTok) {
                bestTokenScore = maxOf(bestTokenScore, 1.0)
                continue
            }
            if (tTok.contains(qTok) && qTok.length >= 2) {
                bestTokenScore = maxOf(bestTokenScore, 0.85)
                continue
            }
            val maxD = when {
                qTok.length <= 3 -> 1
                qTok.length <= 6 -> 2
                else -> 3
            }
            if (kotlin.math.abs(qTok.length - tTok.length) <= maxD) {
                val d = levenshteinDistance(qTok, tTok)
                if (d <= maxD) {
                    val sim = 1.0 - (d.toDouble() / maxOf(qTok.length, tTok.length))
                    if (sim >= 0.65) {
                        bestTokenScore = maxOf(bestTokenScore, sim)
                    }
                }
            }
        }
        if (bestTokenScore >= 0.65) {
            matchedTokensCount++
            totalTokenScore += bestTokenScore
        }
    }

    if (matchedTokensCount == 0) return 0.0

    return (totalTokenScore / filteredQTokens.size.toDouble()) * (matchedTokensCount.toDouble() / filteredQTokens.size.toDouble()) +
            (0.5 * totalTokenScore / matchedTokensCount)
}

fun <T> filterFuzzy(
    items: List<T>,
    query: String,
    limit: Int = 8,
    nameSelector: (T) -> String?
): List<T> = filterFuzzy(items, query, limit, nameSelector, *emptyArray())

fun <T> filterFuzzy(
    items: List<T>,
    query: String,
    limit: Int = 8,
    nameSelector: (T) -> String?,
    vararg extraSelectors: (T) -> String?
): List<T> {
    val q = normaliseQuery(query)
    if (q.isBlank()) return emptyList()
    return items
        .mapNotNull { item ->
            val fields = listOfNotNull(nameSelector(item)) + extraSelectors.mapNotNull { it(item) }
            val score = fields.maxOfOrNull { fuzzyScore(q, it) } ?: 0.0
            if (score >= 0.6) item to score else null
        }
        .sortedByDescending { it.second }
        .take(limit)
        .map { it.first }
}

const val DEFAULT_RANK_LIMIT = 12
const val MIN_RELEVANCE = 0.6

fun productSearchText(p: ProductResult): String = listOfNotNull(
    p.productName?.takeIf { it.isNotBlank() },
    p.brands?.takeIf { it.isNotBlank() },
    p.categories?.takeIf { it.isNotBlank() },
).joinToString(" ")

/** Country tag the search index uses for the UK ("countries":"en:united-kingdom"). */
const val HOME_COUNTRY = "united-kingdom"
const val HOME_COUNTRY_BOOST = 0.2

/** True when the product carries the UK country tag. */
fun isUkProduct(p: ProductResult): Boolean =
    p.countries?.split(",")?.any { it.trim().equals(HOME_COUNTRY, ignoreCase = true) } == true

/**
 * Re-rank a loose page of OFF results by relevance to the WHOLE query.
 *
 * OFF's search service is Elasticsearch-shaped: a multi-word query is an OR match
 * ordered by word statistics, not by how well an item answers the question, and it
 * only partly honours operators (verified against the live API 2026-11-03:
 * brands:"Costa" AND tuna works, brands:"Costa" AND tuna melt returns 0, and a bare
 * "costa AND tuna" is ignored). So relevance has to be decided on the client: score
 * the full query against name + brand + categories as ONE string and let the good
 * answers float up.
 *
 * Joined, not per-field, is the point. filterFuzzy takes the max over separate
 * fields, which scores "Costa coffee" (name hit) level with "Tuna Melt Panini"
 * (name + brand hit). As one document the panini wins on token coverage:
 * "costa coffee tuna melt" scores it 1.06, against 0.75 for Costa coffee pods and
 * 0.69 for Costa Rican coffee beans.
 *
 * A UK product gets a small boost, applied AFTER the relevance floor so an
 * untagged or foreign product still shows when it is the better match.
 *
 * Verified live 2026-12-17: Search-a-licious has no soft boost -
 * `countries:"en:united-kingdom"^5` hard-filters (977 Oat Milk hits -> 112),
 * which would drop every untagged product. So the preference is applied here.
 */
fun rankProducts(
    query: String,
    items: List<ProductResult>,
    limit: Int = DEFAULT_RANK_LIMIT,
    minScore: Double = MIN_RELEVANCE,
    homeBoost: Double = HOME_COUNTRY_BOOST,
): List<ProductResult> = items
    .map { it to fuzzyScore(query, productSearchText(it)) }
    .filter { it.second >= minScore }
    .sortedWith(
        compareByDescending<Pair<ProductResult, Double>> {
            it.second + if (isUkProduct(it.first)) homeBoost else 0.0
        }.thenByDescending { it.second }
    )
    .take(limit)
    .map { it.first }

/**
 * Every word of a query that could plausibly be a brand name: four letters or more.
 *
 * Position means nothing. "costa tuna melt" and "tuna melt costa" ask the same
 * question, so the first word is not privileged - the caller tries each candidate
 * and lets the returned page say which one was the brand.
 */
fun brandCandidates(query: String): List<String> =
    normaliseQuery(query).split(" ").filter { it.length >= 4 }.distinct()

/**
 * Which words of [query] to ask about as brands, best guess first.
 *
 * Words the page already shows as a brand are dropped - there is nothing to add.
 * Words that name a food are tried last, and only when the plain search came back
 * empty: "chicken breast" found 100 products and should not spend a request asking
 * whether "chicken" is a brand, while "tuna melt costa" found none and needs every
 * word considered. Capped at [budget] so a long query cannot burn a request per word.
 */
fun brandAttempts(
    query: String,
    primaryPage: List<ProductResult>,
    foodWords: Set<String> = emptySet(),
    budget: Int = 3,
): List<String> {
    val words = brandCandidates(query).filter { !pageNamesBrand(primaryPage, it) }
    val eligible = if (primaryPage.isEmpty()) words
        else words.filter { it.lowercase() !in foodWords }
    return eligible.sortedBy { if (it.lowercase() in foodWords) 1 else 0 }.take(budget)
}

/**
 * The brands clause for one candidate word.
 *
 * Verified live 2026-12-17: the index stores brands as taxonomy tags with a language
 * prefix ("xx:walkers"), and `brands:"walkers"` matches NOTHING, while
 * `brands:*walkers*` does match. A wildcard also covers brands whose prefix is not
 * "xx", so this needs no prefix list.
 *
 * The index does NOT normalise the case of the tags: "*costa*" finds 1,035 products
 * and "*Costa*" 616, because both `xx:costa` and `xx:Costa` exist. Android keyboards
 * capitalise the first letter, so a query typed on a phone arrives as "Costa tuna
 * melt" and would only ever look at the smaller half. Both spellings, one clause.
 */
fun brandClause(token: String): String {
    val lower = token.lowercase()
    val capitalised = lower.replaceFirstChar { it.uppercase() }
    return if (capitalised == lower) "brands:*$lower*"
    else "(brands:*$lower* OR brands:*$capitalised*)"
}

/**
 * The Search-a-licious query for [query] with [token] read as the brand: the rest of
 * the query stays as ordinary terms, so the dish still has to match.
 */
fun brandScopedQuery(query: String, token: String): String {
    val rest = normaliseQuery(query).split(" ").filter { it != token }.joinToString(" ")
    val brand = brandClause(token)
    return if (rest.isBlank()) brand else "$brand AND $rest"
}

/** Letters and digits only, so "McDonald's" and "mcdonalds" compare equal. */
private fun brandSlug(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

/** The Search-a-licious autocomplete endpoint, asked about the `brands` taxonomy. */
const val BRAND_AUTOCOMPLETE_URL = "https://search.openfoodfacts.org/autocomplete"

/**
 * A brand tag that the taxonomy, not the products, knows the name of.
 *
 * Open Food Facts stores brands as canonical slugs: Marks & Spencer's products are
 * tagged `xx:marks-spencers` (and `xx:marks-spencer`, and `xx:Marks & Spencer`), so
 * `brands:*m&s*` matches NOTHING and a plain search for "m&s pesto" finds 3 documents
 * where the brand really has 48. The taxonomy's synonym list does know the name:
 * the autocomplete answers "m&s" -> `xx:marks-spencers` (verified live 2026-12-18).
 *
 * It is not dependable for every brand - "greggs", "mcdonalds", "tesco" and "pret"
 * all come back empty - so this is an extra attempt after the wildcard ones, never
 * a replacement for them.
 */
fun parseBrandAutocomplete(rawJson: String): List<String> =
    try {
        Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }
            .decodeFromString<BrandAutocompleteResponse>(rawJson)
            .options
            .map { it.id.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    } catch (_: Exception) {
        emptyList()
    }

/**
 * Words worth asking the brand taxonomy about: two letters or more, so an abbreviation
 * like "m&s" is eligible - it is refused by [brandCandidates], which wants four.
 * Food words go last: "pesto" is not a brand before "m&s" has been asked about.
 */
fun aliasCandidates(query: String, foodWords: Set<String> = emptySet(), budget: Int = 3): List<String> =
    normaliseQuery(query).lowercase().split(" ")
        .filter { it.length >= 2 }
        .distinct()
        .sortedBy { if (it in foodWords) 1 else 0 }
        .take(budget)

/** The clause for a canonical brand tag, quoted because the value carries a colon. */
fun brandIdClause(brandId: String): String = "brands:\"$brandId\""

/** The query for [query] with [token] replaced by the canonical brand tag [brandId]. */
fun brandIdScopedQuery(query: String, token: String, brandId: String): String {
    val rest = normaliseQuery(query).split(" ").filter { !it.equals(token, ignoreCase = true) }.joinToString(" ")
    val clause = brandIdClause(brandId)
    return if (rest.isBlank()) clause else "$clause AND $rest"
}

/** Does this page really carry the canonical brand the taxonomy named? */
fun pageNamesBrandId(items: List<ProductResult>, brandId: String): Boolean {
    val slug = brandSlug(brandId.substringAfter(':'))
    if (slug.isEmpty()) return false
    return items.any { brandSlug(it.brands ?: "").contains(slug) }
}

/** Does this page already contain the brand the query named? */
fun pageNamesBrand(items: List<ProductResult>, token: String): Boolean {
    val needle = brandSlug(token)
    if (needle.isEmpty()) return false
    return items.any { brandSlug(it.brands ?: "").contains(needle) }
}

fun reducedQueries(query: String): List<String> {
    val qClean = normaliseQuery(query)
    if (qClean.isBlank()) return emptyList()

    val rawTokens = qClean.split(Regex("\\s+")).filter { it.isNotBlank() }
    if (rawTokens.isEmpty()) return emptyList()

    val stopWords = setOf("and", "the", "a", "of", "with", "in")
    val contentTokens = rawTokens.filter { it.lowercase() !in stopWords }

    val queries = mutableListOf<String>()

    // 1. Raw query
    queries.add(qClean)

    // 2. Stop-word stripped query
    if (contentTokens.isNotEmpty()) {
        val stopStripped = contentTokens.joinToString(" ")
        if (!queries.contains(stopStripped)) {
            queries.add(stopStripped)
        }
    }

    // 3. Two longest tokens
    val tokensForLength = if (contentTokens.isNotEmpty()) contentTokens else rawTokens
    if (tokensForLength.size > 2) {
        val sortedByLen = tokensForLength.sortedByDescending { it.length }
        val topTwo = sortedByLen.take(2).toSet()
        val twoLongest = tokensForLength.filter { it in topTwo }.take(2).joinToString(" ")
        if (!queries.contains(twoLongest)) {
            queries.add(twoLongest)
        }
    }

    // 4. Single longest token
    if (tokensForLength.size > 1) {
        val longest = tokensForLength.maxByOrNull { it.length } ?: ""
        if (longest.isNotBlank() && !queries.contains(longest)) {
            queries.add(longest)
        }
    }

    return queries
}

/** The placeholder [ProductResult.brands] value the generic library carries. Not a brand. */
const val GENERIC_BRAND = "Generic"

@Serializable
data class ProductResult(
    val code: String = "",
    @SerialName("product_name")
    val productName: String? = null,
    val brands: String? = null,
    /**
     * Country tags from the Search-a-licious index as one string, prefixes stripped
     * ("united-kingdom, ireland"). Used only to prefer UK products in ranking: the
     * index has no working soft-boost syntax - `countries:"en:united-kingdom"^5`
     * hard-filters (977 hits -> 112), which would drop every untagged product.
     */
    val countries: String? = null,
    val quantity: String? = null,
    val nutriments: OffNutriments = OffNutriments(),
    @SerialName("serving_size")
    val servingSize: String? = null,
    @SerialName("serving_quantity")
    val servingQuantity: JsonElement? = null,
    @Serializable(with = FlexibleTextSerializer::class)
    @SerialName("categories")
    val categories: String? = null,
    @kotlinx.serialization.Transient
    val fallbackLevel: Int = 1,
) {
    val servingQuantityGrams: Double?
        get() {
            val prim = servingQuantity as? JsonPrimitive ?: return null
            prim.doubleOrNull?.let { return it }
            prim.content.toDoubleOrNull()?.let { return it }
            return parseServingSize(prim.content)?.amount
        }

    val servingQuantityOrFallback: Double
        get() {
            val parsed = servingQuantityGrams
            if (parsed != null && parsed > 0.0) {
                debugLog("OFF", "Serving size resolved from serving_quantity: $parsed")
                return parsed
            }
            val fromServingSize = parseServingSize(servingSize)?.amount
            if (fromServingSize != null && fromServingSize > 0.0) {
                debugLog("OFF", "Serving size resolved from serving_size: $fromServingSize")
                return fromServingSize
            }
            val fromQuantity = parseServingSize(quantity)?.amount
            if (fromQuantity != null && fromQuantity > 0.0) {
                debugLog("OFF", "Serving size resolved from quantity: $fromQuantity")
                return fromQuantity
            }
            debugLog("OFF", "Serving size resolved to fallback: 100.0")
            return 100.0
        }

    val inferredUnit: String
        get() = inferPortionUnit(productName, categories, servingSize, quantity)

    val basePer100g: BaseNutrimentsPer100g
        get() = computeBasePer100g(nutriments, servingQuantityOrFallback, isLiquid = inferredUnit == "ml")

    val kcalPerServing: Int
        get() {
            if (nutriments.energyKcal_serving != null && nutriments.energyKcal_serving > 0.0) {
                return kotlin.math.round(nutriments.energyKcal_serving).toInt()
            }
            if (nutriments.energy_serving != null && nutriments.energy_serving > 0.0) {
                return kotlin.math.round(nutriments.energy_serving / 4.184).toInt()
            }
            val scale = servingQuantityOrFallback / 100.0
            return kotlin.math.round(basePer100g.kcal * scale).toInt()
        }

    val proteinPerServing: Double
        get() {
            if (nutriments.proteins_serving != null) return nutriments.proteins_serving
            val scale = servingQuantityOrFallback / 100.0
            return basePer100g.protein * scale
        }

    val carbsPerServing: Double
        get() {
            if (nutriments.carbohydrates_serving != null) return nutriments.carbohydrates_serving
            val scale = servingQuantityOrFallback / 100.0
            return basePer100g.carbs * scale
        }

    val fatPerServing: Double
        get() {
            if (nutriments.fat_serving != null) return nutriments.fat_serving
            val scale = servingQuantityOrFallback / 100.0
            return basePer100g.fat * scale
        }

    /**
     * True for an entry from the bundled generic library rather than a branded product
     * or a chain menu item.
     *
     * The library carries [brands] = "Generic" - not a brand, a placeholder - which is
     * why every generic food logged used to be saved as "Chicken breast (Generic)".
     * Sam, 2026-12-17: the suffix is gone and a badge marks these rows instead.
     */
    val isGeneric: Boolean
        get() = brands.equals(GENERIC_BRAND, ignoreCase = true) || code.startsWith("generic_")

    val displayName: String
        get() = buildString {
            append(productName?.takeIf { it.isNotBlank() } ?: "Unknown Product")
            // The placeholder is not an identity and is never worth showing.
            brands?.takeIf { it.isNotBlank() && !isGeneric }?.let { append(" ($it)") }
        }

    val hasNutritionData: Boolean
        get() = kcalPerServing > 0 || proteinPerServing > 0.0 || carbsPerServing > 0.0 || fatPerServing > 0.0
}

class OffUnavailableException : Exception("Open Food Facts unavailable")

sealed interface OffSearchOutcome {
    data class Results(val items: List<ProductResult>) : OffSearchOutcome
    data object NoMatches : OffSearchOutcome
    data object Unavailable : OffSearchOutcome
}

@Serializable
data class SearchResponse(
    val count: Int = 0,
    val products: List<ProductResult> = emptyList(),
)

@Serializable
private data class SaResponse(
    val hits: List<SaHit> = emptyList(),
)

@Serializable
private data class SaHit(
    val code: String = "",
    @SerialName("product_name")
    val productName: String? = null,
    // Array in the new search index, string in the old API. See FlexibleTextSerializer.
    @Serializable(with = FlexibleTextSerializer::class)
    val brands: String? = null,
    @Serializable(with = FlexibleTextSerializer::class)
    val countries: String? = null,
    val quantity: String? = null,
    val nutriments: OffNutriments = OffNutriments(),
    @SerialName("serving_size")
    val servingSize: String? = null,
    @SerialName("serving_quantity")
    val servingQuantity: JsonElement? = null,
    @Serializable(with = FlexibleTextSerializer::class)
    val categories: String? = null,
) {
    fun toProductResult(): ProductResult = ProductResult(
        code = code,
        productName = productName,
        brands = brands,
        countries = countries,
        quantity = quantity,
        nutriments = nutriments,
        servingSize = servingSize,
        servingQuantity = servingQuantity,
        categories = categories,
    )
}

@Serializable
data class BrandAutocompleteResponse(
    val options: List<BrandAutocompleteOption> = emptyList(),
)

@Serializable
data class BrandAutocompleteOption(
    val id: String = "",
    val name: String = "",
    val text: String = "",
)

@Serializable
data class BarcodeResponse(
    val code: String = "",
    val product: ProductResult? = null,
    val status: Int = 0,
)


@Serializable
data class GenericFoodItem(
    val name: String,
    val unit: String,
    val kcal: Double,
    val protein: Double,
    val carbs: Double,
    val fat: Double,
    /**
     * Coarse food group ("cheese dairy", "vegetables", "meals").
     *
     * Load-bearing, not decoration: FoodHomeScreen passes ProductResult.categories
     * to filterFuzzy as a search selector, so this is what lets "cheese" return
     * feta, halloumi and brie instead of only items with "cheese" in the name.
     * Optional so a hand-added JSON entry without one still parses.
     */
    val category: String? = null,
)

object OpenFoodFactsClient {
    private var cachedGenericFoods: List<ProductResult>? = null

    val GENERIC_FOODS: List<ProductResult>
        get() = loadGenericFoods()

    fun parseGenericFoodsJson(jsonText: String): List<ProductResult> {
        return try {
            json.decodeFromString<List<GenericFoodItem>>(jsonText).map { item ->
                val codeSafe = "generic_" + item.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                ProductResult(
                    code = codeSafe,
                    productName = item.name,
                    brands = GENERIC_BRAND,
                    categories = item.category?.takeIf { it.isNotBlank() } ?: "generic",
                    servingSize = "100 ${item.unit}",
                    servingQuantity = JsonPrimitive(100.0),
                    nutriments = OffNutriments(
                        energyKcal_100g = item.kcal,
                        proteins_100g = item.protein,
                        carbohydrates_100g = item.carbs,
                        fat_100g = item.fat,
                    )
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun loadGenericFoods(context: Context? = null): List<ProductResult> {
        val existing = cachedGenericFoods
        if (existing != null) return existing

        val text: String? = if (context != null) {
            try {
                context.resources.openRawResource(R.raw.generic_foods).bufferedReader().use { it.readText() }
            } catch (_: Exception) {
                null
            }
        } else null

        val resolvedText = text ?: run {
            val file = File("src/main/res/raw/generic_foods.json")
            val altFile = File("app/src/main/res/raw/generic_foods.json")
            val target = if (file.exists()) file else altFile
            if (target.exists()) {
                try { target.readText() } catch (_: Exception) { null }
            } else {
                try {
                    OpenFoodFactsClient::class.java.classLoader?.getResourceAsStream("raw/generic_foods.json")?.bufferedReader()?.use { it.readText() }
                } catch (_: Exception) { null }
            }
        }

        val items = if (resolvedText != null) {
            parseGenericFoodsJson(resolvedText)
        } else {
            emptyList()
        }

        if (items.isNotEmpty()) {
            cachedGenericFoods = items
        }
        return items
    }
    private const val BASE_URL = "https://world.openfoodfacts.org"
    private const val SEARCH_URL = "https://search.openfoodfacts.org/search"

    /** Below this many hits, the plain search is thin enough to spend a taxonomy lookup. */
    private const val ALIAS_BRAND_TRIGGER = 5
    private const val FIELDS = "code,product_name,brands,quantity,nutriments,images_url,serving_size,serving_quantity,categories"
    // Search-a-licious calls the country list `countries`; the v2 product API calls
    // it `countries_tags`. Kept separate so the barcode lookup never asks for a
    // field it does not know.
    private const val SEARCH_FIELDS = "$FIELDS,countries"
    private const val USER_AGENT = "ScatterFit - Android - Version 1.0"

    // Ranking happens client-side (see rankProducts), so the page has to be big
    // enough to contain the right answer wherever OFF happened to bury it:
    // "costa coffee tuna melt" puts the Costa Tuna Melt Panini at index 63.
    // Cost is ~26-42 KB of JSON per uncached query.
    private const val SEARCH_PAGE_SIZE = 100

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val queryCache = mutableMapOf<String, List<ProductResult>>()
    private val barcodeCache = mutableMapOf<String, ProductResult?>()

    fun parseSearchJson(rawJson: String): List<ProductResult>? {
        return try {
            json.decodeFromString<SearchResponse>(rawJson).products
        } catch (_: Exception) {
            null
        }
    }

    fun parseSaSearchJson(rawJson: String): List<ProductResult>? {
        return try {
            json.decodeFromString<SaResponse>(rawJson).hits.map { it.toProductResult() }
        } catch (_: Exception) {
            null
        }
    }

    fun parseBarcodeJson(rawJson: String): ProductResult? {
        return try {
            json.decodeFromString<BarcodeResponse>(rawJson).product
        } catch (_: Exception) {
            null
        }
    }

    private fun cacheKey(source: String, q: String) = "$source:${q.lowercase()}"

    /**
     * Words that name a food rather than a brand, read from the bundled generic
     * library: "chicken", "crisps", "milk". Lets a search spend its brand queries
     * on "costa" before it spends one on "chicken".
     */
    private val foodWords: Set<String> by lazy {
        GENERIC_FOODS.flatMap { food ->
            food.productName?.lowercase()?.split(Regex("[^a-z0-9]+")) ?: emptyList()
        }.filter { it.length >= 4 }.toSet()
    }

    /**
     * The first brand-scoped page whose own brands confirm the word it was scoped on,
     * or empty when no word of the query turns out to be a brand.
     *
     * Any word may be the brand; [brandAttempts] decides the order and the budget. A
     * page is only accepted when its products really are that brand, so a wrong guess
     * costs a request and nothing else.
     */
    private fun brandPageFor(q: String, primaryPage: List<ProductResult>): List<ProductResult> {
        for (token in brandAttempts(q, primaryPage, foodWords)) {
            val page = fetchSearchPage(brandScopedQuery(q, token)) ?: continue
            if (pageNamesBrand(page, token)) return page
        }
        // The wildcards have been tried. A thin page is the only time the taxonomy
        // lookup is worth its request: "m&s pesto" finds 3 documents, and the brand
        // tag is not the word that was typed.
        if (primaryPage.size >= ALIAS_BRAND_TRIGGER) return emptyList()
        for (token in aliasCandidates(q, foodWords)) {
            for (brandId in brandAutocompleteIds(token)) {
                val page = fetchSearchPage(brandIdScopedQuery(q, token, brandId)) ?: continue
                if (pageNamesBrandId(page, brandId)) return page
            }
        }
        return emptyList()
    }

    /** The brand tags the taxonomy knows for what was typed ("m&s" -> xx:marks-spencers). */
    private fun brandAutocompleteIds(token: String): List<String> {
        val url = "$BRAND_AUTOCOMPLETE_URL?taxonomy_names=brands&q=${URLEncoder.encode(token, "UTF-8")}&size=3"
        val text = try { executeGet(url) } catch (_: OffUnavailableException) { null } ?: return emptyList()
        return parseBrandAutocomplete(text).take(2)
    }

    private fun fetchSearchPage(query: String): List<ProductResult>? {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val urlStr = "$SEARCH_URL?q=$encoded&page_size=$SEARCH_PAGE_SIZE&fields=$SEARCH_FIELDS"
        val responseText = executeGet(urlStr) ?: return null
        return parseSaSearchJson(responseText)
    }

    suspend fun searchPrimary(query: String): List<ProductResult> = withContext(Dispatchers.IO) {
        val q = normaliseQuery(query)
        if (q.isBlank()) return@withContext emptyList()
        val key = cacheKey("sa", q)
        val cached = queryCache[key]
        if (cached != null) return@withContext cached

        val primaryPage = fetchSearchPage(q) ?: return@withContext emptyList()
        val brandPage = brandPageFor(q, primaryPage)
        val results = (primaryPage + brandPage).distinctBy { it.code }
        val filtered = results.filter { !it.productName.isNullOrBlank() && it.hasNutritionData }
        val ranked = rankProducts(q, filtered)
        // Only successful pages are cached. Caching an empty list made one transient
        // failure permanent for the rest of the session: searchPrimary would return
        // the cached [] forever, so the fallback ran on every keystroke after it.
        if (ranked.isNotEmpty()) queryCache[key] = ranked
        ranked
    }

    suspend fun searchLegacy(query: String): List<ProductResult> = withContext(Dispatchers.IO) {
        val q = normaliseQuery(query)
        if (q.isBlank()) return@withContext emptyList()
        val key = cacheKey("legacy", q)
        val cached = queryCache[key]
        if (cached != null) return@withContext cached

        val encoded = URLEncoder.encode(q, "UTF-8")
        val urlStr = "$BASE_URL/cgi/search.pl?search_terms=$encoded&search_simple=1&action=process&json=1&page_size=20&fields=$FIELDS"
        val responseText = executeGet(urlStr) ?: return@withContext emptyList()
        val results = parseSearchJson(responseText) ?: emptyList()
        val filtered = results.filter { !it.productName.isNullOrBlank() && it.hasNutritionData }
        val ranked = rankProducts(q, filtered)
        if (ranked.isNotEmpty()) queryCache[key] = ranked
        ranked
    }

    suspend fun search(query: String): List<ProductResult> {
        val q = normaliseQuery(query)
        if (q.isBlank()) return emptyList()
        val cachedSa = queryCache[cacheKey("sa", q)]
        if (cachedSa != null && cachedSa.isNotEmpty()) return cachedSa

        val primaryResults = searchPrimary(q)
        if (primaryResults.isNotEmpty()) {
            return primaryResults
        }
        return searchLegacy(q)
    }

    suspend fun searchWithFallback(query: String): OffSearchOutcome = withContext(Dispatchers.IO) {
        val queries = reducedQueries(query)
        if (queries.isEmpty()) return@withContext OffSearchOutcome.NoMatches

        var anyUnavailable = false

        for ((index, q) in queries.withIndex()) {
            val level = index + 1
            val results = try {
                search(q)
            } catch (_: OffUnavailableException) {
                anyUnavailable = true
                null
            }

            if (results != null && results.isNotEmpty()) {
                return@withContext OffSearchOutcome.Results(results.map { it.copy(fallbackLevel = level) })
            }
        }

        if (anyUnavailable) {
            OffSearchOutcome.Unavailable
        } else {
            OffSearchOutcome.NoMatches
        }
    }

    suspend fun lookupBarcode(barcode: String): ProductResult? = withContext(Dispatchers.IO) {
        val b = barcode.trim()
        if (b.isBlank()) return@withContext null
        if (barcodeCache.containsKey(b)) return@withContext barcodeCache[b]

        val urlStr = "$BASE_URL/api/v2/product/$b.json?fields=$FIELDS"
        val responseText = try {
            executeGet(urlStr)
        } catch (_: OffUnavailableException) {
            null
        } ?: return@withContext null
        val result = parseBarcodeJson(responseText)
        barcodeCache[b] = result
        result
    }

    private fun executeGet(urlStr: String): String? {
        val conn: HttpURLConnection
        try {
            val url = URL(urlStr)
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
        } catch (_: java.io.IOException) {
            throw OffUnavailableException()
        } catch (_: Exception) {
            return null
        }

        val code: Int
        try {
            code = conn.responseCode
        } catch (_: java.io.IOException) {
            throw OffUnavailableException()
        } catch (_: Exception) {
            return null
        }

        if (code == 503 || code == 429) {
            throw OffUnavailableException()
        }

        if (code in 200..299) {
            return try {
                BufferedReader(InputStreamReader(conn.inputStream, "UTF-8")).use { reader ->
                    reader.readText()
                }
            } catch (_: java.io.IOException) {
                throw OffUnavailableException()
            } catch (_: Exception) {
                null
            }
        } else {
            return null
        }
    }

    fun clearCache() {
        queryCache.clear()
        barcodeCache.clear()
    }
}
