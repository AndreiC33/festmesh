package com.festmesh.mesh

import android.content.Context
import com.festmesh.map.Venue
import com.festmesh.map.zoneOf
import com.festmesh.model.GeoPoint
import com.festmesh.model.StaffServer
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
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The staff phone's control-room server (spec in model/Sos.kt). Owned by person A.
 * Plain sockets, no library. Runs only while AppState.staffMode is true (Mesh starts / stops it).
 *
 *  GET  /                    assets/control/index.html (a small built-in page if B's page isn't there yet)
 *  GET  /<file>              assets/control/<file>
 *  GET  /state               JSON              (X-Pair-Code header)
 *  POST /sos/<msgId>/coming  answer an SOS     (X-Pair-Code header)
 *  GET  /history?since=<s>   the day's snapshots, one a minute (X-Pair-Code header; mesh/History.kt)
 *
 * No CORS headers, so other websites can't read it from a browser. A wrong code 10 times in a row
 * locks the API for 60 s FOR THAT CLIENT IP, so the 6-digit code can't be guessed quickly and one
 * device on the Wi-Fi can't lock the control room out. Plain HTTP: demo it on the staff phone's own
 * WPA2 hotspot, not on a shared network (anyone sniffing a shared Wi-Fi could read the code).
 */
class StaffWebServer(private val context: Context) {
    private var job: Job? = null
    private val history = History(context)                // one snapshot a minute for the dashboard
    private var socket: ServerSocket? = null
    private val lock = Any()
    private class Strikes(var failures: Int = 0, var lockedUntil: Long = 0L)
    private val strikes = HashMap<String, Strikes>()      // per client IP

    fun start(scope: CoroutineScope) {
        if (job != null) return
        val code = (SecureRandom().nextInt(900_000) + 100_000).toString()
        history.start(scope)
        job = scope.launch(Dispatchers.IO) {
            val ss = try {
                ServerSocket().apply {
                    reuseAddress = true                     // after Restart mesh the old port may linger
                    bind(InetSocketAddress(PORT))
                }
            } catch (e: IOException) {
                withContext(Dispatchers.Main) { MeshLog.add("staff server: can't open port $PORT (${e.message})") }
                return@launch
            }
            socket = ss
            publish(code)
            withContext(Dispatchers.Main) {
                MeshLog.add("staff server on ${AppState.staffServer.value?.url ?: "port $PORT (no Wi-Fi address yet)"}")
            }
            launch {                    // Wi-Fi / hotspot can change: keep the address fresh
                while (isActive) {
                    delay(10_000)
                    publish(code)
                }
            }
            while (isActive) {
                val client = try { ss.accept() } catch (e: IOException) { break }   // closed by stop()
                launch { handle(client, code) }
            }
        }
    }

    fun stop() {
        history.stop()
        job?.cancel()
        job = null
        try { socket?.close() } catch (_: IOException) {}
        socket = null
        AppState.staffServer.value = null
    }

    private fun publish(code: String) {
        val ip = wifiAddress()
        AppState.staffServer.value = StaffServer(ip?.let { "http://$it:$PORT" }, code)
    }

