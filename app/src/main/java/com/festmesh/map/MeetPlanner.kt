package com.festmesh.map

import com.festmesh.model.GeoPoint
import kotlin.math.ceil

/**
 * Smart meet point: the named place that is fairest for everyone who has a recent position.
 * "Fair" = the longest walk is as short as possible, with the average walk as a tie-breaker,
 * so nobody crosses the whole festival while the others wait next door.
 *
 * Runs on the phone with what the mesh already delivered; nothing extra is sent until the user
 * picks a spot and it goes out as a normal MEET.
 */
object MeetPlanner {

    data class Person(val id: Int, val name: String, val position: GeoPoint)

    data class Walk(val person: Person, val meters: Double) {
        val minutes: Int get() = walkMinutes(meters)
    }

    data class Suggestion(val place: Landmark, val walks: List<Walk>) {
        val longest: Walk get() = walks.maxBy { it.meters }
    }

    /** Places people can find in a crowd. Toilets and first aid are left out on purpose. */
    private val meetable = setOf(
        LandmarkType.BAR, LandmarkType.CAFE, LandmarkType.STAGE, LandmarkType.MUSIC,
        LandmarkType.ENTRANCE, LandmarkType.EXPERIENCE, LandmarkType.SPORT, LandmarkType.SERVICE,
        LandmarkType.FOOD, LandmarkType.PARTNER,
    )

    /** Big, obvious landmarks get a small head start over numbered stalls (metres). */
    private fun bonus(t: LandmarkType) = when (t) {
        LandmarkType.STAGE, LandmarkType.ENTRANCE, LandmarkType.BAR -> 25.0
        LandmarkType.MUSIC, LandmarkType.EXPERIENCE, LandmarkType.CAFE -> 10.0
        else -> 0.0
    }

    /** People further than this from the venue centre are left out (wrong GPS, or not there). */
    const val ON_SITE_M = 3_000.0

    fun suggest(venue: Venue, people: List<Person>, count: Int = 3): List<Suggestion> {
        if (people.size < 2) return emptyList()
        return venue.landmarks.asSequence()
            .filter { it.type in meetable }
            .map { lm -> Suggestion(lm, people.map { Walk(it, distanceMeters(it.position, lm.position)) }) }
            .sortedBy { s ->
                val max = s.walks.maxOf { it.meters }
                val avg = s.walks.sumOf { it.meters } / s.walks.size
                max + 0.25 * avg - bonus(s.place.type)
            }
            // Don't offer three stalls side by side: keep suggestions at least 40 m apart.
            .fold(mutableListOf<Suggestion>()) { acc, s ->
                if (acc.size < count && acc.none { distanceMeters(it.place.position, s.place.position) < 40.0 }) acc += s
                acc
            }
    }

    /**
     * Unnamed spots ("Bar") are impossible to find in a crowd: name them after the closest named
     * place, e.g. "Bar by Piațeta Nibiru".
     */
    fun displayName(venue: Venue, lm: Landmark): String {
        if (!isGeneric(lm)) return lm.name
        val ref = venue.landmarks
            .filter { it.id != lm.id && !isGeneric(it) }
            .minByOrNull { distanceMeters(it.position, lm.position) }
            ?: return lm.name
        return "${lm.name} by ${ref.name}"
    }

    private fun isGeneric(lm: Landmark): Boolean {
        val n = lm.name.trim()
        return n.equals(lm.type.label, ignoreCase = true) || n.lowercase() in setOf("bar", "toalete", "food", "cafe")
    }

    fun onSite(venue: Venue, p: GeoPoint) = distanceMeters(venue.center, p) <= ON_SITE_M

    /** Festival crowd pace: ~60 m a minute. */
    fun walkMinutes(m: Double): Int = maxOf(1, ceil(m / 60.0).toInt())
}
