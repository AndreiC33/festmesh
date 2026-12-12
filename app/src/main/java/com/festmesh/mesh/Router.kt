package com.festmesh.mesh

import com.festmesh.model.PacketBody

/**
 * Controlled flooding with TTL + seen-cache (plan doc, "Mesh relay rules").
 *
 * On every packet received from the transport:
 *  1. msgId already in seen-cache (LRU ~5,000 ids, 10 min expiry) -> drop
 *  2. add msgId to seen-cache
 *  3. groupTag matches my group -> decrypt, apply to AppState
 *     (newer timestamp wins for positions; AppState.events.tryEmit(...) for HERE / MEET / SOS)
 *  4. ttl > 0 -> ttl - 1, hops + 1, forward to all neighbours except the sender,
 *     after a random 0-200 ms delay
 *  5. store-and-forward: keep latest LOC per sender + unexpired HERE/MSG/MEET (10 min);
 *     send that queue to every NEW neighbour
 *
 * Own location: every 30 s, or right away after moving > 15 m (only if live sharing is on).
 * HERE: max one per person every 10 s.
 */
class Router(private val transport: MeshTransport) {

    fun start(myName: String) {
        transport.start(myName) { from, bytes -> onBytes(from, bytes) }
    }

    /** Called by the UI / location code to send something of ours. */
    fun sendOwn(body: PacketBody) {
        // TODO (mesh): encrypt with GroupCrypto, build header (new msgId, Ttl.forType), add to seen-cache, transport.send
    }

    private fun onBytes(from: String, bytes: ByteArray) {
        // TODO (mesh): steps 1-5 above
    }
}
