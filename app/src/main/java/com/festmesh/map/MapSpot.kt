package com.festmesh.map

import com.festmesh.model.GeoPoint

/**
 * A spot the map is asked to show from outside (chat card, notification): drawn as a pulsing pin
 * with a card, so it's obvious WHERE, not just "the map moved".
 */
data class MapSpot(
    val position: GeoPoint,
    val title: String,
    val subtitle: String? = null,
    val kind: Kind = Kind.MEET,
) {
    enum class Kind { MEET, SOS, HERE }
}
