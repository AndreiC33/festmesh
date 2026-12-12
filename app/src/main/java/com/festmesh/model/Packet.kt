package com.festmesh.model

/**
 * Wire format (see the plan doc, "Packet format").
 * Shared contract between the mesh side and the UI side: change it together.
 */
enum class PacketType { LOC, HERE, MSG, MEET, SOS, ACK }   // (PING later for P2)

/** Plaintext header: every relay reads this (15 bytes in the binary version). */
data class PacketHeader(
    val version: Int = 1,
    val msgId: Long,          // random, for duplicate detection
    val ttl: Int,             // hops left; dropped at 0
    val hops: Int = 0,        // hops taken; shown as "3 hops away"
    val groupTag: Int,        // first 4 bytes of SHA-256(group key)
)

/** Encrypted body: only group members can read this. */
data class PacketBody(
    val type: PacketType,
    val senderId: Int,
    val timestamp: Long,      // unix seconds; newer replaces older
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracyM: Int? = null,
    val battery: Int? = null,
    val text: String? = null, // MSG text (max 140 B), HERE note (max 60 B), MEET label
    val senderName: String? = null, // so receivers can label pins and messages
    val senderColor: Long? = null,
    val meetAt: Long? = null,       // MEET only: unix seconds; null = "now" (currently unused)
    val refMsgId: Long? = null,     // ACK: msgId of the MEET/SOS answered; resent MEET: msgId of the first send
)

/** What actually travels: header in clear + AES-GCM(body). */
class Packet(
    val header: PacketHeader,
    val encryptedBody: ByteArray,
)

object Ttl {
    fun forType(type: PacketType): Int = if (type == PacketType.LOC) 6 else 10
}
