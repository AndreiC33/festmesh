package com.festmesh.mesh

import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.state.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fake crew so the UI can be built without a second phone (Mesh tab -> "Fake friends").
 * Covers every pin state the map has to draw:
 *  - Ana:   walking, fresh GPS, 1 hop
 *  - Vlad:  walking further out, 3 hops, low battery
 *  - Ioana: tapped "I'm here" at the Central Stage bar 4 min ago (manual pin, aging)
 *  - Radu:  last seen at the Berăria 14 min ago (stale / ghost pin)
 */
object FakeFriends {
    /** Middle of the official map (venue.json placeholder GPS frame). Positions follow venue.json. */
    private val CENTER = GeoPoint(43.948471, 28.637)
    private val IDS = setOf(101, 102, 103, 104)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    fun start() {
        stop()
        val started = System.currentTimeMillis() / 1000
        job = scope.launch {
            var t = 0.0
            while (isActive) {
                val now = System.currentTimeMillis() / 1000
                val fakes = listOf(
                    walker(101, "Ana", 0xFF35D0FF, t, 0.0008, hops = 1, battery = 76, now),
                    walker(102, "Vlad", 0xFFFF9F43, -t * 0.7, 0.0016, hops = 3, battery = 14, now),
                    Friend(
                        senderId = 103, name = "Ioana", colorArgb = 0xFFA78BFA,
                        position = GeoPoint(43.949844, 28.63834),  // "Bar Central Stage" in venue.json
                        timestamp = started - 240, hops = 2, isManual = true,
                        note = "At the bar by Central Stage", battery = 51,
                    ),
                    Friend(
                        senderId = 104, name = "Radu", colorArgb = 0xFF2DD4BF,
                        position = GeoPoint(43.949762, 28.633602), // "Berăria Nibiru" in venue.json
                        timestamp = started - 840, hops = 5, isManual = false, battery = 33,
                    ),
                )
                // Merge instead of replace, so real friends from the mesh are never wiped.
                AppState.friends.update { real -> real + fakes.associateBy { it.senderId } }
                t += 0.04
                delay(1000)
            }
        }
    }

    /** Removes only the fake ids; anyone real stays on the map. */
    fun stop() {
        job?.cancel()
        job = null
        AppState.friends.update { it - IDS }
    }

    private fun walker(id: Int, name: String, color: Long, t: Double, r: Double, hops: Int, battery: Int, now: Long) =
        Friend(
            senderId = id,
            name = name,
            colorArgb = color,
            // r is in degrees of latitude; longitude degrees are shorter here, so stretch to keep the path round
            position = GeoPoint(CENTER.lat + r * sin(t), CENTER.lon + r * 1.39 * cos(t)),
            timestamp = now,
            hops = hops,
            isManual = false,
            battery = battery,
        )
}
