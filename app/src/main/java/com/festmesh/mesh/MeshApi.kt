package com.festmesh.mesh

import com.festmesh.model.AckStatus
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
        router.answer(meetMsgId, if (coming) AckStatus.COMING else AckStatus.SEEN)
    }

    /**
     * Sends my current position as SOS to my crew and to festival staff. Needs a GPS (or demo) position.
     * AppState.mySos follows it: SENT -> DELIVERED -> COMING. (Staff part: coming in A's next commit.)
     */
    fun sendSos() {
        val pos = AppState.myPosition.value
        if (pos == null) {
            MeshLog.add("SOS not sent: no position yet")
            return
        }
        Mesh.send(Mesh.body(PacketType.SOS, pos))
    }

    /**
     * Staff phone: tap "On my way" for an SOS. [msgId] = SosAlert.msgId.
     * Sends the COMING receipt to the person who asked for help.
     */
    fun answerSos(msgId: Long) {
        // TEMP until A's staff commit: update locally only.
        AppState.sosAlerts.value = AppState.sosAlerts.value.map {
            if (it.msgId == msgId) it.copy(status = com.festmesh.model.SosStatus.COMING) else it
        }
        MeshLog.add("answerSos: local only for now")
    }

    /**
     * Turns this phone into a staff phone from the staff QR text (festmesh://staff?k=...).
     * Returns false if the text isn't a valid staff QR. Starts the web server (AppState.staffServer).
     */
    fun joinStaff(qrText: String): Boolean {
        // TEMP until A's staff commit: accept the link shape so the staff screen can be built.
        if (!qrText.startsWith("festmesh://staff")) return false
        AppState.staffMode.value = true
        AppState.staffServer.value = StaffServerStub.make()
        MeshLog.add("joinStaff: stub (no key / server yet)")
        return true
    }

    /** Back to a normal phone: forgets the staff key, stops the server, clears sosAlerts. */
    fun leaveStaff() {
        AppState.staffMode.value = false
        AppState.staffServer.value = null
        AppState.sosAlerts.value = emptyList()
    }

    private object StaffServerStub {
        fun make() = com.festmesh.model.StaffServer(url = null, pairCode = (100000..999999).random().toString())
    }

    private fun now() = System.currentTimeMillis() / 1000

    private const val HERE_MIN_INTERVAL_S = 10L
}
