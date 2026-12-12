package com.festmesh.mesh

import com.festmesh.model.ChatMessage
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.state.AppState
import kotlin.random.Random

/**
 * The ONLY way UI code asks the mesh to send something.
 *
 * Shared contract: person B (UI) calls these; the SIGNATURES change only after both agree.
 * The BODIES belong to person A (mesh).
 *
 * Until the Router works, each call also applies the item locally, so the UI can be
 * built and tested on one phone.
 */
object MeshApi {

    fun sendMessage(text: String) {
        val me = AppState.me.value
        AppState.messages.value = AppState.messages.value +
            ChatMessage(me?.senderId ?: 0, me?.name ?: "Me", text, now(), hops = 0, msgId = Random.nextLong())
        // TODO (A): router.sendOwn(PacketBody(type = MSG, ...))
    }

    /** Tap-to-share "I'm here". [note] max 60 bytes. */
    fun shareHere(position: GeoPoint, note: String?) {
        // TODO (A): router.sendOwn(PacketBody(type = HERE, ...)); max one every 10 s
    }

    fun dropMeetPoint(position: GeoPoint, label: String) = dropMeetPoint(position, label, meetAt = null)

    /** [meetAt] = unix seconds of the meeting (e.g. a set time from the line-up); null = now. */
    fun dropMeetPoint(position: GeoPoint, label: String, meetAt: Long?) {
        val me = AppState.me.value
        AppState.meetPoints.value = AppState.meetPoints.value +
            MeetPoint(me?.senderId ?: 0, label, position, now(), msgId = Random.nextLong(), meetAt = meetAt)
        // TODO (A): router.sendOwn(PacketBody(type = MEET, ...))
    }

    fun sendSos() {
        // TODO (A): router.sendOwn(PacketBody(type = SOS, ...)) using AppState.myPosition
    }

    private fun now() = System.currentTimeMillis() / 1000
}
