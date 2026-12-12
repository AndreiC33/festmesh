package com.festmesh.mesh

import com.festmesh.crypto.OrganiserCrypto
import com.festmesh.map.Venue
import com.festmesh.map.distanceMeters
import com.festmesh.model.FestivalOffer
import com.festmesh.model.OfferKind
import com.festmesh.model.Packet
import com.festmesh.model.PacketHeader
import com.festmesh.state.AppState
import com.festmesh.state.Prefs
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.PrivateKey

/**
 * Festival offers and notices (model/Offer.kt), signed by the organisers. Owned by person A.
 * MAIN THREAD ONLY (called by the Router, MeshApi and the web server via the main thread).
 *
 * Wire: the normal 15-byte header with groupTag = TAG, then
 *   u16 json length | JSON (plaintext) | ECDSA P-256 signature over (header AAD | JSON)
 * JSON keys: k kind, ti title, tx text, pl placeId, r radiusM, sp sponsor, ts sentAt, until validUntil.
 * The header's version | msgId | groupTag are signed too, so a relay can't re-label an offer.
 */
object Offers {
    const val TAG = 0x4F464652                 // "OFFR"
    private const val TTL = 10
    private const val MIN_GAP_S = 30L          // at most one offer every 30 s from the control room
    private const val MAX_VALID_S = 2 * 3600L
    private const val LOG_KEEP_S = 24 * 3600L

    /** Organiser key: only on the control-room phone (from the control-room QR). */
    var organiserKey: PrivateKey? = null
        private set

    /** Every offer sent or received in the last 24 h, for the dashboard (/state). */
    val log = LinkedHashMap<Long, FestivalOffer>()
    private var lastSentAt = 0L

    fun loadSaved() {
        if (organiserKey != null) return
        val raw = Prefs.loadOrganiser() ?: return
        organiserKey = runCatching { OrganiserCrypto.privateKeyFromRaw(raw) }.getOrNull()
    }

    fun setKey(key: PrivateKey?) {
        organiserKey = key
        Prefs.saveOrganiser(key?.let { OrganiserCrypto.rawOf(it) })
    }

    /** Seconds until the control room may send the next offer (0 = now). */
    fun waitS(now: Long = now()): Long = maxOf(0L, MIN_GAP_S - (now - lastSentAt))

    /** Control-room phone only. Returns the offer id, or null (no key, too soon, empty title). */
    fun send(
        router: Router,
        kind: OfferKind,
        title: String,
        text: String,
        placeId: String?,
        radiusM: Int?,
        sponsor: String?,
        minutes: Int,
    ): Long? {
        val key = organiserKey ?: run { MeshLog.add("offer not sent: not the control-room phone"); return null }
        val now = now()
        if (waitS(now) > 0) { MeshLog.add("offer not sent: wait ${waitS(now)} s"); return null }
        val t = title.trim().take(40)
        if (t.isEmpty()) return null
        val tx = text.trim().take(140)
        val pl = placeId?.trim()?.take(40)?.takeIf { it.isNotEmpty() && it != "null" }
        val r = if (pl == null) null else radiusM?.coerceIn(20, 1000)
        val sp = sponsor?.trim()?.take(30)?.takeIf { it.isNotEmpty() && it != "null" }
        val until = now + minutes.coerceIn(1, (MAX_VALID_S / 60).toInt()) * 60L
        val json = JSONObject()
            .put("k", kind.name).put("ti", t).put("tx", tx)
            .put("ts", now).put("until", until)
            .apply { pl?.let { put("pl", it) }; r?.let { put("r", it) }; sp?.let { put("sp", it) } }
            .toString().encodeToByteArray()
        val id = router.sendBuilt(TAG, TTL, "offer \"$t\"") { header ->
            val sig = OrganiserCrypto.sign(key, PacketCodec.aad(header) + json)
            ByteBuffer.allocate(2).putShort(json.size.toShort()).array() + json + sig
        }
        lastSentAt = now
        val offer = FestivalOffer(id, kind, t, tx, pl, r, sp, now, until)
        record(offer)
        show(offer)
        return id
    }

    /** Router: a packet with groupTag = TAG. Returns true to relay it, false to drop it. */
    fun onPacket(packet: Packet, h: PacketHeader, now: Long): Boolean {
        val data = packet.encryptedBody
        if (data.size < 2) return false
        val len = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        if (len <= 0 || 2 + len >= data.size) return false
        val json = data.copyOfRange(2, 2 + len)
        val sig = data.copyOfRange(2 + len, data.size)
        if (!OrganiserCrypto.verify(PacketCodec.aad(h) + json, sig)) {
            MeshLog.add("dropped: offer with a bad signature")
            return false
        }
        val o = parse(json, h.msgId) ?: return false
        if (o.sentAt > now + 300 || o.validUntil <= now || o.validUntil - o.sentAt > MAX_VALID_S) return false
        if (o.id !in log) MeshLog.add("offer: ${o.title}")
        record(o)
        if (relevant(o)) show(o)
        return true
    }

    /** Every minute (Mesh.pruneLoop): expired offers off the screen, the log trimmed to 24 h. */
    fun prune(now: Long) {
        AppState.offers.update { list -> list.filter { it.validUntil > now } }
        log.entries.removeAll { it.value.sentAt < now - LOG_KEEP_S }
    }

    private fun parse(json: ByteArray, id: Long): FestivalOffer? = try {
        val o = JSONObject(json.decodeToString())
        FestivalOffer(
            id = id,
            kind = OfferKind.valueOf(o.getString("k")),
            title = o.getString("ti").take(40),
            text = o.optString("tx", "").take(140),
            placeId = if (o.has("pl")) o.getString("pl") else null,
            radiusM = if (o.has("r")) o.getInt("r") else null,
            sponsor = if (o.has("sp")) o.getString("sp").take(30) else null,
            sentAt = o.getLong("ts"),
            validUntil = o.getLong("until"),
        )
    } catch (e: Exception) {
        null
    }

    private fun record(o: FestivalOffer) {
        log[o.id] = o
        while (log.size > 500) log.remove(log.keys.first())
    }

    /** With an area: only phones within radiusM of the place (phones without a position show it). */
    private fun relevant(o: FestivalOffer): Boolean {
        val placeId = o.placeId ?: return true
        val radius = o.radiusM ?: return true
        val me = AppState.myPosition.value ?: return true
        val place = Venue.loadedOrNull()?.landmarks?.firstOrNull { it.id == placeId } ?: return true
        return distanceMeters(me, place.position) <= radius
    }

    private fun show(o: FestivalOffer) {
        AppState.offers.update { list -> if (list.any { it.id == o.id }) list else listOf(o) + list }
    }

    private fun now() = System.currentTimeMillis() / 1000
}
