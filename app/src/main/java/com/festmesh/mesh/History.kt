package com.festmesh.mesh

import android.content.Context
import com.festmesh.map.Venue
import com.festmesh.map.zoneOf
import com.festmesh.state.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The staff phone's day log for the organiser dashboard. Owned by person A.
 *
 * While the staff web server runs, one snapshot a minute is appended to history.jsonl in the app's
 * private files (it survives app restarts; lines older than 24 h are dropped at start). The
 * dashboard reads it with GET /history?since=<unix s> (pair code), so it has the whole day even if
 * the laptop joined late or the tab was closed. Same shape as the dashboard plan's snapshot:
 *
 *  { "t": 1783000000, "source": "mesh", "siteTotal": 41200 | null,
 *    "places": [ { "placeId": "loc-B", "people": 1800, "updatedAt": 1782999970 } ],
 *    "sos": [ { "msgId": "...", "placeId": "loc-B" | null, "sentAt", "receivedAt", "comingAt", "hops", "status" } ],
 *    "offers": [ { "id": "...", "kind", "title", "placeId", "sentAt", "validUntil" } ],   // active ones
 *    "mesh": { "neighbours": 4, "sent": 120, "relayed": 900, "dropped": 3, "oldestPlaceAgeS": 90 } }
 *
 * Only anonymous counts, SOS calls staff already see, and offers the festival sent: no names of
 * festival-goers beyond what an SOS carries (its sender's chosen display name is left out here).
 */
class History(private val context: Context) {
    private val file = File(context.filesDir, "history.jsonl")
    private var job: Job? = null

    fun start(scope: CoroutineScope) {
        if (job != null) return
        job = scope.launch(Dispatchers.IO) {
            trim()
            while (isActive) {
                val line = withContext(Dispatchers.Main) { snapshot().toString() }
                synchronized(this@History) { file.appendText(line + "\n") }
                delay(EVERY_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /** JSON array of snapshots with t >= since (at most MAX_LINES, newest kept). IO thread. */
    fun read(since: Long): String {
        val lines = synchronized(this) { if (file.exists()) file.readLines() else emptyList() }
        val picked = lines.asSequence()
            .filter { it.isNotBlank() }
            .filter { line -> tOf(line)?.let { it >= since } ?: false }
            .toList()
            .takeLast(MAX_LINES)
        return picked.joinToString(",", "[", "]")
    }

    /** Main thread: the current state as one snapshot. */
    private fun snapshot(): JSONObject {
        val now = System.currentTimeMillis() / 1000
        val venue = Venue.loadedOrNull()
        val crowd = AppState.crowd.value.values
        val places = JSONArray()
        crowd.sortedByDescending { it.phones }.forEach { c ->
            places.put(JSONObject().put("placeId", c.placeId).put("people", c.phones).put("updatedAt", c.updatedAt))
        }
        val sos = JSONArray()
        AppState.sosAlerts.value.forEach { a ->
            sos.put(
                JSONObject()
                    .put("msgId", a.msgId.toString())
                    .put("placeId", venue?.zoneOf(a.position)?.id ?: JSONObject.NULL)
                    .put("sentAt", Staff.sentAt[a.msgId] ?: a.timestamp)
                    .put("receivedAt", Staff.receivedAt[a.msgId] ?: JSONObject.NULL)
                    .put("comingAt", Staff.comingAt[a.msgId] ?: JSONObject.NULL)
                    .put("hops", a.hops)
                    .put("status", a.status.name),
            )
        }
        val offers = JSONArray()
        Offers.log.values.filter { it.validUntil > now }.forEach { o ->
            offers.put(
                JSONObject().put("id", o.id.toString()).put("kind", o.kind.name).put("title", o.title)
                    .put("placeId", o.placeId ?: JSONObject.NULL).put("sentAt", o.sentAt).put("validUntil", o.validUntil),
            )
        }
        val stats = AppState.meshStats.value
        val oldest = crowd.minOfOrNull { it.updatedAt }?.let { now - it }
        return JSONObject()
            .put("t", now)
            .put("source", "mesh")
            .put("siteTotal", CrowdMesh.siteTotal.value ?: JSONObject.NULL)
            .put("places", places)
            .put("sos", sos)
            .put("offers", offers)
            .put(
                "mesh",
                JSONObject().put("neighbours", stats.neighbours).put("sent", stats.sent)
                    .put("relayed", stats.relayed).put("dropped", stats.dropped)
                    .put("oldestPlaceAgeS", oldest ?: JSONObject.NULL),
            )
    }

    /** Drops lines older than 24 h (once at start, so the file stays small). */
    private fun trim() {
        synchronized(this) {
            if (!file.exists()) return
            val cutoff = System.currentTimeMillis() / 1000 - KEEP_S
            val keep = file.readLines().filter { line -> tOf(line)?.let { it >= cutoff } ?: false }
            file.writeText(if (keep.isEmpty()) "" else keep.joinToString("\n", postfix = "\n"))
        }
    }

    private fun tOf(line: String): Long? = T_REGEX.find(line)?.groupValues?.get(1)?.toLongOrNull()

    companion object {
        private const val EVERY_MS = 60_000L
        private const val KEEP_S = 24 * 3600L
        private const val MAX_LINES = 1_440
        private val T_REGEX = Regex("^\\{\"t\":(\\d+)")
    }
}
