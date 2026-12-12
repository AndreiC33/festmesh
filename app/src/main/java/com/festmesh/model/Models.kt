package com.festmesh.model

data class GeoPoint(val lat: Double, val lon: Double)

data class Me(
    val senderId: Int,
    val name: String,
    val colorArgb: Long,
)

class Group(
    val id: String,
    val name: String,
    val key: ByteArray,   // AES key, shared by QR code
)

data class Friend(
    val senderId: Int,
    val name: String,
    val colorArgb: Long,
    val position: GeoPoint,
    val timestamp: Long,
    val hops: Int,
    val isManual: Boolean, // true = tapped "I'm here", false = automatic GPS
    val note: String? = null,
    val battery: Int? = null,
    val accuracyM: Int? = null,
)

data class ChatMessage(
    val senderId: Int,
    val senderName: String,
    val text: String,
    val timestamp: Long,
    val hops: Int,
    val msgId: Long = 0,   // stable id: list keys, de-duplication, expiry
)

data class MeetPoint(
    val senderId: Int,
    val label: String,
    val position: GeoPoint,
    val timestamp: Long,
    val msgId: Long = 0,
    val meetAt: Long? = null, // unix seconds; null = "now"
)

data class MeshStats(
    val neighbours: Int = 0,
    val sent: Int = 0,
    val relayed: Int = 0,
    val dropped: Int = 0,
)

enum class LiveSharing { ON, OFF, ONE_HOUR }

enum class LocationMode { GPS, DEMO }
