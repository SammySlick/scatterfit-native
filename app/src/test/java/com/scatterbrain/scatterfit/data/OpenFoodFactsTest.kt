package com.scatterbrain.scatterfit.data

import com.scatterbrain.scatterfit.ui.toProductResult
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenFoodFactsTest {

    private val cannedSearchJson = """
    {
      "count": 2,
      "products": [
        {
          "code": "5000128000001",
          "product_name": "Crunchy Peanut Butter",
          "brands": "Whole Earth",
          "quantity": "454g",
          "serving_size": "30g",
          "serving_quantity": 30.0,
          "nutriments": {
            "energy_100g": 2500.0,
            "energy-kcal_100g": 600.0,
            "energy-kcal_serving": 180.0,
            "proteins_100g": 26.0,
            "proteins_serving": 8.0,
            "carbohydrates_100g": 12.0,
            "carbohydrates_serving": 3.6,
            "fat_100g": 50.0,
            "fat_serving": 15.0
          }
        },
        {
          "code": "5000128000002",
          "product_name": "Greek Style Yogurt",
          "brands": "Yeo Valley",
          "serving_quantity": "150",
          "nutriments": {
            "energy_100g": 418.4,
            "proteins_100g": 10.0,
            "carbohydrates_100g": 4.0,
            "fat_100g": 5.0
          }
        }
      ]
    }
    """.trimIndent()

    private val cannedBarcodeJson = """
    {
      "code": "5000128000001",
      "status": 1,
      "status_verbose": "product found",
      "product": {
        "code": "5000128000001",
        "product_name": "Crunchy Peanut Butter",
        "brands": "Whole Earth",
        "serving_size": "30g",
        "serving_quantity": 30.0,
        "nutriments": {
          "energy-kcal_serving": 180.0,
          "proteins_serving": 8.0
        }
      }
    }
    """.trimIndent()

    @Test
    fun `parseSearchJson parses canned JSON into ProductResult list`() {
        val products = OpenFoodFactsClient.parseSearchJson(cannedSearchJson)
        assertNotNull(products)
        assertEquals(2, products!!.size)

        val p1 = products[0]
        assertEquals("5000128000001", p1.code)
        assertEquals("Crunchy Peanut Butter", p1.productName)
        assertEquals("Whole Earth", p1.brands)
        assertEquals("Crunchy Peanut Butter (Whole Earth)", p1.displayName)
        assertEquals(30.0, p1.servingQuantityGrams!!, 0.001)

        val p2 = products[1]
        assertEquals("Greek Style Yogurt", p2.productName)
        assertEquals(150.0, p2.servingQuantityGrams!!, 0.001)
    }

    @Test
    fun `parseBarcodeJson parses canned barcode response into ProductResult`() {
        val product = OpenFoodFactsClient.parseBarcodeJson(cannedBarcodeJson)
        assertNotNull(product)
        assertEquals("5000128000001", product!!.code)
        assertEquals("Crunchy Peanut Butter", product.productName)
        assertEquals(180, product.kcalPerServing)
        assertEquals(8.0, product.proteinPerServing, 0.001)
    }

    @Test
    fun `serving values preferred over 100g calculation when both exist`() {
        val product = ProductResult(
            code = "p1",
            productName = "Protein Bar",
            servingQuantity = JsonPrimitive(50.0),
            nutriments = OffNutriments(
                // 100g values: 400 kcal, 30g protein -> for 50g would be 200 kcal, 15g protein
                energyKcal_100g = 400.0,
                proteins_100g = 30.0,
                // Direct serving values: 220 kcal, 18g protein
                energyKcal_serving = 220.0,
                proteins_serving = 18.0
            )
        )

        // Serving values MUST win per anti-garbage rule
        assertEquals(220, product.kcalPerServing)
        assertEquals(18.0, product.proteinPerServing, 0.001)
    }

    @Test
    fun `kcal conversion scales 100g values when serving fields absent`() {
        val product = ProductResult(
            code = "p2",
            productName = "Oats",
            servingQuantity = JsonPrimitive(40.0), // 40g serving
            nutriments = OffNutriments(
                energyKcal_100g = 370.0,
                proteins_100g = 12.0,
                carbohydrates_100g = 60.0,
                fat_100g = 8.0
            )
        )

        // 370 * 0.4 = 148 kcal
        assertEquals(148, product.kcalPerServing)
        // 12 * 0.4 = 4.8g protein
        assertEquals(4.8, product.proteinPerServing, 0.001)
        // 60 * 0.4 = 24.0g carbs
        assertEquals(24.0, product.carbsPerServing, 0.001)
        // 8 * 0.4 = 3.2g fat
        assertEquals(3.2, product.fatPerServing, 0.001)
    }

    @Test
    fun `kcal conversion converts EU energy in kJ to kcal when energyKcal absent`() {
        val product = ProductResult(
            code = "p3",
            productName = "Energy Gel",
            servingQuantity = JsonPrimitive(100.0),
            nutriments = OffNutriments(
                energy_100g = 836.8 // 836.8 kJ / 4.184 = 200.0 kcal
            )
        )

        assertEquals(200, product.kcalPerServing)
    }

    @Test
    fun `malformed JSON returns null without crashing`() {
        assertNull(OpenFoodFactsClient.parseSearchJson("{ malformed [ json }"))
        assertNull(OpenFoodFactsClient.parseBarcodeJson("invalid string"))
        assertNull(OpenFoodFactsClient.parseSearchJson(""))
    }

    @Test
    fun `portion parsing from serving_size strings extracts first number and unit`() {
        val p1 = parseServingSize("250g")
        assertNotNull(p1)
        assertEquals(250.0, p1!!.amount, 0.001)
        assertEquals("g", p1.unit)

        val p2 = parseServingSize("500 ml")
        assertNotNull(p2)
        assertEquals(500.0, p2!!.amount, 0.001)
        assertEquals("ml", p2.unit)

        val p3 = parseServingSize("2 slices (60g)")
        assertNotNull(p3)
        assertEquals(60.0, p3!!.amount, 0.001)
        assertEquals("g", p3.unit)

        // Additional edge cases
        val p4 = parseServingSize("1.5 l")
        assertNotNull(p4)
        assertEquals(1500.0, p4!!.amount, 0.001)
        assertEquals("ml", p4.unit)

        val p5 = parseServingSize("33 cl")
        assertNotNull(p5)
        assertEquals(330.0, p5!!.amount, 0.001)
        assertEquals("ml", p5.unit)

        assertNull(parseServingSize(null))
        assertNull(parseServingSize(""))
    }

    @Test
    fun `liquid inference identifies drinks and beverages as ml and solid foods as g`() {
        assertEquals("ml", inferPortionUnit("Vieve Protein Water"))
        assertEquals("ml", inferPortionUnit("Fresh Orange Juice"))
        assertEquals("ml", inferPortionUnit("Semi-Skimmed Milk"))
        assertEquals("ml", inferPortionUnit("Sparkling Energy Drink"))
        assertEquals("ml", inferPortionUnit("Iced Green Tea"))
        assertEquals("ml", inferPortionUnit("Cold Brew Coffee"))
        assertEquals("ml", inferPortionUnit("Berry Smoothie"))
        assertEquals("ml", inferPortionUnit("Protein Shake"))
        assertEquals("ml", inferPortionUnit("Cola Zero"))
        assertEquals("ml", inferPortionUnit("Craft Beer"))
        assertEquals("ml", inferPortionUnit("Red Wine"))
        assertEquals("ml", inferPortionUnit("Apple Cider"))
        assertEquals("ml", inferPortionUnit(name = "Plant Drink", category = "beverages"))
        assertEquals("ml", inferPortionUnit(name = "Unknown Liquid", category = "Fruit juices"))

        assertEquals("g", inferPortionUnit("Peanut Butter"))
        assertEquals("g", inferPortionUnit("Protein Bar"))
        assertEquals("g", inferPortionUnit("Rolled Oats"))
        assertEquals("g", inferPortionUnit("Chicken Breast"))
        assertEquals("g", inferPortionUnit(name = "Greek Yogurt", category = "dairy"))
    }

    @Test
    fun `scaling maths computes per100g times portion divided by 100 for all macros and handles servings and half preset`() {
        val base = BaseNutrimentsPer100g(
            kcal = 400.0,
            protein = 25.0,
            carbs = 40.0,
            fat = 15.0
        )

        // 1. per100g * portion / 100
        val scaled200 = scaleNutriments(base, 200.0)
        assertEquals(800.0, scaled200.kcal, 0.001)
        assertEquals(50.0, scaled200.protein, 0.001)
        assertEquals(80.0, scaled200.carbs, 0.001)
        assertEquals(30.0, scaled200.fat, 0.001)

        val scaled50 = scaleNutriments(base, 50.0)
        assertEquals(200.0, scaled50.kcal, 0.001)
        assertEquals(12.5, scaled50.protein, 0.001)
        assertEquals(20.0, scaled50.carbs, 0.001)
        assertEquals(7.5, scaled50.fat, 0.001)

        // 2. "servings" unit multiplies servingQuantity: "1.5 servings" of a 500ml bottle = 750ml
        val servingQty = 500.0
        val resolvedPortion = resolvePortionAmount(1.5, "servings", servingQty)
        assertEquals(750.0, resolvedPortion, 0.001)
        val scaledServings = scaleNutriments(base, resolvedPortion)
        assertEquals(3000.0, scaledServings.kcal, 0.001) // 400 * 7.5
        assertEquals(187.5, scaledServings.protein, 0.001)

        // 3. Half preset = 0.5x
        val halfAmount = servingQty / 2.0
        assertEquals(250.0, halfAmount, 0.001)
        val halfResolved = resolvePortionAmount(halfAmount, "ml", servingQty)
        assertEquals(250.0, halfResolved, 0.001)
        val scaledHalf = scaleNutriments(base, halfResolved)
        assertEquals(1000.0, scaledHalf.kcal, 0.001) // 400 * 2.5
    }

    @Test
    fun `LoggedMeal round-trip preserves portionGrams and portionLabel`() {
        val meal = com.scatterbrain.scatterfit.ui.LoggedMeal(
            id = "test-123",
            name = "Vieve Protein Water",
            kcal = 17.0,
            protein = 20.0,
            carbs = 0.0,
            fat = 0.0,
            mealType = "lunch",
            portionGrams = 500.0,
            portionLabel = "500 ml"
        )

        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val encoded = json.encodeToString(com.scatterbrain.scatterfit.ui.LoggedMeal.serializer(), meal)
        val decoded = json.decodeFromString<com.scatterbrain.scatterfit.ui.LoggedMeal>(encoded)

        assertEquals("test-123", decoded.id)
        assertEquals("Vieve Protein Water", decoded.name)
        assertEquals(17.0, decoded.kcal, 0.001)
        assertEquals(500.0, decoded.portionGrams!!, 0.001)
        assertEquals("500 ml", decoded.portionLabel)
    }

    @Test
    fun `legacy LoggedMeal without portion fields decodes with null portion fields`() {
        val legacyJson = """
            {
              "id": "legacy-1",
              "name": "Classic Oats",
              "kcal": 300.0,
              "protein": 10.0
            }
        """.trimIndent()
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val decoded = json.decodeFromString<com.scatterbrain.scatterfit.ui.LoggedMeal>(legacyJson)

        assertEquals("legacy-1", decoded.id)
        assertEquals("Classic Oats", decoded.name)
        assertNull(decoded.portionGrams)
        assertNull(decoded.portionLabel)
    }

    @Test
    fun `derivePortionPresets includes 50, 100, 250, and sane household serving`() {
        val bread = ProductResult(
            code = "bread1",
            productName = "Wholemeal Bread",
            servingSize = "2 slices (60g)",
            servingQuantity = JsonPrimitive(400.0)
        )
        val presets = derivePortionPresets(bread)
        assertEquals(4, presets.size)
        assertEquals("50 g", presets[0].label)
        assertEquals(50.0, presets[0].amount, 0.001)
        assertEquals("100 g", presets[1].label)
        assertEquals(100.0, presets[1].amount, 0.001)
        assertEquals("250 g", presets[2].label)
        assertEquals(250.0, presets[2].amount, 0.001)
        assertEquals("2 slices (60g)", presets[3].label)
        assertEquals(60.0, presets[3].amount, 0.001)
    }

    @Test
    fun `a generic food is never named with its placeholder brand`() {
        // "Generic" is where the entry came from, not who made it. displayName used
        // to append it, so every logged generic food was saved as
        // "Chicken breast (Generic)" (Sam, 2026-12-17). The screen shows a badge
        // instead; the name is the food.
        val chicken = OpenFoodFactsClient.loadGenericFoods().first { it.productName == "Chicken breast" }
        assertTrue(chicken.isGeneric)
        assertEquals("Chicken breast", chicken.displayName)

        val branded = ProductResult(code = "5000159407236", productName = "Crunchy Peanut Butter", brands = "Whole Earth")
        assertFalse(branded.isGeneric)
        assertEquals("Crunchy Peanut Butter (Whole Earth)", branded.displayName)
    }

    @Test
    fun `generic foods library validates spot checks and search queries`() {
        val list = OpenFoodFactsClient.loadGenericFoods()
        // A floor, not an equality: this is a growing library and pinning the exact
        // size turned every addition into a test edit (Sam, 2026-11-29: "need to start
        // expanding the generic foods list"). The floor is the previous size, so the
        // expansion itself is guarded while further additions are unblocked.
        assertTrue("Generic foods library must hold at least 120 items (was ${list.size})", list.size >= 120)

        // All entries have brand "Generic"
        assertTrue(list.all { it.brands == "Generic" })

        // Search hits:
        val chickenHits = list.filter { it.productName?.lowercase()?.contains("chicken") == true }
        assertTrue("chicken hits >= 3 (was ${chickenHits.size})", chickenHits.size >= 3)

        val milkHits = list.filter { it.productName?.lowercase()?.contains("milk") == true }
        assertTrue("milk hits >= 5 (was ${milkHits.size})", milkHits.size >= 5)

        val riceHits = list.filter { it.productName?.lowercase()?.contains("rice") == true }
        assertTrue("rice hits >= 3 (was ${riceHits.size})", riceHits.size >= 3)

        val breadHits = list.filter { it.productName?.lowercase()?.contains("bread") == true }
        assertTrue("bread hits >= 3 (was ${breadHits.size})", breadHits.size >= 3)

        // Spot-check values:
        // 1. Chicken breast == 106 kcal / 23.1 P
        val chickenBreast = list.first { it.productName.equals("Chicken breast", ignoreCase = true) }
        assertEquals(106.0, chickenBreast.basePer100g.kcal, 0.001)
        assertEquals(23.1, chickenBreast.basePer100g.protein, 0.001)
        assertEquals("g", chickenBreast.inferredUnit)

        // 2. Olive oil == 824 kcal
        val oliveOil = list.first { it.productName.equals("Olive oil", ignoreCase = true) }
        assertEquals(824.0, oliveOil.basePer100g.kcal, 0.001)
        assertEquals("ml", oliveOil.inferredUnit)

        // 3. Semi-skimmed milk == 47 / 3.6
        val milk = list.first { it.productName.equals("Semi-skimmed milk", ignoreCase = true) }
        assertEquals(47.0, milk.basePer100g.kcal, 0.001)
        assertEquals(3.6, milk.basePer100g.protein, 0.001)
        assertEquals("ml", milk.inferredUnit)

        // 4. Whey protein powder == 380 / 80.0
        val whey = list.first { it.productName.equals("Whey protein powder", ignoreCase = true) }
        assertEquals(380.0, whey.basePer100g.kcal, 0.001)
        assertEquals(80.0, whey.basePer100g.protein, 0.001)
        assertEquals("g", whey.inferredUnit)

        // Macro scaling maths on generic food item identical to OFF path (e.g. 200g of chicken breast -> 212 kcal, 46.2 P)
        val scaledChicken = scaleNutriments(chickenBreast.basePer100g, 200.0)
        assertEquals(212.0, scaledChicken.kcal, 0.001)
        assertEquals(46.2, scaledChicken.protein, 0.001)
    }

    @Test
    fun `sour cream is in the library with full-fat values`() {
        // The concrete gap that started the expansion (Sam, 2026-11-29).
        val list = OpenFoodFactsClient.loadGenericFoods()
        val sour = list.first { it.productName.equals("Sour cream", ignoreCase = true) }
        assertEquals(198.0, sour.basePer100g.kcal, 0.001)
        assertEquals(2.4, sour.basePer100g.protein, 0.001)
        assertEquals(4.6, sour.basePer100g.carbs, 0.001)
        assertEquals(19.4, sour.basePer100g.fat, 0.001)
        // 100 g of full-fat sour cream is a tablespoon or two, not a bowl - the unit
        // has to stay grams so the portion field reads naturally.
        assertEquals("g", sour.inferredUnit)
    }

    @Test
    fun `category makes a food group searchable by name it does not contain`() {
        // Before categories, every generic item carried "generic", so searching
        // "cheese" only matched items with "cheese" in the NAME - feta, halloumi and
        // brie were invisible.
        val list = OpenFoodFactsClient.loadGenericFoods()
        val hits = filterFuzzy(list, "cheese", 20, { it.productName }, { it.brands }, { it.categories })
        val names = hits.mapNotNull { it.productName }
        assertTrue("cheese search must find Halloumi (got $names)", names.any { it == "Halloumi" })
        assertTrue("cheese search must find Feta (got $names)", names.any { it == "Feta" })
        assertTrue("cheese search must still find Cheddar cheese", names.any { it == "Cheddar cheese" })
    }

    @Test
    fun `every generic food's stated calories agree with its macros`() {
        // Atwater guard: a typo in a macro or a kcal figure shows up as energy that
        // cannot be accounted for by the macros beside it. Tolerance allows for fibre
        // (2 kcal/g rather than 4) and organic acids, which is why dried fruit, citrus
        // and vinegar sit outside a naive 4P+4C+9F.
        val explainedByFibreOrAcid = setOf(
            "Honey", "Tempeh", "Sun-dried tomatoes", "Lemon", "Lime", "Raisins",
            "Dates", "Dried apricots", "Prunes", "Balsamic vinegar", "Marmite",
        )
        val unexplained = mutableListOf<String>()
        for (p in OpenFoodFactsClient.loadGenericFoods()) {
            val n = p.basePer100g
            val gross = 4 * n.protein + 4 * n.carbs + 9 * n.fat
            val diff = kotlin.math.abs(gross - n.kcal)
            if (diff > maxOf(15.0, 0.08 * n.kcal) && p.productName !in explainedByFibreOrAcid) {
                unexplained += "${p.productName}: ${n.kcal} kcal vs ${"%.1f".format(gross)} gross from macros"
            }
        }
        assertTrue("Generic foods whose kcal cannot be accounted for by their macros:\n" + unexplained.joinToString("\n"), unexplained.isEmpty())
    }

    @Test
    fun `fuzzy search matches typos and case variants and rejects noise`() {
        val list = OpenFoodFactsClient.loadGenericFoods()

        // 1. "cicken" hits chicken breast
        val cickenHits = filterFuzzy(list, "cicken") { it.productName }
        assertTrue("cicken should hit at least one item", cickenHits.isNotEmpty())
        assertTrue("cicken should hit chicken breast", cickenHits.any { it.productName.equals("Chicken breast", ignoreCase = true) })

        // 2. "miLk" hits milks
        val milkHits = filterFuzzy(list, "miLk") { it.productName }
        assertTrue("miLk should hit multiple milks", milkHits.size >= 5)
        assertTrue("miLk should hit Semi-skimmed milk", milkHits.any { it.productName.equals("Semi-skimmed milk", ignoreCase = true) })

        // 3. "cheese toasty" hits cheese
        val cheeseHits = filterFuzzy(list, "cheese toasty") { it.productName }
        assertTrue("cheese toasty should hit cheese items", cheeseHits.isNotEmpty())
        assertTrue("cheese toasty should hit Cheddar cheese", cheeseHits.any { it.productName.equals("Cheddar cheese", ignoreCase = true) })

        // 4. Random noise returns empty list (noise stays out)
        val noiseHits = filterFuzzy(list, "xyzqwe123456789") { it.productName }
        assertTrue("Random noise should return no hits", noiseHits.isEmpty())

        // 5. Capped at top 8 results
        val broadHits = filterFuzzy(list, "e", limit = 8) { it.productName }
        assertTrue("Broad hits capped at 8", broadHits.size <= 8)
    }

    @Test
    fun `stop-word set dropped from query tokens and all tokens dropped returns zero`() {
        // Query of only stop words returns 0.0
        assertEquals(0.0, fuzzyScore("and", "Chicken and rice"), 0.001)
        assertEquals(0.0, fuzzyScore("the", "The big cheese"), 0.001)
        assertEquals(0.0, fuzzyScore("in with of a", "Bowl with a salad"), 0.001)

        // Query with stop words drops stop words and matches content tokens
        val score = fuzzyScore("chicken and rice", "Chicken Rice Bowl")
        assertTrue("Query with stop words should match content tokens", score >= 0.6)
    }

    @Test
    fun `tokenised AND matches synthetic data`() {
        val syntheticFoods = listOf(
            ProductResult(code = "1", productName = "Cheese and Pickle Sandwich"),
            ProductResult(code = "2", productName = "Ham Sandwich"),
            ProductResult(code = "3", productName = "Cheddar Cheese Block")
        )
        val hits = filterFuzzy(syntheticFoods, "cheese sandwich", limit = 5, { it.productName })
        assertTrue("Tokenised AND matches item containing both tokens", hits.any { it.code == "1" })
    }

    @Test
    fun `multi-field match across productName brands and categories`() {
        val items = listOf(
            ProductResult(code = "1", productName = "Carb Killa", brands = "Grenade", categories = "High Protein Bars"),
            ProductResult(code = "2", productName = "Oat Bar", brands = "Flapjack Co", categories = "Cereal Bars")
        )

        // Match brand
        val brandHits = filterFuzzy(items, "grenade", limit = 5, { it.productName }, { it.brands }, { it.categories })
        assertEquals(1, brandHits.size)
        assertEquals("1", brandHits.first().code)

        // Match category
        val categoryHits = filterFuzzy(items, "cereal", limit = 5, { it.productName }, { it.brands }, { it.categories })
        assertEquals(1, categoryHits.size)
        assertEquals("2", categoryHits.first().code)
    }

    @Test
    fun `reducedQueries produces fallback ladder for multi-token queries`() {
        val ladder = reducedQueries("posh cheddar and pickle")
        assertEquals(4, ladder.size)
        // 1. Raw
        assertEquals("posh cheddar and pickle", ladder[0])
        // 2. Stop-word stripped
        assertEquals("posh cheddar pickle", ladder[1])
        // 3. Two longest tokens in relative order
        assertEquals("cheddar pickle", ladder[2])
        // 4. Longest token
        assertEquals("cheddar", ladder[3])
    }

    @Test
    fun `reducedQueries handles single token and stop words gracefully`() {
        val single = reducedQueries("cheddar")
        assertEquals(listOf("cheddar"), single)

        val twoTokens = reducedQueries("cheddar cheese")
        assertEquals(listOf("cheddar cheese", "cheddar"), twoTokens)
    }

    @Test
    fun `logged meal name search finds stored meal by name token with synthetic presets`() {
        val meals = listOf(
            com.scatterbrain.scatterfit.ui.LoggedMeal(
                name = "Posh Cheddar & Pickle Sandwich (Pret A Manger)",
                displayName = "Posh Cheddar & Pickle Sandwich",
                note = "bought for lunch",
                kcal = 550.0,
                protein = 18.0
            ),
            com.scatterbrain.scatterfit.ui.LoggedMeal(
                name = "Oatmeal with Blueberries",
                displayName = "Oatmeal",
                note = "breakfast bowl",
                kcal = 300.0,
                protein = 12.0
            )
        )
        val presets = com.scatterbrain.scatterfit.ui.deriveMealPresets(meals)

        // 2026-12-18: the brand is its own field now, out of the name.
        assertEquals("Posh Cheddar & Pickle Sandwich", presets.first().name)
        assertEquals("Pret A Manger", presets.first().brand)

        // 1. Search by token in displayName ("pickle")
        val pickleHits = filterFuzzy(presets, "pickle", limit = 5, { it.name }, { it.displayName }, { it.note })
        assertEquals(1, pickleHits.size)
        assertEquals("Posh Cheddar & Pickle Sandwich", pickleHits.first().name)

        // 2. Search by token in note ("lunch")
        val lunchHits = filterFuzzy(presets, "lunch", limit = 5, { it.name }, { it.displayName }, { it.note })
        assertEquals(1, lunchHits.size)
        assertEquals("Posh Cheddar & Pickle Sandwich", lunchHits.first().name)

        // 3. Search by the brand ("pret") - it is its own selector now, as in the
        // search screen, because the name no longer carries it.
        val pretHits = filterFuzzy(presets, "pret", limit = 5, { it.name }, { it.brand }, { it.displayName }, { it.note })
        assertEquals(1, pretHits.size)
        assertEquals("Pret A Manger", pretHits.first().brand)
    }

    @Test
    fun `product with nutrition only per-serving normalises to per-100ml and scales correctly`() {
        val product = ProductResult(
            code = "vieve1",
            productName = "Vieve Protein Water",
            servingSize = "500 ml",
            servingQuantity = JsonPrimitive(500.0),
            nutriments = OffNutriments(
                energyKcal_serving = 85.0,
                proteins_serving = 20.0
            )
        )

        // 1. Per-100ml values normalised: 85 / 5 = 17 kcal, 20 / 5 = 4g protein
        assertEquals(17.0, product.basePer100g.kcal, 0.001)
        assertEquals(4.0, product.basePer100g.protein, 0.001)
        assertEquals("ml", product.inferredUnit)

        // 2. Correct scaling at 100 ml: 17 kcal, 4.0g protein
        val scaled100 = scaleNutriments(product.basePer100g, 100.0)
        assertEquals(17.0, scaled100.kcal, 0.001)
        assertEquals(4.0, scaled100.protein, 0.001)

        // 3. Correct scaling at 250 ml: 42.5 kcal, 10.0g protein
        val scaled250 = scaleNutriments(product.basePer100g, 250.0)
        assertEquals(42.5, scaled250.kcal, 0.001)
        assertEquals(10.0, scaled250.protein, 0.001)

        // 4. Correct scaling at 500 ml: 85 kcal, 20.0g protein
        val scaled500 = scaleNutriments(product.basePer100g, 500.0)
        assertEquals(85.0, scaled500.kcal, 0.001)
        assertEquals(20.0, scaled500.protein, 0.001)
    }

    @Test
    fun `product with proper 100g fields is unaffected by serving normalization`() {
        val product = ProductResult(
            code = "bar1",
            productName = "Protein Bar",
            servingSize = "50g",
            servingQuantity = JsonPrimitive(50.0),
            nutriments = OffNutriments(
                energyKcal_100g = 400.0,
                proteins_100g = 30.0,
                carbohydrates_100g = 40.0,
                fat_100g = 10.0,
                energyKcal_serving = 200.0,
                proteins_serving = 15.0
            )
        )

        assertEquals(400.0, product.basePer100g.kcal, 0.001)
        assertEquals(30.0, product.basePer100g.protein, 0.001)
        assertEquals("g", product.inferredUnit)

        val scaled50 = scaleNutriments(product.basePer100g, 50.0)
        assertEquals(200.0, scaled50.kcal, 0.001)
        assertEquals(15.0, scaled50.protein, 0.001)
    }

    @Test
    fun `unit label infers ml for liquid products and g for solid products`() {
        val drink = ProductResult(
            code = "drink1",
            productName = "Vieve Protein Water",
            servingSize = "500 ml",
            servingQuantity = JsonPrimitive(500.0)
        )
        assertEquals("ml", drink.inferredUnit)
        val drinkServingLabel = drink.servingSize ?: "${formatAmount(drink.servingQuantityOrFallback)} ${drink.inferredUnit}"
        assertTrue(drinkServingLabel.contains("ml"))

        val solid = ProductResult(
            code = "oats1",
            productName = "Rolled Oats",
            servingSize = "40g",
            servingQuantity = JsonPrimitive(40.0)
        )
        assertEquals("g", solid.inferredUnit)
        val solidServingLabel = solid.servingSize ?: "${formatAmount(solid.servingQuantityOrFallback)} ${solid.inferredUnit}"
        assertTrue(solidServingLabel.contains("g"))
    }

    @Test
    fun `preset derived from meal logged at 250ml re-applies 250ml not 100g`() {
        val meal = com.scatterbrain.scatterfit.ui.LoggedMeal(
            name = "Vieve Protein Water",
            kcal = 42.5,
            protein = 10.0,
            portionGrams = 250.0,
            portionLabel = "250 ml",
            dayKey = "2026-10-18"
        )
        val presets = com.scatterbrain.scatterfit.ui.deriveMealPresets(listOf(meal))
        assertEquals(1, presets.size)
        val preset = presets.first()
        assertEquals(250.0, preset.portionGrams!!, 0.001)
        assertEquals("250 ml", preset.portionLabel)

        // Convert to ProductResult for ConfirmProductCard re-application
        val product = preset.toProductResult()
        assertEquals(250.0, product.servingQuantityOrFallback, 0.001)
        assertEquals("ml", product.inferredUnit)
        assertEquals("250 ml", product.servingSize)

        // Normalised per-100ml: 42.5 * (100 / 250) = 17 kcal, 10.0 * (100 / 250) = 4g P
        assertEquals(17.0, product.basePer100g.kcal, 0.001)
        assertEquals(4.0, product.basePer100g.protein, 0.001)

        // Scaled at 250ml re-applies the original 42.5 kcal and 10g protein
        val scaled = scaleNutriments(product.basePer100g, product.servingQuantityOrFallback)
        assertEquals(42.5, scaled.kcal, 0.001)
        assertEquals(10.0, scaled.protein, 0.001)
    }

    @Test
    fun `parseSaSearchJson parses search-openfoodfacts-org hits with array brands into ProductResult`() {
        val json = """
            {
              "hits": [
                {
                  "code": "5060495115448",
                  "product_name": "Huel v3.0 Chocolate",
                  "brands": ["Huel", "Huel Ltd"],
                  "quantity": "1.7 kg",
                  "serving_size": "100 g",
                  "serving_quantity": 100.0,
                  "categories": "Meals,Meal replacements",
                  "nutriments": {
                    "energy-kcal_100g": 400.0,
                    "proteins_100g": 30.0,
                    "carbohydrates_100g": 37.0,
                    "fat_100g": 12.0
                  }
                }
              ]
            }
        """.trimIndent()

        val results = OpenFoodFactsClient.parseSaSearchJson(json)
        assertNotNull(results)
        assertEquals(1, results!!.size)

        val product = results.first()
        assertEquals("5060495115448", product.code)
        assertEquals("Huel v3.0 Chocolate", product.productName)
        assertEquals("Huel, Huel Ltd", product.brands)
        assertEquals("Huel v3.0 Chocolate (Huel, Huel Ltd)", product.displayName)
        assertEquals(400.0, product.nutriments.energyKcal_100g!!, 0.001)
        assertEquals(30.0, product.nutriments.proteins_100g!!, 0.001)
        assertEquals("Meals,Meal replacements", product.categories)
    }

    @Test
    fun `parseSaSearchJson reads hits whose categories arrive as an array`() {
        // Recorded verbatim from search.openfoodfacts.org on 2026-11-24 while
        // investigating "searching chorizo returns nothing". The index returns
        // `categories` as an ARRAY while the older API returns it as a comma-joined
        // string. Because SaHit declared it as String, decoding threw for the whole
        // response, parseSaSearchJson caught it and returned null, and the search fell
        // through to the legacy endpoint - whose first page is ranked by popularity,
        // so "chorizo" produced nothing usable. One type mismatch blanked the search.
        val json = """
            {
              "hits": [
                {
                  "code": "2157140008002",
                  "product_name": "Chorizo",
                  "brands": ["xx:Gusto del sol"],
                  "categories": ["en:meats-and-their-products", "en:cured-sausages", "en:chorizos"],
                  "nutriments": { "energy-kcal_100g": 455.0, "proteins_100g": 24.0, "fat_100g": 38.0 }
                },
                {
                  "code": "5057373620309",
                  "product_name": "Chorizo",
                  "brands": ["xx:Tesco Finest"],
                  "categories": ["en:chorizos"],
                  "nutriments": { "energy-kcal_100g": 357.0 }
                }
              ]
            }
        """.trimIndent()

        val results = OpenFoodFactsClient.parseSaSearchJson(json)
        assertNotNull(results)
        assertEquals(2, results!!.size)
        assertEquals("Chorizo", results.first().productName)
        // "en:" prefixes stripped, tags joined - these strings get scored and displayed.
        assertEquals("meats-and-their-products, cured-sausages, chorizos", results.first().categories)
        assertEquals("Gusto del sol", results.first().brands)
        // And critically: the hit still carries nutrition, so it survives the
        // hasNutritionData filter and actually reaches the list.
        assertTrue(results.first().hasNutritionData)
        assertEquals(455, results.first().kcalPerServing)
    }

    @Test
    fun `flexibleText joins an array, strips the language prefix and tolerates a scalar`() {
        assertEquals("chorizos, sausages", flexibleText(JsonArray(listOf(JsonPrimitive("en:chorizos"), JsonPrimitive("en:sausages")))))
        assertEquals("Meals,Meal replacements", flexibleText(JsonPrimitive("Meals,Meal replacements")))
        assertNull(flexibleText(null))
        assertNull(flexibleText(JsonArray(emptyList())))
        // A blank tag must not leave a stray separator behind.
        assertEquals("chorizos", flexibleText(JsonArray(listOf(JsonPrimitive("en:chorizos"), JsonPrimitive("")))))
        // Language prefixes are not only "en:". Recorded live 2026-11-24: brands came
        // back as "xx:..." (no language stated) and some tags as "es:...". Stripping
        // only "en:" put "xx:Gusto del sol" on the screen.
        assertEquals("Gusto del sol", flexibleText(JsonArray(listOf(JsonPrimitive("xx:Gusto del sol")))))
        assertEquals("pimenton", flexibleText(JsonArray(listOf(JsonPrimitive("es:pimenton")))))
        // A colon that is not a language prefix is part of the name and stays.
        assertEquals("7up: free", flexibleText(JsonArray(listOf(JsonPrimitive("7up: free")))))
    }

    @Test
    fun `parseSaSearchJson returns null on invalid JSON`() {
        assertNull(OpenFoodFactsClient.parseSaSearchJson("{ bad json }"))
    }

    @Test
    fun `OffUnavailableException message verifies provider outage indicator`() {
        val ex = OffUnavailableException()
        assertEquals("Open Food Facts unavailable", ex.message)
    }

    @Test
    fun `normaliseQuery collapses whitespace, trims trailing and leading space, and handles tabs and all-whitespace`() {
        // Trailing space
        assertEquals("bread", normaliseQuery("bread "))
        assertEquals("bread", normaliseQuery(" bread"))
        assertEquals("bread", normaliseQuery("  bread   "))

        // Double space / internal whitespace runs
        assertEquals("bread rolls", normaliseQuery("bread  rolls"))
        assertEquals("whole wheat bread rolls", normaliseQuery("whole   wheat   bread   rolls"))

        // Tabs and newlines
        assertEquals("bread rolls", normaliseQuery("bread\trolls"))
        assertEquals("bread rolls", normaliseQuery("bread\t\trolls\n"))
        assertEquals("bread rolls", normaliseQuery("\t  bread \t rolls \n "))

        // All-whitespace -> empty
        assertEquals("", normaliseQuery(""))
        assertEquals("", normaliseQuery("   "))
        assertEquals("", normaliseQuery("\t\t\n  "))
    }

    @Test
    fun `hasNutritionData identifies missing nutrition items versus items with nutrition`() {
        val emptyNutriments = ProductResult(
            code = "00000000",
            productName = "Incomplete Product",
            nutriments = OffNutriments()
        )
        assertFalse("Missing nutriments should have hasNutritionData = false", emptyNutriments.hasNutritionData)

        val zeroNutriments = ProductResult(
            code = "00000001",
            productName = "Zero Cal Zero Macro",
            nutriments = OffNutriments(
                energyKcal_100g = 0.0,
                proteins_100g = 0.0,
                carbohydrates_100g = 0.0,
                fat_100g = 0.0
            )
        )
        assertFalse("Explicit 0 kcal and 0 macros should have hasNutritionData = false", zeroNutriments.hasNutritionData)

        val kcalOnly = ProductResult(
            code = "00000002",
            productName = "Soda",
            nutriments = OffNutriments(energyKcal_100g = 42.0)
        )
        assertTrue("Item with kcal should have hasNutritionData = true", kcalOnly.hasNutritionData)

        val proteinOnly = ProductResult(
            code = "00000003",
            productName = "Pure Protein Powder",
            nutriments = OffNutriments(proteins_100g = 25.0)
        )
        assertTrue("Item with protein should have hasNutritionData = true", proteinOnly.hasNutritionData)
    }

    // ---- Ranking (added 2026-11-03, [#] Costa tuna melt returned nothing) ----

    /**
     * Real shape of the OFF answer to "costa coffee tuna melt", trimmed to 5 noise
     * hits, with the correct product LAST — exactly as OFF buries it. Ranking has to
     * pull it out on its own merits, not because the API happened to list it first.
     */
    private val costaNoisePageJson = """
    {
      "count": 6,
      "hits": [
        { "code": "0667888478200", "product_name": "Café costa Rica", "brands": [], "categories": "Coffees, Café du Costa Rica" },
        { "code": "3245414143081", "product_name": "Costa rica", "brands": ["Carrefour"], "categories": "Coffees, Café du Costa Rica" },
        { "code": "8711000852903", "product_name": "costa coffee", "brands": ["Tassimo"], "categories": null },
        { "code": "5039303005011", "product_name": "Costa coffee", "brands": ["Costa"], "categories": "en:coffees" },
        { "code": "5060321252309", "product_name": "Tuna Melt", "brands": ["Real Wrap Co"], "categories": null },
        { "code": "5022452002482", "product_name": "Tuna Melt Panini", "brands": ["Costa"], "categories": "Sandwiches" }
      ]
    }
    """.trimIndent()

    private fun costaNoisePage(): List<ProductResult> =
        OpenFoodFactsClient.parseSaSearchJson(costaNoisePageJson)!!

    @Test
    fun `rankProducts surfaces the Costa Tuna Melt Panini from the bottom of a noise page`() {
        val ranked = rankProducts("costa coffee tuna melt", costaNoisePage())

        assertEquals("Tuna Melt Panini", ranked.first().productName)
        assertEquals("Costa", ranked.first().brands)
        // The other genuine tuna melt outranks the Costa Rican coffee that OFF put first.
        val paniniAt = ranked.indexOfFirst { it.productName == "Tuna Melt Panini" }
        val wrapAt = ranked.indexOfFirst { it.productName == "Tuna Melt" }
        val beansAt = ranked.indexOfFirst { it.productName == "Café costa Rica" }
        assertTrue("Real Wrap tuna melt should beat the coffee beans", wrapAt in 0 until beansAt)
        assertTrue(paniniAt < beansAt)
    }

    @Test
    fun `ranking scores name and brand as one document so brand-plus-name beats name alone`() {
        val panini = costaNoisePage().first { it.code == "5022452002482" }
        val beans = costaNoisePage().first { it.code == "5039303005011" }
        val query = "costa coffee tuna melt"

        val paniniScore = fuzzyScore(query, productSearchText(panini))
        val beanScore = fuzzyScore(query, productSearchText(beans))

        assertTrue("Joined doc: panini $paniniScore should outrank coffee $beanScore",
            paniniScore > beanScore)
        assertTrue("Joining fields must score higher than the field max",
            paniniScore > maxOf(
                fuzzyScore(query, panini.productName ?: ""),
                fuzzyScore(query, panini.brands ?: ""),
            ))
    }

    @Test
    fun `rankProducts returns empty for a page of pure noise so the fallback ladder can advance`() {
        val unrelated = listOf(
            ProductResult(code = "1", productName = "Strawberry Jam", brands = "Wilkin & Sons"),
            ProductResult(code = "2", productName = "Sourdough Loaf", brands = "Bertinet")
        )
        assertTrue("No relevant hits must come back empty, not as a fake match",
            rankProducts("costa coffee tuna melt", unrelated).isEmpty())
    }

    @Test
    fun `a coffee-only page shows why the relevance floor alone could not fix this`() {
        // The bug was that OFF answered "costa coffee tuna melt" with 20 coffee products and
        // a non-empty page was treated as success, so the reduced-query ladder never ran.
        // Coffee scores ~0.69 on this query - over any sane floor, because it genuinely
        // matches two of four tokens. So the floor is a safety net only; pulling 100 hits
        // and re-ranking them is what actually puts the panini on screen.
        val coffeeOnly = costaNoisePage().filter { it.productName?.contains("coffee", true) == true }
        assertTrue("Sanity: the fixture must still contain coffee hits", coffeeOnly.isNotEmpty())
        val ranked = rankProducts("costa coffee tuna melt", coffeeOnly)
        assertEquals(coffeeOnly.size, ranked.size)
        assertTrue("Half-matching coffee is allowed through as a weak result",
            ranked.all { (it.productName ?: "").contains("coffee", true) })
        assertTrue("...but never above the relevance floor",
            ranked.all { fuzzyScore("costa coffee tuna melt", productSearchText(it)) >= MIN_RELEVANCE })
    }

    @Test
    fun `rankProducts still catches typos after reranking`() {
        val foods = listOf(
            ProductResult(code = "1", productName = "Chicken Breast Fillets", brands = "Tesco"),
            ProductResult(code = "2", productName = "Greek Yogurt", brands = "Fage"),
        )
        val ranked = rankProducts("cicken", foods)
        assertEquals("1", ranked.first().code)
    }

    @Test
    fun `rankProducts caps the list and keeps source order within equal scores`() {
        val many = costaNoisePage() + (1..20).map {
            ProductResult(code = "bulk$it", productName = "Costa coffee", brands = "Costa")
        }
        val ranked = rankProducts("costa coffee tuna melt", many, limit = 4)
        assertEquals(4, ranked.size)
        assertEquals("Tuna Melt Panini", ranked.first().productName)
    }

    // ---- Brand-scoped queries and the UK preference (2026-12-17) ----------------

    @Test
    fun `brand scoped query wraps the brand in a wildcard and keeps the dish words`() {
        assertEquals("(brands:*walkers* OR brands:*Walkers*) AND crisps", brandScopedQuery("walkers crisps", "walkers"))
        assertEquals("(brands:*oatly* OR brands:*Oatly*)", brandScopedQuery("oatly", "oatly"))
        assertEquals("(brands:*costa* OR brands:*Costa*) AND tuna melt", brandScopedQuery("costa tuna melt", "costa"))
    }

    @Test
    fun `the brand does not have to be the first word`() {
        // "tuna melt costa" and "costa tuna melt" are the same question.
        assertEquals(
            brandScopedQuery("costa tuna melt", "costa"),
            brandScopedQuery("tuna melt costa", "costa"),
        )
    }

    @Test
    fun `both spellings of the brand are asked for, because the index does not normalise case`() {
        // Live 2026-12-17: brands:*costa* = 1,035 products, brands:*Costa* = 616.
        assertEquals("(brands:*costa* OR brands:*Costa*) AND tuna melt", brandScopedQuery("tuna melt Costa", "Costa"))
    }

    @Test
    fun `every long word of a query is a brand candidate`() {
        assertEquals(listOf("tuna", "melt", "costa"), brandCandidates("tuna melt costa"))
        assertEquals(listOf("milk"), brandCandidates("oat milk"))
        assertTrue(brandCandidates("").isEmpty())
    }

    @Test
    fun `brand attempts try any word of an empty search but only odd words of a good one`() {
        // The plain search for "tuna melt costa" returns nothing, so every word is fair.
        assertEquals(
            listOf("melt", "costa", "tuna"),
            brandAttempts("tuna melt costa", emptyList(), foodWords = setOf("tuna")),
        )
        // The plain search for "chicken breast" found 100 products: no need to ask
        // whether "chicken" or "breast" is a brand.
        assertEquals(
            emptyList<String>(),
            brandAttempts(
                "chicken breast",
                listOf(ProductResult(code = "1", productName = "Chicken breast", brands = "xx:butcher-s-special")),
                foodWords = setOf("chicken", "breast"),
            ),
        )
        // A word the page already names as a brand is never asked about again.
        assertEquals(
            emptyList<String>(),
            brandAttempts(
                "walkers crisps",
                listOf(ProductResult(code = "1", productName = "Crisps", brands = "xx:walkers")),
                foodWords = setOf("crisps"),
            ),
        )
    }

    @Test
    fun `pageNamesBrand spots the brand already in the page`() {
        val page = listOf(ProductResult(code = "1", productName = "Crisps", brands = "Walkers"))
        assertTrue(pageNamesBrand(page, "walkers"))
        assertFalse(pageNamesBrand(page, "costa"))
        // Punctuation in the tag must not hide the brand: xx:McDonald's is "mcdonalds".
        assertTrue(pageNamesBrand(listOf(ProductResult(code = "2", productName = "Big Mac", brands = "xx:McDonald's")), "mcdonalds"))
    }

    // ---- Brand aliases from the taxonomy autocomplete (2026-12-18) --------------

    @Test
    fun `the taxonomy autocomplete names the brand behind an abbreviation`() {
        // Live response for q=m&s, 2026-12-18.
        val raw = "{\"took\":3,\"options\":[{\"id\":\"xx:marks-spencers\",\"text\":\"M&S\",\"name\":\"Marks & Spencers\",\"score\":83.0}]}"
        assertEquals(listOf("xx:marks-spencers"), parseBrandAutocomplete(raw))
    }

    @Test
    fun `an empty or broken autocomplete answer is not an error`() {
        assertTrue(parseBrandAutocomplete("{\"options\":[]}").isEmpty())
        assertTrue(parseBrandAutocomplete("not json").isEmpty())
        assertTrue(parseBrandAutocomplete("").isEmpty())
    }

    @Test
    fun `m and s is eligible for the alias lookup though it is too short for the wildcard one`() {
        // brandCandidates wants four letters, so "m&s" was never tried.
        assertTrue(brandCandidates("m&s pesto").isEmpty() || !brandCandidates("m&s pesto").contains("m&s"))
        assertEquals(listOf("m&s", "pesto"), aliasCandidates("m&s pesto"))
        // A food word is asked about last, never before the abbreviation.
        assertEquals(listOf("m&s", "pesto"), aliasCandidates("m&s pesto", foodWords = setOf("pesto")))
    }

    @Test
    fun `the alias query quotes the canonical tag and keeps the food word`() {
        // Live 2026-12-18: brands:"xx:marks-spencers" AND pesto = 20 products,
        // unquoted = 400 (the colon is a field separator to Elasticsearch).
        assertEquals(
            "brands:\"xx:marks-spencers\" AND pesto",
            brandIdScopedQuery("m&s pesto", "m&s", "xx:marks-spencers"),
        )
        assertEquals("brands:\"xx:marks-spencers\"", brandIdScopedQuery("m&s", "m&s", "xx:marks-spencers"))
    }

    @Test
    fun `a page is only accepted for a brand id it really carries`() {
        val mns = listOf(ProductResult(code = "1", productName = "Red Pesto", brands = "xx:marks-spencers"))
        assertTrue(pageNamesBrandId(mns, "xx:marks-spencers"))
        assertFalse(pageNamesBrandId(mns, "xx:walkers"))
        assertFalse(pageNamesBrandId(mns, ""))
    }

    @Test
    fun `an M and S pesto found through the alias still clears the relevance floor`() {
        // The user typed "m&s", the product is tagged "marks-spencers": the score
        // has to survive that, or the alias page is fetched and then thrown away.
        val page = listOf(
            ProductResult(code = "1", productName = "Red Pesto", brands = "xx:marks-spencers"),
            ProductResult(code = "2", productName = "Mozzarella & Pesto Wrap", brands = "xx:marks-spencers"),
        )
        val ranked = rankProducts("m&s pesto", page)
        assertEquals(2, ranked.size)
    }

    @Test
    fun `parseSaSearchJson reads the countries array and strips the tag prefix`() {
        val json = """{"hits":[{"code":"1","product_name":"Oat Milk","brands":["xx:oatly"],"countries":["en:united-kingdom","en:ireland"]}]}"""
        val results = OpenFoodFactsClient.parseSaSearchJson(json)!!
        assertEquals("united-kingdom, ireland", results.first().countries)
        assertTrue(isUkProduct(results.first()))
    }

    @Test
    fun `rankProducts prefers a UK product over an equally scored foreign one`() {
        val foreign = ProductResult(code = "us", productName = "Oat Milk", brands = "Oatly", countries = "united-states")
        val uk = ProductResult(code = "uk", productName = "Oat Milk", brands = "Oatly", countries = "united-kingdom")
        val untagged = ProductResult(code = "none", productName = "Oat Milk", brands = "Oatly")

        val ranked = rankProducts("oat milk", listOf(foreign, untagged, uk), limit = 10)
        assertEquals("uk", ranked.first().code)
        assertEquals("all three still shown", 3, ranked.size)
    }

    @Test
    fun `the UK boost never lifts a weak match over the relevance floor`() {
        val junkUk = ProductResult(code = "junk", productName = "Strawberry Jam", brands = "Wilkin", countries = "united-kingdom")
        assertTrue(rankProducts("costa coffee tuna melt", listOf(junkUk)).isEmpty())
    }
}
