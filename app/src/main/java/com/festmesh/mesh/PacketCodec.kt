package com.festmesh.mesh

import com.festmesh.model.Packet
import com.festmesh.model.PacketBody
import com.festmesh.model.PacketHeader
import com.festmesh.model.PacketType
import org.json.JSONObject
import java.nio.ByteBuffer

/**
 * Wire format v1.
 *
 *   header (15 B, plaintext, big-endian):
 *     version u8 | msgId i64 | ttl u8 | hops u8 | groupTag i32
 *   then the encrypted body:
 *     nonce (12 B, random per packet) | AES-128-GCM ciphertext of the body JSON | GCM tag (16 B)
 *
 *   GCM associated data (AAD) = version | msgId | groupTag (13 B), so a relay can't move a body
 *   under another header. ttl / hops change on every hop, so they can't be authenticated:
 *   a relay could fake "hops", nothing else.
 *
 *   Body JSON keys (missing key = null):
 *     t type, s senderId, ts unix seconds, la / lo lat / lon, ac accuracy m, b battery %,
 *     tx text, n senderName, c senderColor (ARGB), m meetAt unix seconds, r refMsgId
 *
 * JSON keeps the prototype easy to debug; a LOC packet is still ~150 B.
 */
object PacketCodec {
    const val VERSION = 1
    const val HEADER_SIZE = 15
    private const val TTL_OFFSET = 9
    private const val HOPS_OFFSET = 10

    fun encodeHeader(h: PacketHeader): ByteArray =
        ByteBuffer.allocate(HEADER_SIZE)
            .put(h.version.toByte())
            .putLong(h.msgId)
            .put(h.ttl.toByte())
            .put(h.hops.coerceIn(0, 255).toByte())
            .putInt(h.groupTag)
            .array()

    fun decodeHeader(bytes: ByteArray): PacketHeader? {
        if (bytes.size < HEADER_SIZE) return null
        val b = ByteBuffer.wrap(bytes, 0, HEADER_SIZE)
        val version = b.get().toInt() and 0xFF
        val msgId = b.long
        val ttl = b.get().toInt() and 0xFF
        val hops = b.get().toInt() and 0xFF
        val groupTag = b.int
        return PacketHeader(version, msgId, ttl, hops, groupTag)
    }

    /** The authenticated (but not encrypted) part of the header. */
    fun aad(h: PacketHeader): ByteArray =
        ByteBuffer.allocate(13)
            .put(h.version.toByte())
            .putLong(h.msgId)
            .putInt(h.groupTag)
            .array()

    fun toBytes(p: Packet): ByteArray = encodeHeader(p.header) + p.encryptedBody

    fun fromBytes(bytes: ByteArray): Packet? {
        val h = decodeHeader(bytes) ?: return null
        if (bytes.size <= HEADER_SIZE) return null
        return Packet(h, bytes.copyOfRange(HEADER_SIZE, bytes.size))
    }

    /** For relays: new ttl / hops written into a copy, body untouched (no re-encryption). */
    fun withTtlHops(bytes: ByteArray, ttl: Int, hops: Int): ByteArray =
        bytes.copyOf().also {
            it[TTL_OFFSET] = ttl.coerceIn(0, 255).toByte()
            it[HOPS_OFFSET] = hops.coerceIn(0, 255).toByte()
        }

    fun encodeBody(b: PacketBody): ByteArray {
        val o = JSONObject()
        o.put("t", b.type.name)
        o.put("s", b.senderId)
        o.put("ts", b.timestamp)
        b.lat?.let { o.put("la", it) }
        b.lon?.let { o.put("lo", it) }
        b.accuracyM?.let { o.put("ac", it) }
        b.battery?.let { o.put("b", it) }
        b.text?.let { o.put("tx", it) }
        b.senderName?.let { o.put("n", it) }
        b.senderColor?.let { o.put("c", it) }
        b.meetAt?.let { o.put("m", it) }
        b.refMsgId?.let { o.put("r", it) }
        return o.toString().encodeToByteArray()
    }

    /** null if it isn't valid JSON or has an unknown type (e.g. from a newer app version). */
    fun decodeBody(bytes: ByteArray): PacketBody? = try {
        val o = JSONObject(bytes.decodeToString())
        PacketBody(
            type = PacketType.valueOf(o.getString("t")),
            senderId = o.getInt("s"),
            timestamp = o.getLong("ts"),
            lat = if (o.has("la")) o.getDouble("la") else null,
            lon = if (o.has("lo")) o.getDouble("lo") else null,
            accuracyM = if (o.has("ac")) o.getInt("ac") else null,
            battery = if (o.has("b")) o.getInt("b") else null,
            text = if (o.has("tx")) o.getString("tx") else null,
            senderName = if (o.has("n")) o.getString("n") else null,
            senderColor = if (o.has("c")) o.getLong("c") else null,
            meetAt = if (o.has("m")) o.getLong("m") else null,
            refMsgId = if (o.has("r")) o.getLong("r") else null,
        )
    } catch (e: Exception) {
        null
    }
}
