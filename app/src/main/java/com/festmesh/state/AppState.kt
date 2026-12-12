package com.festmesh.state

import com.festmesh.model.ChatMessage
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.model.Group
import com.festmesh.model.LiveSharing
import com.festmesh.model.LocationMode
import com.festmesh.model.Me
import com.festmesh.model.MeetPoint
import com.festmesh.model.MeshEvent
import com.festmesh.model.MeshStats
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The single meeting point between the mesh side and the UI side.
 * Mesh code WRITES here when packets arrive; screens only READ (collect).
 * To SEND something, screens call MeshApi. In DEMO location mode the map screen may write myPosition.
 */
object AppState {
    val permissionsGranted = MutableStateFlow(false)

    /** Onboarding (B) emits here when the user is ready; MainActivity (A) then asks for permissions. */
    val requestPermissions = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val me = MutableStateFlow<Me?>(null)
    val group = MutableStateFlow<Group?>(null)

    val myPosition = MutableStateFlow<GeoPoint?>(null)
    val friends = MutableStateFlow<Map<Int, Friend>>(emptyMap())   // key = senderId
    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val meetPoints = MutableStateFlow<List<MeetPoint>>(emptyList())

    /** MEET (or SOS) answers: refMsgId -> (senderId -> "seen" / "coming"). Filled by the Router. */
    val acks = MutableStateFlow<Map<Long, Map<Int, String>>>(emptyMap())

    /** One-off events (HERE / MEET / SOS received). Router emits with tryEmit, Notifier collects. */
    val events = MutableSharedFlow<MeshEvent>(extraBufferCapacity = 64)

    // Settings / debug
    val liveSharing = MutableStateFlow(LiveSharing.ON)
    val liveSharingUntil = MutableStateFlow<Long?>(null)   // unix seconds, set when ONE_HOUR is picked
    val locationMode = MutableStateFlow(LocationMode.GPS)
    val chainMode = MutableStateFlow(false)       // only connect to allow-listed peers (demo multi-hop)
    val fakeFriends = MutableStateFlow(false)     // UI development without a second phone
    val meshStats = MutableStateFlow(MeshStats())
}
