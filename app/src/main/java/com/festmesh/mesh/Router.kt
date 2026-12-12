package com.festmesh.mesh

import com.festmesh.crypto.GroupCrypto
import com.festmesh.model.ChatMessage
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.model.MeshEvent
import com.festmesh.model.Packet
import com.festmesh.model.PacketBody
import com.festmesh.model.PacketHeader
import com.festmesh.model.PacketType
import com.festmesh.model.Ttl
import com.festmesh.state.AppState
import com.festmesh.state.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Controlled flooding with TTL + seen-cache. MAIN THREAD ONLY (Nearby callbacks,
 * UI calls and location updates all arrive there).
 *
 * On every packet received:
 *  1. unreadable or wrong version -> drop
 *  2. msgId seen in the last 20 min -> drop silently (duplicate via another path). 20 min = the
 *     15 min age limit + 5 min clock slack, so a replay can't slip in after the cache forgets it.
 *  3. groupTag = my group -> decrypt with header as AAD (fail = tampered/forged -> drop, don't relay);
 *     timestamp window: drop if > 5 min in the future, or older than 15 min (LOC: 60 min, since
 *     "last seen 25 min ago" is useful and an old LOC can't override a newer one);
 *     otherwise apply to AppState + emit events. MEET -> automatic "seen" ACK back.
 *  4. ttl > 0 -> ttl - 1, hops + 1, forward to all neighbours except the sender after 0-200 ms jitter
 *     (other groups' packets are relayed too, without being able to read them)
 *  5. store-and-forward: latest LOC per sender + other packets for 10 min; the whole store is
 *     sent to every NEW neighbour
 *
 * Hops shown in the UI = relays on the way + 1 (a direct neighbour is "1 hop").
 */
class Router(
    private val transport: MeshTransport,
    private val scope: CoroutineScope,
) {
    private class Stored(val bytes: ByteArray, val expiresAt: Long)

    /** msgId -> when first seen (unix s). Oldest entries fall out past SEEN_MAX. */
    private val seen = object : LinkedHashMap<Long, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Long>?): Boolean =
            size > SEEN_MAX
    }
    private val store = LinkedHashMap<String, Stored>()
    private var previousNeighbours: Set<String> = emptySet()
    private var tagCache: Pair<ByteArray, Int>? = null

    fun start(myName: String) {
        transport.start(myName) { from, bytes -> onBytes(from, bytes) }
        scope.launch {
            transport.neighbours.collect { current ->
                val added = current - previousNeighbours
                previousNeighbours = current
                added.forEach { flushStoreTo(it) }
            }
        }
    }

    /** Encrypts and floods one of our own packets. Returns its msgId, or null if not sent. */
    fun sendOwn(body: PacketBody): Long? {
        val group = AppState.group.value
        if (group == null) {
            MeshLog.add("not in a group: ${body.type} not sent")
            return null
        }
        val msgId = Random.nextLong()
        val header = PacketHeader(
            version = PacketCodec.VERSION,
            msgId = msgId,
            ttl = Ttl.forType(body.type),
            hops = 0,
            groupTag = tagOf(group.key),
        )
        val encrypted = GroupCrypto.encrypt(group.key, PacketCodec.encodeBody(body), PacketCodec.aad(header))
        val bytes = PacketCodec.toBytes(Packet(header, encrypted))
        seen[msgId] = now()
        remember(bytes, header, body)
        transport.send(bytes)
        AppState.meshStats.update { it.copy(sent = it.sent + 1) }
        MeshLog.add("sent ${body.type} (${bytes.size} B) to ${transport.neighbours.value.size} neighbour(s)")
        return msgId
    }

    private fun onBytes(from: String, bytes: ByteArray) {
        val now = now()
        val packet = PacketCodec.fromBytes(bytes)
        if (packet == null || packet.header.version != PacketCodec.VERSION) {
            drop("unreadable packet")
            return
        }
        val h = packet.header

        val firstSeen = seen[h.msgId]
        if (firstSeen != null && now - firstSeen < SEEN_TTL_S) {
            countDropped()
            return
        }
        seen[h.msgId] = now

        var body: PacketBody? = null
        val group = AppState.group.value
        if (group != null && h.groupTag == tagOf(group.key)) {
            val plain = GroupCrypto.decrypt(group.key, packet.encryptedBody, PacketCodec.aad(h))
            body = plain?.let { PacketCodec.decodeBody(it) }
            if (body == null) {
                drop("failed authentication (tampered or wrong key)")
                return
            }
            if (!isFresh(body, now)) {
                MeshDebug.clockDrops.update { it + 1 }
                val offMin = (body.timestamp - now) / 60
                val who = body.senderName ?: "a phone"
                drop("clock: ${body.type} from $who, its clock is ${if (offMin >= 0) "+" else ""}$offMin min off vs mine")
                return
            }
            if (body.senderId != Prefs.senderId()) apply(body, h)
        }

        if (h.ttl > 0) {
            val outHeader = h.copy(ttl = h.ttl - 1, hops = h.hops + 1)
            val out = PacketCodec.withTtlHops(bytes, outHeader.ttl, outHeader.hops)
            remember(out, outHeader, body)   // kept for phones that connect later, even if nobody else is here now
            if (transport.neighbours.value.none { it != from }) return
            scope.launch {
                delay(Random.nextLong(0, RELAY_JITTER_MS))
                if (transport.neighbours.value.none { it != from }) return@launch
                transport.send(out, exceptEndpoint = from)
                AppState.meshStats.update { it.copy(relayed = it.relayed + 1) }
            }
        }
    }

    private fun isFresh(b: PacketBody, now: Long): Boolean {
        if (b.timestamp > now + MAX_FUTURE_S) return false
        val maxAge = if (b.type == PacketType.LOC) MAX_AGE_LOC_S else MAX_AGE_S
        return b.timestamp >= now - maxAge
    }

    /** My answers to meet points: original MEET msgId -> "seen" / "coming". */
    private val myAnswers = mutableMapOf<Long, String>()

    /** Sends an ACK for a MEET (or SOS). "coming" is never downgraded to "seen". */
    fun answer(refMsgId: Long, status: String) {
        val current = myAnswers[refMsgId]
        val newStatus = if (current == "coming") "coming" else status
        myAnswers[refMsgId] = newStatus
        val me = Prefs.senderId()
        AppState.acks.update { all ->
            all + (refMsgId to ((all[refMsgId] ?: emptyMap()) + (me to newStatus)))
        }
        sendOwn(Mesh.body(PacketType.ACK, text = newStatus, refMsgId = refMsgId))
    }

    private fun apply(b: PacketBody, h: PacketHeader) {
        val hopsAway = h.hops + 1
        val name = b.senderName ?: "Friend"
        val color = b.senderColor ?: DEFAULT_COLOR
        when (b.type) {
            PacketType.LOC, PacketType.HERE -> {
                val lat = b.lat ?: return
                val lon = b.lon ?: return
                val existing = AppState.friends.value[b.senderId]
                if (existing != null && existing.timestamp > b.timestamp) return
                val isHere = b.type == PacketType.HERE
                val friend = Friend(
                    senderId = b.senderId,
                    name = name,
                    colorArgb = color,
                    position = GeoPoint(lat, lon),
                    timestamp = b.timestamp,
                    hops = hopsAway,
                    isManual = isHere,
                    note = if (isHere) b.text else null,
                    battery = b.battery,
                    accuracyM = b.accuracyM,
                )
                AppState.friends.update { it + (b.senderId to friend) }
                if (isHere) {
                    AppState.events.tryEmit(MeshEvent.HereReceived(friend))
                    MeshLog.add("$name is here ($hopsAway hop(s))")
                }
            }

            PacketType.MSG -> {
                val text = b.text ?: return
                if (AppState.messages.value.any { it.msgId == h.msgId }) return
                val msg = ChatMessage(b.senderId, name, text, b.timestamp, hopsAway, msgId = h.msgId)
                AppState.messages.update { list -> (list + msg).sortedBy { it.timestamp } }
                AppState.events.tryEmit(MeshEvent.MessageReceived(msg))
                MeshLog.add("MSG from $name ($hopsAway hop(s)): $text")
            }

            PacketType.MEET -> {
                val lat = b.lat ?: return
                val lon = b.lon ?: return
                val original = b.refMsgId ?: h.msgId   // a resend carries the first send's msgId
                if (AppState.meetPoints.value.none { it.msgId == original }) {
                    val point = MeetPoint(
                        senderId = b.senderId,
                        label = b.text ?: "Meet here",
                        position = GeoPoint(lat, lon),
                        timestamp = b.timestamp,
                        msgId = original,
                        meetAt = b.meetAt,
                    )
                    AppState.meetPoints.update { it + point }
                    AppState.events.tryEmit(MeshEvent.MeetReceived(name, point))
                    MeshLog.add("MEET from $name: ${point.label}")
                }
                // Answer every copy: a resend means the sender didn't get our earlier ACK.
                scope.launch { answer(original, myAnswers[original] ?: "seen") }
            }

            PacketType.ACK -> {
                val ref = b.refMsgId ?: return
                val status = b.text ?: return
                AppState.acks.update { all ->
                    val forRef = all[ref] ?: emptyMap()
                    if (forRef[b.senderId] == "coming" && status == "seen") all   // never downgrade
                    else all + (ref to (forRef + (b.senderId to status)))
                }
                MeshLog.add("ACK from $name: $status")
            }

            PacketType.SOS -> {
                val lat = b.lat ?: return
                val lon = b.lon ?: return
                AppState.events.tryEmit(MeshEvent.SosReceived(name, GeoPoint(lat, lon)))
                MeshLog.add("SOS from $name ($hopsAway hop(s))")
            }
        }
    }

    private fun remember(bytes: ByteArray, h: PacketHeader, body: PacketBody?) {
        if (h.ttl <= 0) return
        val now = now()
        val type = body?.type
        val key: String
        val expiresAt: Long
        if (body != null && type == PacketType.LOC) {
            key = "loc:${body.senderId}"          // only the latest position per friend
            expiresAt = now + STORE_S
        } else {
            key = "id:${h.msgId}"                 // includes other groups' packets we can't read
            expiresAt = now + STORE_S
        }
        store.remove(key)
        store[key] = Stored(bytes, expiresAt)
        prune(now)
    }

    private fun prune(now: Long) {
        store.entries.removeAll { it.value.expiresAt < now }
        while (store.size > STORE_MAX) store.remove(store.keys.first())
    }

    private fun flushStoreTo(endpoint: String) {
        prune(now())
        if (store.isEmpty()) return
        store.values.forEach { transport.sendTo(endpoint, it.bytes) }
        MeshLog.add("sent ${store.size} stored packet(s) to a new neighbour")
    }

    private fun tagOf(key: ByteArray): Int {
        val cached = tagCache
        if (cached != null && cached.first.contentEquals(key)) return cached.second
        return GroupCrypto.groupTag(key).also { tagCache = key to it }
    }

    private fun drop(reason: String) {
        countDropped()
        MeshLog.add("dropped: $reason")
    }

    private fun countDropped() {
        AppState.meshStats.update { it.copy(dropped = it.dropped + 1) }
    }

    private fun now() = System.currentTimeMillis() / 1000

    companion object {
        private const val SEEN_MAX = 20_000        // ~160 KB; every group's packets pass through
        private const val SEEN_TTL_S = 1_200L      // >= MAX_AGE_S + MAX_FUTURE_S
        private const val STORE_S = 600L
        private const val STORE_MAX = 500
        private const val MAX_AGE_S = 900L
        private const val MAX_AGE_LOC_S = 3_600L
        private const val MAX_FUTURE_S = 300L
        private const val RELAY_JITTER_MS = 200L
        private const val DEFAULT_COLOR = 0xFF9E9E9E
    }
}
