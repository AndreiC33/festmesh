package com.festmesh.mesh

import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.state.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

/**
 * Two fake friends walking in circles, so the UI can be built without a second phone.
 * TODO (app): set CENTER to the middle of the festival map.
 */
object FakeFriends {
    private val CENTER = GeoPoint(44.4268, 26.1025)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    fun start() {
        stop()
        job = scope.launch {
            var t = 0.0
            while (isActive) {
                val now = System.currentTimeMillis() / 1000
                AppState.friends.value = mapOf(
                    101 to fake(101, "Ana", 0xFFE91E63, t, 0.0008, hops = 1, now),
                    102 to fake(102, "Vlad", 0xFF03A9F4, -t, 0.0015, hops = 3, now),
                )
                t += 0.05
                delay(1000)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        AppState.friends.value = emptyMap()
    }

    private fun fake(id: Int, name: String, color: Long, t: Double, r: Double, hops: Int, now: Long) =
        Friend(
            senderId = id,
            name = name,
            colorArgb = color,
            position = GeoPoint(CENTER.lat + r * sin(t), CENTER.lon + r * cos(t)),
            timestamp = now,
            hops = hops,
            isManual = false,
        )
}
