package com.festmesh.ui.model

import com.festmesh.map.MapSpot
import com.festmesh.model.GeoPoint
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Small hand-off between notifications / screens and the app shell, all inside the UI side:
 *  - a notification tap asks for a tab (and maybe a spot to centre the map on)
 *  - the chat says when it's on screen, so message notifications aren't shown on top of it
 */
object Nav {
    enum class Target { MAP, CHAT, STAFF }

    /** Tab to switch to; the app shell consumes it (sets it back to null). */
    val open = MutableStateFlow<Target?>(null)

    /** Spot to centre on and highlight; MapScreen consumes it. */
    val focus = MutableStateFlow<MapSpot?>(null)

    /** True while the Chat tab is visible and the app is in front. */
    @Volatile var chatVisible: Boolean = false

    fun showOnMap(spot: MapSpot) {
        focus.value = spot
        open.value = Target.MAP
    }

    fun showOnMap(at: GeoPoint, title: String, subtitle: String? = null, kind: MapSpot.Kind = MapSpot.Kind.MEET) =
        showOnMap(MapSpot(at, title, subtitle, kind))
}
