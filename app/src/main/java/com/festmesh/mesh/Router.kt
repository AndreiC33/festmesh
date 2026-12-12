package com.festmesh.mesh

import com.festmesh.crypto.GroupCrypto
import com.festmesh.crypto.StaffCrypto
import com.festmesh.model.AckStatus
import com.festmesh.model.ChatMessage
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.model.MeetPoint
import com.festmesh.model.MeshEvent
import com.festmesh.model.Packet
import com.festmesh.model.PacketBody
import com.festmesh.model.PacketHeader
import com.festmesh.model.PacketType
import com.festmesh.model.SosAlert
import com.festmesh.model.SosStatus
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
 *
 * Staff SOS (groupTag = StaffCrypto.SOS_TAG) and receipts (RECEIPT_TAG) are relayed by every phone,
 * whatever its crew. Staff phones open the SOS (a forged one is dropped, not relayed) and answer
 * DELIVERED; the sender (and other staff) read the receipts with the per-SOS receipt key.
 */
class Router(
    private val transport: MeshTransport,
    private val scope: CoroutineScope,
) {
    /** priority = my crew's packets (I could read them) and staff SOS / receipts. seq = store order. */
    private class Stored(val bytes: ByteArray, val expiresAt: Long, val priority: Boolean, val seq: Long)
    private var storeSeq = 0L
    /** Phone (by name) -> store seq it has everything up to, and when. */
    private class Flushed(val seq: Long, val at: Long)
    private val lastFlush = LinkedHashMap<String, Flushed>()

    /** Re-inserting moves the entry to the end, so the cache always forgets the OLDEST first. */
    private fun markSeen(id: Long, at: Long) {
        seen.remove(id)
        seen[id] = at
    }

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
        val ttl = if (body.type == PacketType.LOC) locTtl() else Ttl.forType(body.type)
        val header = newHeader(ttl, tagOf(group.key))
        val encrypted = GroupCrypto.encrypt(group.key, PacketCodec.encodeBody(body), PacketCodec.aad(header))
        flood(header, encrypted, body, body.type.name)
        return header.msgId
    }

    /**
     * Location packets go fewer hops in a crowd (relays can't tell a LOC from a chat message, so the
     * sender decides). Phones seen nearby: < 8 -> 6 hops (Ttl.forType), 8-19 -> 4, 20+ -> 3.
     * Simulator, 200k phones: TTL 6 = ~150 packets/s per phone, 4 = ~19, 3 = ~7. Store-and-forward
     * still carries positions further as people walk. Chat, MEET and SOS keep their full TTL.
     */
    private fun locTtl(): Int {
        val nearby = ChainMode.peers.value.size
        return when {
            nearby >= 20 -> 3
            nearby >= 8 -> 4
            else -> Ttl.forType(PacketType.LOC)
        }
    }

    private fun newHeader(ttl: Int, groupTag: Int) = PacketHeader(
        version = PacketCodec.VERSION,
        msgId = Random.nextLong(),
        ttl = ttl,
        hops = 0,
        groupTag = groupTag,
    )

    private fun flood(header: PacketHeader, encrypted: ByteArray, body: PacketBody?, label: String) {
        val bytes = PacketCodec.toBytes(Packet(header, encrypted))
        markSeen(header.msgId, now())
        remember(bytes, header, body)
        transport.send(bytes)
        AppState.meshStats.update { it.copy(sent = it.sent + 1) }
        MeshLog.add("sent $label (${bytes.size} B) to ${transport.neighbours.value.size} neighbour(s)")
    }

    // ---- SOS to festival staff (crypto/StaffCrypto.kt) ----

    /** A packet whose body needs its own header first (e.g. signed over the header). Returns its msgId. */
    fun sendBuilt(groupTag: Int, ttl: Int, label: String, build: (PacketHeader) -> ByteArray): Long {
        val header = newHeader(ttl, groupTag)
        flood(header, build(header), null, label)
        return header.msgId
    }

    /** My SOS (or a re-send: body.refMsgId = first msgId, same [out]) to the staff key. Returns its msgId. */
    fun sendStaffSos(body: PacketBody, out: StaffCrypto.Outgoing): Long {
        val header = newHeader(STAFF_TTL, StaffCrypto.SOS_TAG)
        val sealed = StaffCrypto.sealSos(out, PacketCodec.encodeBody(body), PacketCodec.aad(header))
        flood(header, sealed, null, "staff SOS")
        return header.msgId
    }

    /** Staff side: DELIVERED / COMING receipt for an SOS this phone could read. */
    fun sendReceipt(sosMsgId: Long, status: SosStatus) {
        val keys = Staff.received[sosMsgId] ?: return
        val body = Mesh.body(PacketType.ACK, text = status.name, refMsgId = sosMsgId).copy(senderName = Staff.name)
        val header = newHeader(STAFF_TTL, StaffCrypto.RECEIPT_TAG)
        flood(header, StaffCrypto.sealReceipt(keys, PacketCodec.encodeBody(body), PacketCodec.aad(header)), null, "receipt $status")
    }

    /** Staff side: "on my way", sent 3 times 1 min apart so it gets through a patchy mesh. */
    fun sendComing(sosMsgId: Long) {
        scope.launch {
            repeat(3) { i ->
                if (i > 0) delay(60_000)
                sendReceipt(sosMsgId, SosStatus.COMING)
            }
        }
    }

    /** Returns true to keep relaying it. */
    private fun onStaffSos(packet: Packet, h: PacketHeader, now: Long): Boolean {
        val key = Staff.privateKey ?: return true            // not staff: can't read it, just pass it on
        val opened = StaffCrypto.openSos(key, packet.encryptedBody, PacketCodec.aad(h))
        val body = opened?.second?.let { PacketCodec.decodeBody(it) }
        if (opened == null || body == null || body.type != PacketType.SOS) {
            drop("staff SOS failed authentication (not for the staff key, or tampered)")
            return false
        }
        if (!isFresh(body, now)) {
            drop("staff SOS too old, or the sender's clock is off")
            return false
        }
        if (body.senderId == Prefs.senderId()) return true
        val lat = body.lat ?: return true
        val lon = body.lon ?: return true
        // The SOS id comes from its one-time key, never from the clear header or refMsgId: a forged
        // "re-send" with someone else's msgId but its own key becomes a separate alert, it can't move
        // or take over the real one (and the real person's receipts keep their key).
        val original = opened.first.id
        Staff.rememberReceived(original, opened.first, body.timestamp)
        val name = body.senderName ?: "Someone"
        val pos = GeoPoint(lat, lon)
        val hopsAway = h.hops + 1
        val existing = AppState.sosAlerts.value.firstOrNull { it.msgId == original }
        if (existing == null) {
            val alert = SosAlert(original, name, pos, body.timestamp, hopsAway, SosStatus.DELIVERED, body.accuracyM, body.battery)
            AppState.sosAlerts.update { listOf(alert) + it }
            // No MeshEvent here: B's Notifier alarms on every new sosAlerts entry.
            MeshLog.add("STAFF: SOS from $name ($hopsAway hop(s))")
        } else if (body.timestamp > existing.timestamp) {
            AppState.sosAlerts.update { list ->
                list.map {
                    if (it.msgId != original) it
                    else it.copy(position = pos, timestamp = body.timestamp, hops = hopsAway, accuracyM = body.accuracyM, battery = body.battery)
                }
            }
            MeshLog.add("STAFF: SOS update from $name")
        }
        // Answer every copy: a re-send means the sender hasn't heard back yet.
        val status = if (original in Staff.answered) SosStatus.COMING else SosStatus.DELIVERED
        scope.launch { sendReceipt(original, status) }
        return true                                           // other staff phones should see it too
    }

    /** Receipts are always relayed; here we only check whether one is for us. */
    private fun onReceipt(packet: Packet, h: PacketHeader, now: Long) {
        val aad = PacketCodec.aad(h)
        for ((sosId, out) in Staff.outgoing) {               // receipts for my own SOS
            val body = StaffCrypto.openReceipt(out.keys, packet.encryptedBody, aad)?.let { PacketCodec.decodeBody(it) } ?: continue
            if (body.refMsgId != out.keys.id || !isFresh(body, now)) return
            val status = body.text?.let { t -> SosStatus.values().firstOrNull { it.name == t } } ?: return
            val mine = AppState.mySos.value
            if (mine != null && mine.msgId == sosId && status.ordinal > mine.status.ordinal) {
                AppState.mySos.value = mine.copy(status = status)
                MeshLog.add("SOS receipt: $status from ${body.senderName ?: "staff"} (${h.hops + 1} hop(s))")
            }
            return
        }
        for ((sosId, keys) in Staff.received) {               // another staff phone answering an SOS I have
            val body = StaffCrypto.openReceipt(keys, packet.encryptedBody, aad)?.let { PacketCodec.decodeBody(it) } ?: continue
            if (body.refMsgId != sosId || body.senderId == Prefs.senderId() || body.text != SosStatus.COMING.name) return
            AppState.sosAlerts.update { list ->
                list.map { if (it.msgId == sosId && it.status != SosStatus.COMING) it.copy(status = SosStatus.COMING) else it }
            }
            Staff.noteComing(sosId)
            MeshLog.add("STAFF: ${body.senderName ?: "another staff phone"} is on the way")
            return
        }
    }

    private fun onBytes(from: String, bytes: ByteArray) {
        if (bytes.isNotEmpty() && bytes[0] == CrowdMesh.MAGIC) {   // crowd sketch from a direct neighbour
            CrowdMesh.onGossip(bytes)
            return
        }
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
        markSeen(h.msgId, now)

        var body: PacketBody? = null
        val group = AppState.group.value
        if (h.groupTag == StaffCrypto.SOS_TAG) {
            if (!onStaffSos(packet, h, now)) return
        } else if (h.groupTag == StaffCrypto.RECEIPT_TAG) {
            onReceipt(packet, h, now)
        } else if (h.groupTag == Offers.TAG) {
            if (!Offers.onPacket(packet, h, now)) { countDropped(); return }   // forged or expired: not relayed
        } else if (group != null && h.groupTag == tagOf(group.key)) {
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

    /** Crew SOS already alarmed (first msgId), so the re-sends don't ring again. */
    private val crewSosSeen = LinkedHashSet<Long>()

    /** My answers to meet points: original MEET msgId -> "seen" / "coming". */
    private val myAnswers = mutableMapOf<Long, String>()

    /** Sends an ACK for a MEET (or SOS). "coming" is never downgraded to "seen". */
    fun answer(refMsgId: Long, status: String) {
        val current = myAnswers[refMsgId]
        val newStatus = if (current == AckStatus.COMING) AckStatus.COMING else status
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
                scope.launch { answer(original, myAnswers[original] ?: AckStatus.SEEN) }
            }

            PacketType.ACK -> {
                val ref = b.refMsgId ?: return
                val status = b.text ?: return
                AppState.acks.update { all ->
                    val forRef = all[ref] ?: emptyMap()
                    if (forRef[b.senderId] == AckStatus.COMING && status == AckStatus.SEEN) all   // never downgrade
                    else all + (ref to (forRef + (b.senderId to status)))
                }
                MeshLog.add("ACK from $name: $status")
            }

            PacketType.SOS -> {
                val lat = b.lat ?: return
                val lon = b.lon ?: return
                val original = b.refMsgId ?: h.msgId              // re-sends carry the first msgId
                if (!crewSosSeen.add(original)) return
                if (crewSosSeen.size > 500) crewSosSeen.remove(crewSosSeen.first())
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
        val priority = body != null || h.groupTag == StaffCrypto.SOS_TAG || h.groupTag == StaffCrypto.RECEIPT_TAG ||
            h.groupTag == Offers.TAG
        store[key] = Stored(bytes, expiresAt, priority, ++storeSeq)
        prune(now)
    }

    private fun prune(now: Long) {
        store.entries.removeAll { it.value.expiresAt < now }
        while (store.size > STORE_MAX) store.remove(store.keys.first())
    }

    /**
     * A neighbour that (re)connects gets only what it doesn't have yet: everything stored since our
     * last flush to that phone (by name, so a new endpoint id after a reconnect still matches).
     * A message sent during a short drop arrives as soon as the link is back; a phone we haven't
     * flushed to for STORE_S gets the whole store again. Of that, my crew's packets and staff SOS /
     * receipts all go; other crews' packets only the newest FOREIGN_FLUSH (neighbours change every
     * few seconds in a crowd).
     */
    private fun flushStoreTo(endpoint: String) {
        val now = now()
        prune(now)
        val who = transport.nameOf(endpoint) ?: endpoint
        val prev = lastFlush.remove(who)?.takeIf { now - it.at < STORE_S }
        lastFlush[who] = Flushed(storeSeq, now)
        while (lastFlush.size > 500) lastFlush.remove(lastFlush.keys.first())
        val fresh = store.values.filter { it.seq > (prev?.seq ?: 0L) }
        if (fresh.isEmpty()) return
        val mine = fresh.filter { it.priority }
        val foreign = fresh.filter { !it.priority }.takeLast(FOREIGN_FLUSH)
        (mine + foreign).forEach { transport.sendTo(endpoint, it.bytes) }
        MeshLog.add("sent ${mine.size} + ${foreign.size} stored packet(s) to ${who.substringBefore('#')}${if (prev != null) " (new since last time)" else ""}")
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
        private const val SEEN_MAX = 50_000        // a few MB at most; every group's packets pass through
        private const val FOREIGN_FLUSH = 50
        private const val SEEN_TTL_S = 1_200L      // >= MAX_AGE_S + MAX_FUTURE_S
        private const val STORE_S = 600L
        private const val STORE_MAX = 500
        private const val MAX_AGE_S = 900L
        private const val MAX_AGE_LOC_S = 3_600L
        private const val MAX_FUTURE_S = 300L
        private const val RELAY_JITTER_MS = 200L
        private const val STAFF_TTL = 16           // staff may be further away than friends
        private const val DEFAULT_COLOR = 0xFF9E9E9E
    }
}