    private suspend fun handle(client: Socket, code: String) {
        try {
            client.use { s ->
                s.soTimeout = 5_000
                val input = s.getInputStream()
                val requestLine = readLine(input) ?: return
                val headers = HashMap<String, String>()
                while (headers.size < 50) {
                    val line = readLine(input) ?: break
                    if (line.isEmpty()) break
                    val i = line.indexOf(':')
                    if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
                }
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore('?')
                val query = parts[1].substringAfter('?', "")
                val out = s.getOutputStream()
                val ip = s.inetAddress?.hostAddress ?: "?"
                val sos = SOS_COMING.matchEntire(path)
                when {
                    path == "/state" && method == "GET" ->
                        if (authorized(headers, code, out, ip)) {
                            val json = withContext(Dispatchers.Main) { stateJson() }
                            respond(out, 200, "application/json", json.encodeToByteArray())
                        }
                    sos != null && method == "POST" ->
                        if (authorized(headers, code, out, ip)) {
                            val id = sos.groupValues[1].toLongOrNull()
                            val known = id != null && withContext(Dispatchers.Main) {
                                AppState.sosAlerts.value.any { it.msgId == id }.also { if (it) MeshApi.answerSos(id!!) }
                            }
                            if (known) respond(out, 200, "application/json", """{"ok":true}""".encodeToByteArray())
                            else respond(out, 404, "application/json", """{"error":"unknown SOS"}""".encodeToByteArray())
                        }
                    path == "/history" && method == "GET" ->
                        if (authorized(headers, code, out, ip)) {
                            val since = Regex("(?:^|&)since=(\\d+)").find(query)?.groupValues?.get(1)?.toLongOrNull()
                                ?: (System.currentTimeMillis() / 1000 - 24 * 3600)
                            respond(out, 200, "application/json", history.read(since).encodeToByteArray())
                        }
                    path == "/offer" && method == "POST" ->
                        if (authorized(headers, code, out, ip)) postOffer(input, headers, out)
                    method == "GET" -> serveAsset(out, path)
                    else -> respond(out, 405, "text/plain", "method not allowed".encodeToByteArray())
                }
            }
        } catch (_: IOException) {
            // client went away; nothing to do
        }
    }

    private fun authorized(headers: Map<String, String>, code: String, out: OutputStream, ip: String): Boolean {
        synchronized(lock) {
            val now = System.currentTimeMillis()
            if (strikes.size > 500) strikes.entries.removeAll { it.value.lockedUntil < now }
            val st = strikes.getOrPut(ip) { Strikes() }
            if (now < st.lockedUntil) {
                respond(out, 429, "application/json", """{"error":"too many wrong codes, wait a minute"}""".encodeToByteArray())
                return false
            }
            val given = headers["x-pair-code"].orEmpty().encodeToByteArray()
            if (MessageDigest.isEqual(given, code.encodeToByteArray())) {
                st.failures = 0
                return true
            }
            st.failures++
            if (st.failures >= 10) {
                st.failures = 0
                st.lockedUntil = now + 60_000
            }
            respond(out, 401, "application/json", """{"error":"wrong pair code"}""".encodeToByteArray())
            return false
        }
    }

    /** Main thread (reads Router-owned state consistently). */
    private fun stateJson(): String {
        val pos = AppState.myPosition.value
        val stats = AppState.meshStats.value
        val sos = JSONArray()
        AppState.sosAlerts.value.forEach { a ->
            sos.put(
                JSONObject()
                    .put("msgId", a.msgId.toString())
                    .put("fromName", a.fromName)
                    .put("lat", a.position.lat)
                    .put("lon", a.position.lon)
                    .put("accuracyM", a.accuracyM ?: JSONObject.NULL)
                    .put("battery", a.battery ?: JSONObject.NULL)
                    .put("timestamp", a.timestamp)
                    .put("hops", a.hops)
                    .put("status", a.status.name)
                    // for the organiser dashboard (add-only)
                    .put("placeId", placeOf(a.position) ?: JSONObject.NULL)
                    .put("sentAt", Staff.sentAt[a.msgId] ?: a.timestamp)
                    .put("receivedAt", Staff.receivedAt[a.msgId] ?: JSONObject.NULL)
                    .put("comingAt", Staff.comingAt[a.msgId] ?: JSONObject.NULL),
            )
        }
        return JSONObject()
            .put("now", System.currentTimeMillis() / 1000)
            .put(
                "staff",
                JSONObject()
                    .put("name", Staff.name)
                    .put("lat", pos?.lat ?: JSONObject.NULL)
                    .put("lon", pos?.lon ?: JSONObject.NULL)
                    .put("neighbours", stats.neighbours),
            )
            .put("mesh", JSONObject().put("sent", stats.sent).put("relayed", stats.relayed).put("dropped", stats.dropped))
            .put("sos", sos)
            .put("crowd", crowdJson())
            .put("siteTotal", CrowdMesh.siteTotal.value ?: JSONObject.NULL)
            .put("organiser", Offers.organiserKey != null)
            .put("offers", JSONArray().also { arr ->
                Offers.log.values.sortedByDescending { it.sentAt }.forEach { o ->
                    arr.put(
                        JSONObject()
                            .put("id", o.id.toString()).put("kind", o.kind.name)
                            .put("title", o.title).put("text", o.text)
                            .put("placeId", o.placeId ?: JSONObject.NULL).put("radiusM", o.radiusM ?: JSONObject.NULL)
                            .put("sponsor", o.sponsor ?: JSONObject.NULL)
                            .put("sentAt", o.sentAt).put("validUntil", o.validUntil),
                    )
                }
            })
            .toString()
    }

