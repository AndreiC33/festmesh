package com.festmesh.map

import androidx.compose.ui.geometry.Offset
import com.festmesh.model.GeoPoint

/** A landmark you know both on the map image (pixels) and in the real world (GPS). */
data class RefPoint(val geo: GeoPoint, val pixel: Offset)

/**
 * GPS <-> map-image pixels, from 3 reference points (an affine transform).
 * Put the festival map at app/src/main/assets/festival_map.png and fill in REFERENCE_POINTS.
 *
 * TODO (app): solve the 2x3 affine matrix from the 3 points (and its inverse for taps).
 */
class MapProjection(private val refs: List<RefPoint> = REFERENCE_POINTS) {

    fun toPixel(geo: GeoPoint): Offset = TODO("apply affine matrix")

    fun toGeo(pixel: Offset): GeoPoint = TODO("apply inverse matrix (used for map taps)")

    companion object {
        // TODO (app): 3 landmarks spread across the map (e.g. main stage, entrance, a far corner)
        val REFERENCE_POINTS = listOf<RefPoint>()
    }
}
