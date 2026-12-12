package com.festmesh.map

import com.festmesh.model.PlaceCrowd
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Demo crowd numbers per place, until the mesh fills AppState.crowd for real (model/Crowd.kt).
 * Same crowd model as the organiser simulator (simulator/index.html, person A's): 75 % of people
 * gather around places, weighted by type with a type-specific spread; 25 % wander anywhere.
 * On top of that, stages and music spots fill and empty slowly (sets starting and ending), so the
 * numbers and trends move. Each sampled person is counted in the same zone a real phone would
 * pick (nearest place whose zone circle contains it; see Venue.zoneOf).
 */
class CrowdDemo(private val venue: Venue, private val attendance: Int = 50_000) {
    private val lat0 = venue.center.lat
    private val lon0 = venue.center.lon
    private val mPerLat = 110_540.0
    private val mPerLon = 111_320.0 * cos(Math.toRadians(lat0))

    private class Spot(val id: String, val x: Double, val y: Double, val r2: Double, val base: Double, val sigma: Double, val swing: Double, val phase: Double)

    private val spots = venue.landmarks.map { lm ->
        val (x, y) = local(lm.position.lat, lm.position.lon)
        val r = lm.type.zoneRadiusM()
        Spot(lm.id, x, y, r * r, weight(lm.type), sigma(lm.type), swing(lm.type), (lm.id.hashCode() and 0xFFFF) / 65535.0 * 2 * PI)
    }

    // Extent of the map in local metres, for the people who aren't near any place.
    private val bounds: DoubleArray = run {
        val corners = listOf(
            venue.projection.toGeo(androidx.compose.ui.geometry.Offset(0f, 0f)),
            venue.projection.toGeo(androidx.compose.ui.geometry.Offset(venue.mapWidth, venue.mapHeight)),
        ).map { local(it.lat, it.lon) }
        doubleArrayOf(
            minOf(corners[0].first, corners[1].first), maxOf(corners[0].first, corners[1].first),
            minOf(corners[0].second, corners[1].second), maxOf(corners[0].second, corners[1].second),
        )
    }

    /** Crowd per place at [nowSec]. Deterministic for a given time (fixed sample, moving weights). */
    fun at(nowSec: Long): Map<String, PlaceCrowd> {
        val rnd = Random(SEED)
        val t = nowSec.toDouble()
        val w = DoubleArray(spots.size) { i ->
            val s = spots[i]
            s.base * (1 + s.swing * sin(2 * PI * t / PERIOD_S + s.phase))
        }
        val cum = DoubleArray(w.size)
        var total = 0.0
        for (i in w.indices) { total += w[i]; cum[i] = total }

        val counts = IntArray(spots.size)
        repeat(SAMPLES) {
            val x: Double
            val y: Double
            if (rnd.nextDouble() < 0.75) {
                val r = rnd.nextDouble() * total
                var i = cum.binarySearch(r).let { if (it < 0) -it - 1 else it }.coerceAtMost(spots.size - 1)
                while (w[i] <= 0 && i < spots.size - 1) i++
                val s = spots[i]
                x = s.x + gauss(rnd) * s.sigma
                y = s.y + gauss(rnd) * s.sigma
            } else {
                x = bounds[0] + rnd.nextDouble() * (bounds[1] - bounds[0])
                y = bounds[2] + rnd.nextDouble() * (bounds[3] - bounds[2])
            }
            zoneAt(x, y)?.let { counts[it]++ }
        }

        val scale = attendance.toDouble() / SAMPLES
        return buildMap {
            spots.forEachIndexed { i, s ->
                if (counts[i] > 0) put(s.id, PlaceCrowd(s.id, (counts[i] * scale).toInt(), nowSec))
            }
        }
    }

    /** Same rule as Venue.zoneOf, in local metres (fast enough for 25 000 samples). */
    private fun zoneAt(x: Double, y: Double): Int? {
        var best = -1
        var bestD = Double.MAX_VALUE
        for (i in spots.indices) {
            val s = spots[i]
            val dx = x - s.x
            val dy = y - s.y
            val d = dx * dx + dy * dy
            if (d <= s.r2 && d < bestD) { best = i; bestD = d }
        }
        return best.takeIf { it >= 0 }
    }

    private fun local(lat: Double, lon: Double) = (lon - lon0) * mPerLon to (lat - lat0) * mPerLat

    private fun gauss(r: Random): Double {
        var u = 0.0
        while (u == 0.0) u = r.nextDouble()
        return sqrt(-2 * ln(u)) * cos(2 * PI * r.nextDouble())
    }

    companion object {
        private const val SAMPLES = 25_000
        private const val SEED = 7
        private const val PERIOD_S = 40 * 60.0   // one "set" cycle

        // Weights and spreads (metres) as in simulator/index.html; types it doesn't have get small ones.
        private fun weight(t: LandmarkType) = when (t) {
            LandmarkType.STAGE -> 6.0
            LandmarkType.MUSIC -> 4.0
            LandmarkType.BAR -> 1.5
            LandmarkType.EXPERIENCE, LandmarkType.ENTRANCE -> 1.0
            LandmarkType.FOOD, LandmarkType.CAFE, LandmarkType.SPORT -> 0.6
            LandmarkType.TOILETS -> 0.5
            LandmarkType.MEDIC -> 0.0
            else -> 0.15   // fashion, partner stands, services: not in the simulator, few people stay
        }

        private fun sigma(t: LandmarkType) = when (t) {
            LandmarkType.STAGE -> 32.0
            LandmarkType.MUSIC -> 22.0
            LandmarkType.EXPERIENCE -> 14.0
            LandmarkType.ENTRANCE, LandmarkType.SPORT -> 12.0
            LandmarkType.BAR -> 9.0
            LandmarkType.FOOD, LandmarkType.CAFE -> 8.0
            LandmarkType.TOILETS -> 6.0
            else -> 10.0
        }

        /** How much a place's pull swings over a set cycle: stages a lot, food stalls a little. */
        private fun swing(t: LandmarkType) = when (t) {
            LandmarkType.STAGE -> 0.6
            LandmarkType.MUSIC -> 0.45
            LandmarkType.BAR, LandmarkType.FOOD, LandmarkType.CAFE -> 0.25
            else -> 0.15
        }
    }
}
