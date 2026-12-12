package com.festmesh.model

/**
 * One-off things that happened on the mesh, for notifications and UI pop-ups.
 * Person A's Router EMITS these into AppState.events; person B's Notifier / screens COLLECT them.
 * Shared contract: change only after both agree.
 */
sealed interface MeshEvent {
    data class HereReceived(val friend: Friend) : MeshEvent
    data class MeetReceived(val fromName: String, val point: MeetPoint) : MeshEvent
    data class SosReceived(val fromName: String, val position: GeoPoint) : MeshEvent
    data class MessageReceived(val message: ChatMessage) : MeshEvent
}
