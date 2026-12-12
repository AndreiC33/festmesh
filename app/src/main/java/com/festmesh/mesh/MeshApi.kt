package com.festmesh.mesh

import com.festmesh.model.AckStatus
import com.festmesh.model.ChatMessage
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.model.PacketType
import com.festmesh.model.SosStatus
import com.festmesh.state.AppState
import kotlinx.coroutines.flow.update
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
     * Sends my current position as SOS to my crew (if I have one) and to festival staff.
     * Needs a GPS (or demo) position. AppState.mySos follows it: SENT -> DELIVERED -> COMING.
     */
    fun sendSos() {
        val pos = AppState.myPosition.value
        if (pos == null) {
            MeshLog.add("SOS not sent: no position yet")
            return
        }
        Mesh.sendCrewSos(pos)   // my crew (if I have one), re-sent a few times
        Mesh.sendStaffSos(pos)
    }

    /**
     * Control-room phone (scanned the control-room QR): sends a signed festival offer or notice to
     * every phone (model/Offer.kt). [placeId] + [radiusM]: only phones that close to the place show it.
     * Returns the offer id, or null (not the control-room phone, mesh off, empty title, or less than
     * 30 s since the last one).
     */
    fun sendOffer(
        kind: com.festmesh.model.OfferKind,
        title: String,
        text: String,
        placeId: String? = null,
        radiusM: Int? = null,
        sponsor: String? = null,
        minutes: Int = 15,
    ): Long? {
        val router = Mesh.router ?: run { MeshLog.add("offer not sent: mesh not running"); return null }
        return Offers.send(router, kind, title, text, placeId, radiusM, sponsor, minutes)
    }

    /**
     * Staff phone: tap "On my way" for an SOS. [msgId] = SosAlert.msgId.
     * Sends the COMING receipt to the person who asked for help.
     */
    fun answerSos(msgId: Long) {
        if (!AppState.staffMode.value) {
            MeshLog.add("answerSos: not a staff phone")
            return
        }
        Staff.answered += msgId
        Staff.noteComing(msgId)
        AppState.sosAlerts.update { list ->
            list.map { if (it.msgId == msgId) it.copy(status = SosStatus.COMING) else it }
        }
        val router = Mesh.router
        if (router == null) MeshLog.add("answerSos: mesh not running, receipt not sent")
        else router.sendComing(msgId)
    }

    /**
     * Turns this phone into a staff phone from the staff QR text (festmesh://staff?k=...&n=...).
     * Returns false if the text isn't a valid staff QR. The web server (AppState.staffServer)
     * starts while the mesh is running.
     */
    fun joinStaff(qrText: String): Boolean = Staff.join(qrText)

    /** Back to a normal phone: forgets the staff key, stops the server, clears sosAlerts. */
    fun leaveStaff() = Staff.leave()

    private fun now() = System.currentTimeMillis() / 1000

    private const val HERE_MIN_INTERVAL_S = 10L
}
