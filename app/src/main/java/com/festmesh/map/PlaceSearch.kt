package com.festmesh.map

import com.festmesh.model.GeoPoint
import java.text.Normalizer

/**
 * Offline search over venue.json: names, bubble labels ("12", "A"), types and everyday words in
 * English and Romanian ("toilet", "wc", "baie", "mancare", "prim ajutor"). Diacritics and case
 * don't matter ("beraria" finds "Berăria"). For category words the nearest places come first.
 */
object PlaceSearch {

    /** Quick categories shown before typing. */
    enum class Category(val title: String, val types: Set<LandmarkType>) {
        TOILETS("Toilets", setOf(LandmarkType.TOILETS)),
        BARS("Bars", setOf(LandmarkType.BAR, LandmarkType.CAFE)),
        FOOD("Food", setOf(LandmarkType.FOOD)),
        MEDIC("First aid", setOf(LandmarkType.MEDIC)),
        STAGES("Stages", setOf(LandmarkType.STAGE, LandmarkType.MUSIC)),
    }

    private val synonyms: Map<LandmarkType, List<String>> = mapOf(
        LandmarkType.TOILETS to listOf("toilet", "toilets", "wc", "loo", "bathroom", "restroom", "toaleta", "toalete", "baie", "buda"),
        LandmarkType.BAR to listOf("bar", "bars", "drink", "drinks", "beer", "cocktail", "bere", "bautura"),
        LandmarkType.CAFE to listOf("cafe", "coffee", "cafea", "bar", "drink"),
        LandmarkType.FOOD to listOf("food", "eat", "burger", "pizza", "mancare", "foame"),
        LandmarkType.MEDIC to listOf("medic", "medical", "doctor", "first aid", "help", "hospital", "prim ajutor", "ajutor", "spital", "sos"),
        LandmarkType.STAGE to listOf("stage", "stages", "concert", "scena", "scene", "music"),
        LandmarkType.MUSIC to listOf("music", "dj", "muzica"),
        LandmarkType.ENTRANCE to listOf("entrance", "exit", "gate", "intrare", "iesire", "poarta"),
        LandmarkType.FASHION to listOf("fashion", "clothes", "haine", "merch", "shop"),
        LandmarkType.SHOP to listOf("shop", "store", "magazin"),
        LandmarkType.SPORT to listOf("sport", "basket", "football", "fotbal"),
        LandmarkType.EXPERIENCE to listOf("experience", "fun", "games", "jocuri"),
        LandmarkType.SERVICE to listOf("info", "service", "charging", "incarcare", "lockers", "atm", "bani"),
        LandmarkType.PARTNER to listOf("partner", "sponsor", "partener"),
    )

    data class Hit(val landmark: Landmark, val distanceM: Double?, val nearest: Boolean)

    fun byCategory(venue: Venue, c: Category, me: GeoPoint?, limit: Int = 8): List<Hit> =
        rank(venue.landmarks.filter { it.type in c.types }.map { it to 1 }, me, limit, markNearest = true)

    fun search(venue: Venue, query: String, me: GeoPoint?, limit: Int = 8): List<Hit> {
        val q = norm(query)
        if (q.isEmpty()) return emptyList()
        val words = q.split(' ').filter { it.isNotEmpty() }
        var categoryHit = false
        val scored = venue.landmarks.mapNotNull { lm ->
            val name = norm(lm.name)
            val label = lm.label?.let { norm(it) }
            val type = norm(lm.type.label)
            val syn = synonyms[lm.type].orEmpty()
            val score = when {
                label != null && label == q -> 100                                   // "12", "a"
                name == q -> 95
                name.startsWith(q) -> 80
                name.split(' ', '-').any { it.startsWith(q) } -> 70
                words.all { w -> name.contains(w) } -> 60
                syn.any { it == q || (q.length >= 3 && it.startsWith(q)) } || type.startsWith(q) -> { categoryHit = true; 50 }
                q.length >= 3 && name.contains(q) -> 40
                else -> 0
            }
            if (score > 0) lm to score else null
        }
        return rank(scored, me, limit, markNearest = categoryHit)
    }

    private fun rank(scored: List<Pair<Landmark, Int>>, me: GeoPoint?, limit: Int, markNearest: Boolean): List<Hit> {
        val withDist = scored.map { (lm, s) -> Triple(lm, s, me?.let { distanceMeters(it, lm.position) }) }
        val sorted = withDist.sortedWith(compareByDescending<Triple<Landmark, Int, Double?>> { it.second }.thenBy { it.third ?: 0.0 })
        val nearestId = if (markNearest && me != null) sorted.filter { it.second == sorted.first().second }.minByOrNull { it.third ?: 0.0 }?.first?.id else null
        return sorted.take(limit).map { Hit(it.first, it.third, it.first.id == nearestId) }
    }

    private val marks = "\\p{Mn}+".toRegex()
    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(marks, "")
            .replace('ș', 's').replace('ț', 't') // comma-below forms (already handled by NFD on most phones)
            .replace("[^a-z0-9 ]".toRegex(), " ").replace(" +".toRegex(), " ").trim()
}