    /** POST /offer (spec in model/Offer.kt). Runs the send on the main thread. */
    private suspend fun postOffer(input: InputStream, headers: Map<String, String>, out: OutputStream) {
        fun err(status: Int, msg: String) =
            respond(out, status, "application/json", JSONObject().put("error", msg).toString().encodeToByteArray())
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        if (len !in 1..4096) { err(400, "body missing or too big"); return }
        val body = ByteArray(len)
        var read = 0
        while (read < len) { val n = input.read(body, read, len - read); if (n < 0) break; read += n }
        val o = try { JSONObject(body.decodeToString(0, read)) } catch (e: Exception) { null }
        val kind = o?.optString("kind", "OFFER")?.let { k -> com.festmesh.model.OfferKind.values().firstOrNull { it.name == k } }
        // JSON null must stay null (org.json's optString would turn it into the text "null")
        fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else optString(k, "").trim().ifEmpty { null }
        val title = o?.str("title").orEmpty()
        if (o == null || kind == null || title.isEmpty()) { err(400, "need kind OFFER or NOTICE and a title"); return }
        val result: Pair<Int, String> = withContext(Dispatchers.Main) {
            when {
                Offers.organiserKey == null -> 403 to "this phone has no organiser key (scan the control-room QR)"
                Offers.waitS() > 0 -> 429 to "wait ${Offers.waitS()} s between offers"
                else -> {
                    val id = MeshApi.sendOffer(
                        kind, title, o.str("text").orEmpty(),
                        placeId = o.str("placeId"),
                        radiusM = if (o.has("radiusM") && !o.isNull("radiusM")) o.optInt("radiusM") else null,
                        sponsor = o.str("sponsor"),
                        minutes = o.optInt("minutes", 15),
                    )
                    if (id != null) 200 to id.toString() else 503 to "mesh not running"
                }
            }
        }
        if (result.first == 200) {
            respond(out, 200, "application/json", JSONObject().put("ok", true).put("id", result.second).toString().encodeToByteArray())
        } else {
            err(result.first, result.second)
        }
    }

    /** The place an SOS counts towards (same zone rule as the crowd counts), or null between places. */
    private fun placeOf(p: GeoPoint): String? = Venue.loadedOrNull()?.zoneOf(p)?.id

    /** Anonymous crowd per place (CrowdMesh), add-only for the control page / dashboard log. */
    private fun crowdJson(): JSONArray {
        val venue = Venue.loadedOrNull()
        val arr = JSONArray()
        AppState.crowd.value.values.sortedByDescending { it.phones }.forEach { c ->
            arr.put(
                JSONObject()
                    .put("placeId", c.placeId)
                    .put("name", venue?.landmarks?.firstOrNull { it.id == c.placeId }?.name ?: c.placeId)
                    .put("phones", c.phones)
                    .put("updatedAt", c.updatedAt),
            )
        }
        return arr
    }

    private fun serveAsset(out: OutputStream, path: String) {
        val rel = (if (path == "/" || path.isEmpty()) "index.html" else path.removePrefix("/"))
            .let { if (it.endsWith("/")) it + "index.html" else it }      // /dashboard/ -> dashboard/index.html
        if (rel.split('/').any { it == ".." || it.isEmpty() }) {
            respond(out, 400, "text/plain", "bad path".encodeToByteArray())
            return
        }
        val bytes = try {
            context.assets.open("control/$rel").use { it.readBytes() }
        } catch (e: FileNotFoundException) {
            null
        } catch (e: IOException) {
            null
        }
        when {
            bytes != null -> respond(out, 200, contentType(rel), bytes)
            rel == "index.html" -> respond(out, 200, "text/html; charset=utf-8", FALLBACK_PAGE.encodeToByteArray())
            else -> respond(out, 404, "text/plain", "not found".encodeToByteArray())
        }
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: ByteArray) {
        val reason = when (status) {
            200 -> "OK"; 400 -> "Bad Request"; 401 -> "Unauthorized"; 404 -> "Not Found"
            405 -> "Method Not Allowed"; 429 -> "Too Many Requests"; else -> "Error"
        }
        val head = "HTTP/1.1 $status $reason\r\n" +
            "Content-Type: $type\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "X-Content-Type-Options: nosniff\r\n" +
            "Referrer-Policy: no-referrer\r\n" +
            "Connection: close\r\n\r\n"
        out.write(head.encodeToByteArray())
        out.write(body)
        out.flush()
    }

