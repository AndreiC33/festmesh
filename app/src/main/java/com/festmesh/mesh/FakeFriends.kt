package com.festmesh.mesh

import com.festmesh.model.ChatMessage
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.model.MeshEvent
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
import kotlin.random.Random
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

    /** Removes only the fake ids (pins, messages, meet points); anyone real stays. */
    fun stop() {
        job?.cancel()
        job = null
        script?.cancel()
        script = null
        AppState.friends.update { it - IDS }
        AppState.messages.update { list -> list.filter { it.senderId !in IDS } }
        AppState.meetPoints.update { list -> list.filter { it.senderId !in IDS } }
    }

    private var script: Job? = null

    /**
     * Plays a short crew conversation through the SAME path the Router uses (AppState lists +
     * AppState.events), so chat and notifications can be checked on one phone. Starts after
     * [delaySec] so there's time to lock the phone or leave the app. Ends with an SOS from Vlad.
     */
    fun playScript(delaySec: Long = 5) {
        if (job == null) start()
        script?.cancel()
        script = scope.launch {
            delay(delaySec * 1000)
            fakeMessage(101, "Ana", "We're by the Central Stage, where are you?", hops = 1)
            delay(6_000)
            fakeMessage(102, "Vlad", "Getting food, 10 min", hops = 3)
            delay(6_000)
            val meet = MeetPoint(
                senderId = 103, label = "Meet at Bar Central Stage", position = GeoPoint(43.949844, 28.63834),
                timestamp = now(), msgId = Random.nextLong(),
            )
            AppState.meetPoints.update { it + meet }
            AppState.events.tryEmit(MeshEvent.MeetReceived("Ioana", meet))
            delay(4_000)
            ack(meet.msgId, 101, "coming")
            ack(meet.msgId, 104, "seen")
            delay(10_000)
            AppState.events.tryEmit(MeshEvent.SosReceived("Vlad", GeoPoint(CENTER.lat - 0.0012, CENTER.lon + 0.0009)))
        }
    }

    private fun fakeMessage(id: Int, name: String, text: String, hops: Int) {
        val m = ChatMessage(id, name, text, now(), hops, msgId = Random.nextLong())
        AppState.messages.update { (it + m).sortedBy { x -> x.timestamp } }
        AppState.events.tryEmit(MeshEvent.MessageReceived(m))
    }

    private fun ack(ref: Long, id: Int, status: String) =
        AppState.acks.update { all -> all + (ref to ((all[ref] ?: emptyMap()) + (id to status))) }

    private fun now() = System.currentTimeMillis() / 1000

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
