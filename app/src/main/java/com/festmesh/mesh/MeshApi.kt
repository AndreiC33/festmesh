package com.festmesh.mesh

import com.festmesh.model.ChatMessage
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.model.PacketType
import com.festmesh.state.AppState
import kotlin.random.Random

/**
 * The ONLY way UI code asks the mesh to send something.
 *
 * Shared contract: person B (UI) calls these; the SIGNATURES change only after both agree.
 * The BODIES belong to person A (mesh).
 *
 * Messages and meet points are also added locally right away (same msgId as the packet),
 * so the UI updates without waiting for the mesh. If the mesh isn't running or there's
 * no group yet, the local copy still appears and the log says why nothing was sent.
 */
object MeshApi {

    private var lastHereAt = 0L

    /** Text is cut to 140 characters. */
    fun sendMessage(text: String) {
        val t = text.trim().take(140)
        if (t.isEmpty()) return
        val msgId = Mesh.send(Mesh.body(PacketType.MSG, text = t)) ?: Random.nextLong()
        val me = AppState.me.value
        val msg = ChatMessage(me?.senderId ?: 0, me?.name ?: "Me", t, now(), hops = 0, msgId = msgId)
        AppState.messages.value = (AppState.messages.value + msg).sortedBy { it.timestamp }
    }

    /** Tap-to-share "I'm here". [note] is cut to 60 characters. At most one every 10 s. */
    fun shareHere(position: GeoPoint, note: String?) {
        val now = now()
        if (now - lastHereAt < HERE_MIN_INTERVAL_S) {
            MeshLog.add("I'm here not sent: wait ${HERE_MIN_INTERVAL_S - (now - lastHereAt)} s")
            return
        }
        val sent = Mesh.send(Mesh.body(PacketType.HERE, position, text = note?.trim()?.take(60)?.ifEmpty { null }))
        if (sent != null) lastHereAt = now
    }

    fun dropMeetPoint(position: GeoPoint, label: String) = dropMeetPoint(position, label, meetAt = null)

    /** [meetAt] = unix seconds of the meeting (e.g. a set time from the line-up); null = now. */
    fun dropMeetPoint(position: GeoPoint, label: String, meetAt: Long?) {
        val l = label.trim().take(60).ifEmpty { "Meet here" }
        val msgId = Mesh.sendMeetWithResends(position, l, meetAt) ?: Random.nextLong()
        val me = AppState.me.value
        AppState.meetPoints.value = AppState.meetPoints.value +
            MeetPoint(me?.senderId ?: 0, l, position, now(), msgId = msgId, meetAt = meetAt)
    }

    /**
     * Answers a meet point: [coming] = true -> "on my way", false -> "seen".
     * ("seen" is also sent automatically when a MEET arrives.) [meetMsgId] = MeetPoint.msgId.
     */
    fun answerMeet(meetMsgId: Long, coming: Boolean) {
        val router = Mesh.router
        if (router == null) {
            MeshLog.add("answer not sent: mesh not running")
            return
        }
        router.answer(meetMsgId, if (coming) "coming" else "seen")
    }

    /** Sends my current position as SOS to the group. Needs a GPS (or demo) position. */
    fun sendSos() {
        val pos = AppState.myPosition.value
        if (pos == null) {
            MeshLog.add("SOS not sent: no position yet")
            return
        }
        Mesh.send(Mesh.body(PacketType.SOS, pos))
    }

    private fun now() = System.currentTimeMillis() / 1000

    private const val HERE_MIN_INTERVAL_S = 10L
}