    private fun contentType(name: String): String = when (name.substringAfterLast('.').lowercase()) {
        "html" -> "text/html; charset=utf-8"
        "js" -> "text/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "json" -> "application/json"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "jpg", "jpeg" -> "image/jpeg"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        else -> "application/octet-stream"
    }

    /** One header line (max 8 KB), without CR LF. null at end of stream. */
    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 8_192) {
            val c = input.read()
            if (c == -1) return if (sb.isEmpty()) null else sb.toString()
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(c.toChar())
        }
        return sb.toString()
    }

    /** The phone's IPv4 address on Wi-Fi or its own hotspot (wlan* / ap* / swlan*), else any non-loopback. */
    private fun wifiAddress(): String? = try {
        val candidates = NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().map { nif.name to it } }
            .filter { !it.second.isLoopbackAddress && !it.second.isLinkLocalAddress }
        val preferred = candidates.firstOrNull { (n, _) -> n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan") }
        (preferred ?: candidates.firstOrNull())?.second?.hostAddress
    } catch (e: Exception) {
        null
    }

    companion object {
        const val PORT = 8080
        private val SOS_COMING = Regex("^/sos/(-?\\d{1,20})/coming$")

        /** Shown until B's page is in assets/control/. Enough to test and to demo in a pinch. */
        private val FALLBACK_PAGE = """
<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>FestMesh control (basic)</title>
<style>body{font:15px system-ui;background:#111;color:#eee;margin:24px}input,button{font:inherit;padding:6px 10px}
.sos{border:1px solid #444;border-radius:8px;padding:10px;margin:8px 0}.DELIVERED{border-color:#e33}.COMING{border-color:#3c6}
small{color:#999}</style></head><body>
<h2>FestMesh control room <small>(basic page)</small></h2>
<p>Pair code <input id="c" size="7" inputmode="numeric"> <button onclick="go()">Connect</button> <span id="st"></span></p>
<div id="info"></div><div id="list"></div>
<script>
let code="";function go(){code=document.getElementById('c').value.trim();tick()}
function esc(s){return String(s).replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]))}
async function tick(){if(!code)return;try{const r=await fetch('/state',{headers:{'X-Pair-Code':code}});
if(!r.ok){document.getElementById('st').textContent='error '+r.status;return}
const s=await r.json();document.getElementById('st').textContent='live';
document.getElementById('info').innerHTML='<p>'+esc(s.staff.name)+' · '+s.staff.neighbours+' neighbour(s) · relayed '+s.mesh.relayed+'</p>';
document.getElementById('list').innerHTML=s.sos.length?s.sos.map(a=>'<div class="sos '+a.status+'"><b>'+esc(a.fromName)+'</b> '+a.status+
' <small>'+Math.round((s.now-a.timestamp)/60)+' min ago · '+a.hops+' hop(s) · '+a.lat.toFixed(5)+', '+a.lon.toFixed(5)+'</small> '+
(a.status!=='COMING'?'<button onclick="coming(\''+a.msgId+'\')">On my way</button>':'')+'</div>').join(''):'<p>No SOS.</p>'}
catch(e){document.getElementById('st').textContent='offline'}}
async function coming(id){await fetch('/sos/'+id+'/coming',{method:'POST',headers:{'X-Pair-Code':code}});tick()}
setInterval(tick,2000);
</script></body></html>
""".trimIndent()
    }
}
