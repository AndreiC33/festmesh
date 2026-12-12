package com.festmesh.map

import androidx.compose.ui.geometry.Offset
import com.festmesh.model.GeoPoint

/** A landmark you know both on the map image (pixels) and in the real world (GPS). */
data class RefPoint(val geo: GeoPoint, val pixel: Offset)

/**
 * GPS <-> map-image pixels, from 3 reference points (an affine transform).
 *
 *   x = a*lon + b*lat + c
 *   y = d*lon + e*lat + f
 *
 * Three points give exactly six equations for the six unknowns, so a map that is rotated,
 * stretched or not drawn north-up still lines up. Over a festival site (~1 km) the earth's
 * curvature is negligible, so a flat affine map is accurate to well under a metre.
 * The reference points live in assets/venue.json.
 */
class MapProjection(private val refs: List<RefPoint>) {

    // Forward coefficients: lon/lat -> pixel
    private val a: Double; private val b: Double; private val c: Double
    private val d: Double; private val e: Double; private val f: Double
    // Inverse coefficients: pixel -> lon/lat
    private val ia: Double; private val ib: Double; private val ic: Double
    private val id: Double; private val ie: Double; private val iff: Double

    init {
        require(refs.size == 3) { "MapProjection needs exactly 3 reference points, got ${refs.size}" }
        val (p1, p2, p3) = refs
        val x = doubleArrayOf(p1.pixel.x.toDouble(), p2.pixel.x.toDouble(), p3.pixel.x.toDouble())
        val y = doubleArrayOf(p1.pixel.y.toDouble(), p2.pixel.y.toDouble(), p3.pixel.y.toDouble())
        val lon = doubleArrayOf(p1.geo.lon, p2.geo.lon, p3.geo.lon)
        val lat = doubleArrayOf(p1.geo.lat, p2.geo.lat, p3.geo.lat)

        val fwdX = solve(lon, lat, x); a = fwdX[0]; b = fwdX[1]; c = fwdX[2]
        val fwdY = solve(lon, lat, y); d = fwdY[0]; e = fwdY[1]; f = fwdY[2]
        val invLon = solve(x, y, lon); ia = invLon[0]; ib = invLon[1]; ic = invLon[2]
        val invLat = solve(x, y, lat); id = invLat[0]; ie = invLat[1]; iff = invLat[2]
    }

    fun toPixel(geo: GeoPoint): Offset = Offset(
        (a * geo.lon + b * geo.lat + c).toFloat(),
        (d * geo.lon + e * geo.lat + f).toFloat(),
    )

    /** Used for map taps (e.g. setting my position in DEMO mode). */
    fun toGeo(pixel: Offset): GeoPoint = GeoPoint(
        lat = id * pixel.x + ie * pixel.y + iff,
        lon = ia * pixel.x + ib * pixel.y + ic,
    )

    private companion object {
        /** Solves out[i] = k0*u[i] + k1*v[i] + k2 for k (Cramer's rule on a 3x3 system). */
        fun solve(u: DoubleArray, v: DoubleArray, out: DoubleArray): DoubleArray {
            fun det(m: Array<DoubleArray>) =
                m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) -
                    m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
                    m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0])

            val m = Array(3) { i -> doubleArrayOf(u[i], v[i], 1.0) }
            val dm = det(m)
            require(kotlin.math.abs(dm) > 1e-18) { "Reference points are in a straight line; pick 3 spread-out landmarks" }
            return DoubleArray(3) { col ->
                val mc = Array(3) { i -> m[i].copyOf().also { it[col] = out[i] } }
                det(mc) / dm
            }
        }
    }
}
