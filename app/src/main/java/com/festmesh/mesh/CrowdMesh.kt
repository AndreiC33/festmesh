package com.festmesh.mesh

import android.content.Context
import com.festmesh.map.Venue
import com.festmesh.map.zoneIndex
import com.festmesh.map.zoneOf
import com.festmesh.model.CrowdProtocol
import com.festmesh.model.LiveSharing
import com.festmesh.model.PlaceCrowd
import com.festmesh.state.AppState
import com.festmesh.ui.model.Crowds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.nio.ByteBuffer
import java.security.SecureRandom
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Anonymous crowd counts per place (protocol in model/Crowd.kt). Owned by person A. MAIN THREAD ONLY.
 *
 *  - A random 64-bit id per 10-min epoch, from SecureRandom: never tied to name, senderId, keys or device.
 *  - Every 30 s: add my id to the HyperLogLog of my own zone (Venue.zoneOf), but only while I share my
 *    location (live sharing OFF = I'm not counted either); then send all my merged sketches to my
 *    DIRECT neighbours (no TTL, no flooding). Merging is a register-wise max, so re-sending my merged
 *    state spreads everyone's counts without counting anyone twice.
 *  - Sketches kept for epochs current-1 .. current+1 (a neighbour's clock may be a bit ahead);
 *    estimate = HLL of (previous ∪ current), so counts don't drop when an epoch turns over.
 *  - Abuse: register values above MAX_RANK are ignored (impossible at festival scale), and every
 *    estimate is capped at 3x the place's typical capacity.
 *  - Site total: zone index 255 (no landmark has it) is "on site": every counted phone adds itself
 *    there too, wherever it is, so [siteTotal] counts the people between places as well.
 *
 * Wire (plaintext, its own first byte so the Router hands it here instead of decoding a packet):
 *   MAGIC u8 | epochCount u8 | per epoch: epoch u32 | zoneCount u8 |
 *   per zone: zoneIndex u8 | 64 registers x 6 bits = 48 B          (49 B per zone)
 */
object CrowdMesh {
    const val MAGIC: Byte = 0xC5.toByte()
    private const val M = CrowdProtocol.HLL_REGISTERS          // 64 -> 6 index bits
    private const val PACKED = M * 6 / 8                       // 48 bytes
    private const val MAX_RANK = 20
    private const val EVERY_MS = 30_000L
    private const val SITE_ZONE = 255

    /** Estimated FestMesh phones on the whole site (previous ∪ current epoch); null = no data yet. */
    val siteTotal = MutableStateFlow<Int?>(null)

    /** epoch -> zoneIndex -> registers */
    private val sketches = HashMap<Long, HashMap<Int, ByteArray>>()
    /** zoneIndex -> unix seconds of the newest data merged for it */
    private val lastMerged = HashMap<Int, Long>()
    private val rng = SecureRandom()
    private var myEpoch = -1L
    private var myId = 0L
    private var prefs: android.content.SharedPreferences? = null

    /** Runs while the mesh runs (Mesh.start launches it). */
    suspend fun loop(context: Context, transport: MeshTransport) {
        // The anonymous id of the current epoch survives an app restart (otherwise every restart
        // would be counted as one more phone for up to 20 min). Still random, still re-rolled every epoch.
        prefs = context.applicationContext.getSharedPreferences("festmesh_crowd", Context.MODE_PRIVATE)
        prefs?.let { p -> myEpoch = p.getLong("epoch", -1L); myId = p.getLong("id", 0L) }
        val venue = runCatching { Venue.cached(context) }.getOrNull()
        if (venue == null) {
            MeshLog.add("crowd: can't load venue.json, crowd counts off")
            return
        }
        while (true) {
            delay(EVERY_MS)
            val epoch = epochNow()
            prune(epoch)
            addMyself(venue, epoch)
            if (transport.neighbours.value.isNotEmpty()) encode(epoch)?.let { transport.send(it) }
            publish(venue, epoch)
        }
    }

    /** Called by the Router for packets starting with MAGIC. Bad input is ignored. */
    fun onGossip(bytes: ByteArray) {
        val epochNow = epochNow()
        try {
            val b = ByteBuffer.wrap(bytes)
            b.get()                                            // MAGIC
            repeat(b.get().toInt() and 0xFF) {
                val epoch = b.int.toLong() and 0xFFFFFFFFL
                val zones = b.get().toInt() and 0xFF
                val keep = epoch in (epochNow - 1)..(epochNow + 1)
                repeat(zones) {
                    val zone = b.get().toInt() and 0xFF
                    val packed = ByteArray(PACKED).also { b.get(it) }
                    if (keep) merge(epoch, zone, unpack(packed))
                }
            }
        } catch (e: Exception) {
            // truncated or garbage: whatever merged before the error is still valid HLL data
        }
    }

    private fun addMyself(venue: Venue, epoch: Long) {
        if (AppState.liveSharing.value == LiveSharing.OFF) return
        if (epoch != myEpoch) {
            myEpoch = epoch; myId = rng.nextLong()
            prefs?.edit()?.putLong("epoch", epoch)?.putLong("id", myId)?.apply()
        }
        val h = mix(myId)
        val reg = ByteArray(M)
        reg[(h and (M - 1).toLong()).toInt()] = rank(h ushr 6).toByte()
        merge(epoch, SITE_ZONE, reg)                          // on site, wherever I am
        val pos = AppState.myPosition.value ?: return
        val zone = venue.zoneOf(pos)?.let { venue.zoneIndex(it) } ?: return
        if (zone !in 0 until SITE_ZONE) return
        merge(epoch, zone, reg)
    }

    private fun merge(epoch: Long, zone: Int, incoming: ByteArray) {
        val mine = sketches.getOrPut(epoch) { HashMap() }.getOrPut(zone) { ByteArray(M) }
        var any = false
        for (j in 0 until M) {
            val v = incoming[j].toInt()
            if (v !in 1..MAX_RANK) continue
            any = true
            if (v > mine[j]) mine[j] = v.toByte()
        }
        if (any) lastMerged[zone] = System.currentTimeMillis() / 1000   // fresh data, even if it changed nothing
    }

    private fun union(zone: Int, epoch: Long): ByteArray {
        val u = ByteArray(M)
        for (e in listOf(epoch - 1, epoch)) sketches[e]?.get(zone)?.let { r ->
            for (j in 0 until M) if (r[j] > u[j]) u[j] = r[j]
        }
        return u
    }

    private fun publish(venue: Venue, epoch: Long) {
        siteTotal.value = estimate(union(SITE_ZONE, epoch)).takeIf { it > 0 }
        if (AppState.fakeFriends.value) return                // B's demo numbers own AppState.crowd then
        val zones = (sketches[epoch - 1]?.keys.orEmpty() + sketches[epoch]?.keys.orEmpty()) - SITE_ZONE
        val out = HashMap<String, PlaceCrowd>()
        for (zone in zones) {
            val lm = venue.landmarks.getOrNull(zone) ?: continue
            val union = union(zone, epoch)
            val phones = minOf(estimate(union), 3 * Crowds.capacity(lm.type))
            if (phones > 0) out[lm.id] = PlaceCrowd(lm.id, phones, lastMerged[zone] ?: 0L)
        }
        AppState.crowd.value = out
    }

    private fun encode(epoch: Long): ByteArray? {
        val epochs = sketches.keys.filter { it >= epoch - 1 }.sorted()
            .map { it to sketches[it]!!.entries.filter { (z, r) -> z in 0..255 && r.any { v -> v > 0 } } }
            .filter { it.second.isNotEmpty() }
        if (epochs.isEmpty()) return null
        var size = 2
        for ((_, zones) in epochs) size += 5 + minOf(zones.size, 255) * (1 + PACKED)
        val b = ByteBuffer.allocate(size).put(MAGIC).put(epochs.size.toByte())
        for ((e, zones) in epochs) {
            val list = zones.take(255)
            b.putInt(e.toInt()).put(list.size.toByte())
            for ((z, r) in list) b.put(z.toByte()).put(pack(r))
        }
        return b.array()
    }

    private fun prune(epoch: Long) {
        sketches.keys.removeAll { it < epoch - 1 || it > epoch + 1 }
        val live = sketches.values.flatMap { it.keys }.toSet()
        lastMerged.keys.retainAll(live)
    }

    /** Standard HyperLogLog estimate with the small-range (linear counting) correction. */
    private fun estimate(reg: ByteArray): Int {
        var sum = 0.0
        var zeros = 0
        for (v in reg) { sum += 2.0.pow(-v.toInt()); if (v.toInt() == 0) zeros++ }
        if (zeros == M) return 0
        val alpha = 0.709                                     // for m = 64
        var e = alpha * M * M / sum
        if (e <= 2.5 * M && zeros > 0) e = M * ln(M.toDouble() / zeros)
        return e.roundToInt()
    }

    /** Position of the lowest 1-bit in the remaining 58 bits, from 1 (capped at 59). */
    private fun rank(w: Long): Int = if (w == 0L) 59 else minOf(59, java.lang.Long.numberOfTrailingZeros(w) + 1)

    /** SplitMix64 finaliser: spreads the bits of the id evenly. */
    private fun mix(x: Long): Long {
        var z = x + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    private fun pack(reg: ByteArray): ByteArray {
        val out = ByteArray(PACKED)
        for (j in 0 until M) {
            val v = reg[j].toInt() and 0x3F
            val bit = j * 6
            val byte = bit / 8
            val shift = bit % 8
            out[byte] = (out[byte].toInt() or (v shl shift)).toByte()
            if (shift > 2) out[byte + 1] = (out[byte + 1].toInt() or (v ushr (8 - shift))).toByte()
        }
        return out
    }

    private fun unpack(p: ByteArray): ByteArray {
        val reg = ByteArray(M)
        for (j in 0 until M) {
            val bit = j * 6
            val byte = bit / 8
            val shift = bit % 8
            var v = (p[byte].toInt() and 0xFF) ushr shift
            if (shift > 2) v = v or ((p[byte + 1].toInt() and 0xFF) shl (8 - shift))
            reg[j] = (v and 0x3F).toByte()
        }
        return reg
    }

    private fun epochNow() = System.currentTimeMillis() / 1000 / CrowdProtocol.EPOCH_S
}
