package com.example.pitstoprecommender.domain.recommendation

import com.example.pitstoprecommender.domain.model.PitstopCategory

/**
 * Maps OpenStreetMap tags to pitstop categories, and builds the Overpass tag filter.
 *
 * Rules are checked in declaration order; the first match wins, so a place tagged both
 * `tourism=viewpoint` and `amenity=cafe` is treated as a café (the more actionable stop).
 */
object CategoryClassifier {

    /**
     * [brands]: optional "A|B|C" list. The Overpass query then asks for an exact `brand` tag
     * (fast; a case-insensitive `name` regex timed out after 31 s, measured), and [classify]
     * accepts the place when its `brand` or `name` contains one of them.
     */
    data class TagRule(
        val key: String,
        val values: Set<String>,
        val category: PitstopCategory,
        val requiresName: Boolean,
        val brands: String? = null,
    )

    const val MINIMARKET_BRANDS = "Indomaret|Alfamart|Alfamidi"

    val RULES: List<TagRule> = listOf(
        TagRule("amenity", setOf("restaurant", "cafe", "fast_food", "food_court"), PitstopCategory.FOOD, requiresName = true),
        TagRule("highway", setOf("rest_area", "services"), PitstopCategory.REST, requiresName = false),
        TagRule("tourism", setOf("picnic_site"), PitstopCategory.REST, requiresName = false),
        TagRule("leisure", setOf("park"), PitstopCategory.REST, requiresName = true),
        TagRule("tourism", setOf("viewpoint"), PitstopCategory.SCENIC, requiresName = false),
        TagRule("waterway", setOf("waterfall"), PitstopCategory.SCENIC, requiresName = true),
        TagRule("tourism", setOf("artwork"), PitstopCategory.PHOTO, requiresName = true),
        TagRule("historic", setOf("monument", "memorial"), PitstopCategory.PHOTO, requiresName = true),
        TagRule("man_made", setOf("lighthouse"), PitstopCategory.PHOTO, requiresName = false),
        TagRule("tourism", setOf("attraction", "museum", "theme_park", "zoo", "gallery"), PitstopCategory.ATTRACTION, requiresName = true),
        TagRule("historic", setOf("castle", "ruins", "archaeological_site"), PitstopCategory.ATTRACTION, requiresName = true),
        TagRule("amenity", setOf("fuel", "charging_station", "toilets"), PitstopCategory.FACILITY, requiresName = false),
        TagRule("shop", setOf("convenience"), PitstopCategory.MINIMARKET, requiresName = false, brands = MINIMARKET_BRANDS),
    )

    /** True when the brand or name contains one of [MINIMARKET_BRANDS], ignoring case. */
    fun isMinimarketBrand(brandOrName: String?): Boolean = matchesBrands(MINIMARKET_BRANDS, brandOrName)

    private fun matchesBrands(brands: String, text: String?): Boolean =
        text != null && Regex(brands, RegexOption.IGNORE_CASE).containsMatchIn(text)

    /** Brand list the Overpass query filters on for [key], if a rule on that key has one. */
    fun brandsFor(key: String): String? = RULES.firstOrNull { it.key == key && it.brands != null }?.brands

    /** Returns the category for the given tags, or null if the place is not a supported pitstop. */
    fun classify(tags: Map<String, String>): PitstopCategory? {
        val hasName = !tags["name"].isNullOrBlank()
        for (rule in RULES) {
            val v = tags[rule.key] ?: continue
            if (v in rule.values) {
                if (rule.brands != null && !matchesBrands(rule.brands, tags["brand"]) && !matchesBrands(rule.brands, tags["name"])) continue
                // Unnamed places of "requiresName" types (e.g. anonymous memorial plaques) are noise.
                if (rule.requiresName && !hasName) return null
                return rule.category
            }
        }
        return null
    }

    /** OSM key→values needed to query the selected categories. */
    fun tagFilters(categories: Set<PitstopCategory>): Map<String, Set<String>> =
        RULES.filter { it.category in categories }
            .groupBy { it.key }
            .mapValues { (_, rules) -> rules.flatMap { it.values }.toSortedSet() }

    private val TYPE_LABELS = mapOf(
        "services" to "service area", "rest_area" to "rest area", "fast_food" to "fast-food restaurant",
        "food_court" to "food court", "picnic_site" to "picnic site", "theme_park" to "theme park",
        "archaeological_site" to "archaeological site", "charging_station" to "EV charging station",
        "fuel" to "fuel station", "toilets" to "public toilet", "convenience" to "minimarket",
    )

    /** Short human-readable type for a place, from its main tag (e.g. "fast-food restaurant", "viewpoint"). */
    fun typeLabel(tags: Map<String, String>): String? {
        for (rule in RULES) {
            val v = tags[rule.key] ?: continue
            if (v in rule.values) return TYPE_LABELS[v] ?: v.replace('_', ' ')
        }
        return null
    }
}
