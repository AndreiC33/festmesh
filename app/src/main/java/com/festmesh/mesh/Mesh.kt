package com.festmesh.mesh

import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Build
import androidx.core.location.LocationManagerCompat
import com.festmesh.crypto.StaffCrypto
import com.festmesh.location.LocationProvider
import com.festmesh.model.GeoPoint
import com.festmesh.model.Group
import com.festmesh.model.LiveSharing
import com.festmesh.model.Me
import com.festmesh.model.MySos
import com.festmesh.model.PacketBody
import com.festmesh.model.PacketType
import com.festmesh.model.SosStatus
import com.festmesh.state.AppState
import com.festmesh.state.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * The running mesh: transport + Router + GPS + the automatic location sharing loop.
 * Started by MeshService. Everything here runs on the main thread.
 */
object Mesh {
    /**
     * Shown to other phones, e.g. "SM-N981B#86fd". Only the phone model, never the user's name.
     * The suffix is derived from senderId + the day: stable across restarts (avoids "ghost"
     * duplicates after a reinstall) but different every day, so a phone can't be tracked across
     * days. Prefs must be initialised first.
     */
    val myEndpointName: String get() = nameForDay(rotationDay())

    /** The name rotates at 08:00 UTC (10:00 in Romania): the quietest time at a festival. */
    private fun rotationDay(): Long = (System.currentTimeMillis() - ROTATE_AT_UTC_MS) / 86_400_000L

    private fun nameForDay(day: Long): String {
        val suffix = (Prefs.senderId().toLong() * 1_000_003L + day).hashCode() and 0xFFFF
        return "${Build.MODEL}#${suffix.toString(16).padStart(4, '0')}"
    }

    private var advertisedName: String? = null

    var transport: MeshTransport? = null
        private set
    var router: Router? = null
        private set

    private var location: LocationProvider? = null
    private var scope: CoroutineScope? = null
    private var appContext: Context? = null
    private var webServer: StaffWebServer? = null

    fun start(context: Context) {
        if (router != null) return
        val ctx = context.applicationContext
        appContext = ctx
        Prefs.init(ctx)
        Staff.loadSaved()

        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        val t = NearbyTransport(ctx)
        transport = t
        val r = Router(t, s)
        router = r
        advertisedName = myEndpointName
        r.start(advertisedName!!)
        // Re-check connections whenever chain mode or its allow-list changes.
        s.launch {
            combine(AppState.chainMode, ChainMode.allowed) { _, _ -> Unit }
                .drop(1)
                .collect { t.applyChainMode() }
        }

        location = LocationProvider(ctx).also { it.start() }
        s.launch { shareLocationLoop() }
        s.launch { pruneLoop() }
        s.launch { CrowdMesh.loop(ctx, t) }
        s.launch { renameLoop() }   // anonymous crowd counts per place (model/Crowd.kt)
        // Staff phones run the control-room web server (StaffWebServer) while staff mode is on.
        val web = StaffWebServer(ctx)
        webServer = web
        s.launch { AppState.staffMode.collect { on -> if (on) web.start(s) else web.stop() } }
        if (!isLocationToggleOn(ctx)) {
            MeshLog.add("WARNING: Location is OFF. Android 8-11 needs it ON for Nearby to find phones.")
        }
    }

    /** The quick-settings Location toggle (not the permission). Nearby needs it on Android 8-11. */
    fun isLocationToggleOn(context: Context): Boolean {
        val lm = context.getSystemService(LocationManager::class.java) ?: return true
        return LocationManagerCompat.isLocationEnabled(lm)
    }

    fun stop() {
        webServer?.stop()
        webServer = null
        location?.stop()
        location = null
        transport?.stop()
        scope?.cancel()
        scope = null
        router = null
        transport = null
    }

    fun restart(context: Context) {
        stop()
        start(context)
    }

    /** Sends one of our own packets through the Router. Returns its msgId, or null if not sent. */
    fun send(body: PacketBody): Long? {
        val r = router
        if (r == null) {
            MeshLog.add("mesh not running: ${body.type} not sent")
            return null
        }
        return r.sendOwn(body)
    }

    /** A body pre-filled with who I am, the time and my battery. */
    fun body(
        type: PacketType,
        position: GeoPoint? = null,
        text: String? = null,
        meetAt: Long? = null,
        accuracyM: Int? = null,
        refMsgId: Long? = null,
    ): PacketBody {
        val me = AppState.me.value
        return PacketBody(
            type = type,
            senderId = Prefs.senderId(),
            timestamp = now(),
            lat = position?.lat,
            lon = position?.lon,
            accuracyM = accuracyM,
            battery = batteryPercent(),
            text = text,
            senderName = me?.name ?: Build.MODEL,
            senderColor = me?.colorArgb,
            meetAt = meetAt,
            refMsgId = refMsgId,
        )
    }

    /**
     * Sends a MEET, then re-sends it (new msgId, same content, refMsgId = first msgId) every
     * 3 min, at most 3 times, while a known friend hasn't ACKed it. Returns the first msgId.
     */
    fun sendMeetWithResends(position: GeoPoint, label: String, meetAt: Long?): Long? {
        val crewId = AppState.group.value?.id
        val first = send(body(PacketType.MEET, position, text = label, meetAt = meetAt)) ?: return null
        scope?.launch {
            repeat(MEET_RESENDS) { i ->
                delay(MEET_RESEND_MS)
                if (AppState.group.value?.id != crewId) {
                    MeshLog.add("crew changed: stopped re-sending the old meet point")
                    return@launch
                }
                val friends = AppState.friends.value.keys
                val acked = AppState.acks.value[first]?.keys ?: emptySet()
                val missing = friends - acked
                if (friends.isNotEmpty() && missing.isEmpty()) return@launch
                send(body(PacketType.MEET, position, text = label, meetAt = meetAt, refMsgId = first))
                MeshLog.add("MEET re-sent (${i + 1}/$MEET_RESENDS), no ACK yet from ${missing.size} friend(s)")
            }
        }
        return first
    }

    /**
     * My SOS to festival staff (works without a crew). Re-sent every 2 min with my latest position,
     * at most 5 times, until a staff phone confirms it. AppState.mySos follows it. Returns the first msgId.
     */
    fun sendStaffSos(position: GeoPoint): Long? {
        val r = router
        if (r == null) {
            MeshLog.add("mesh not running: staff SOS not sent")
            return null
        }
        val out = StaffCrypto.newOutgoing()
        val first = r.sendStaffSos(body(PacketType.SOS, position, accuracyM = location?.lastAccuracyM), out)
        Staff.rememberOutgoing(first, out)
        AppState.mySos.value = MySos(first, position, now(), SosStatus.SENT)
        scope?.launch {
            repeat(SOS_RESENDS) { i ->
                delay(SOS_RESEND_MS)
                val mine = AppState.mySos.value
                if (mine == null || mine.msgId != first || mine.status != SosStatus.SENT) return@launch
                val pos = AppState.myPosition.value ?: position
                router?.sendStaffSos(body(PacketType.SOS, pos, accuracyM = location?.lastAccuracyM, refMsgId = first), out)
                MeshLog.add("staff SOS re-sent (${i + 1}/$SOS_RESENDS): no staff phone has confirmed yet")
            }
        }
        return first
    }

    /** A crew SOS, re-sent every 2 min (3 more times, same refMsgId) in case nobody was in range. */
    fun sendCrewSos(position: GeoPoint): Long? {
        val crewId = AppState.group.value?.id ?: return null
        val first = send(body(PacketType.SOS, position)) ?: return null
        scope?.launch {
            repeat(CREW_SOS_RESENDS) { i ->
                delay(SOS_RESEND_MS)
                if (AppState.group.value?.id != crewId) return@launch
                val pos = AppState.myPosition.value ?: position
                send(body(PacketType.SOS, pos, refMsgId = first))
                MeshLog.add("crew SOS re-sent (${i + 1}/$CREW_SOS_RESENDS)")
            }
        }
        return first
    }

    /** The visible name changes once a day without an app restart: a quick mesh restart at rotation time. */
    private suspend fun renameLoop() {
        while (true) {
            delay(60_000)
            val ctx = appContext ?: continue
            if (advertisedName != null && advertisedName != myEndpointName) {
                MeshLog.add("daily name change: restarting the mesh as $myEndpointName")
                restart(ctx)
                return
            }
        }
    }

    /** Debug: a real encrypted chat message through the Router (needs a group). */
    fun sendHello() {
        MeshApi.sendMessage("hello from ${AppState.me.value?.name ?: Build.MODEL}")
    }

    /**
     * Debug until the Group screen exists: every phone that presses this joins the same
     * fixed test group (key derived from a constant), gets a test identity if it has none,
     * and asks for permissions so the mesh starts.
     */
    fun joinTestGroup() {
        val key = MessageDigest.getInstance("SHA-256")
            .digest("festmesh-test-group".encodeToByteArray())
            .copyOf(16)
        val group = Group("test", "Test crew", key)
        AppState.group.value = group
        Prefs.saveGroup(group)
        if (AppState.me.value == null) {
            val colors = listOf(0xFFE91E63, 0xFF03A9F4, 0xFF4CAF50, 0xFFFF9800, 0xFF9C27B0)
            val me = Me(Prefs.senderId(), Build.MODEL, colors.random())
            AppState.me.value = me
            Prefs.saveMe(me)
        }
        AppState.requestPermissions.tryEmit(Unit)
        MeshLog.add("joined TEST group as ${AppState.me.value?.name}")
    }

    /** LOC every 30 s, or right away after moving > 15 m, while live sharing is on. */
    private suspend fun shareLocationLoop() {
        var lastSentAt = 0L
        var lastSentPos: GeoPoint? = null
        while (true) {
            delay(5_000)
            if (!isSharing()) continue
            val pos = AppState.myPosition.value ?: continue
            val now = now()
            val moved = lastSentPos?.let { distanceM(it, pos) } ?: Float.MAX_VALUE
            // Indoors GPS jumps by tens of metres: only count a move bigger than the fix's error.
            val moveThreshold = maxOf(LOC_MOVE_M, (location?.lastAccuracyM ?: 0).toFloat())
            if (now - lastSentAt >= LOC_INTERVAL_S || moved > moveThreshold) {
                val id = send(body(PacketType.LOC, pos, accuracyM = location?.lastAccuracyM))
                if (id != null) {
                    lastSentAt = now
                    lastSentPos = pos
                }
            }
        }
    }

    /**
     * Keeps the lists from growing all festival (every minute): chat messages older than 6 h
     * (and at most the last 300), meet points 2 h after their time, and answers (acks) of meet
     * points that are gone.
     */
    private suspend fun pruneLoop() {
        while (true) {
            delay(PRUNE_EVERY_MS)
            val now = now()
            AppState.messages.update { list ->
                list.filter { it.timestamp >= now - MSG_KEEP_S }.takeLast(MSG_KEEP_MAX)
            }
            AppState.meetPoints.update { list -> list.filter { (it.meetAt ?: it.timestamp) >= now - MEET_KEEP_S } }
            val meetIds = AppState.meetPoints.value.map { it.msgId }.toSet()
            AppState.acks.update { all -> all.filterKeys { it in meetIds } }
            AppState.sosAlerts.update { list -> list.filter { it.timestamp >= now - SOS_KEEP_S } }
            Offers.prune(now)
        }
    }

    private fun isSharing(): Boolean = when (AppState.liveSharing.value) {
        LiveSharing.ON -> true
        LiveSharing.OFF -> false
        LiveSharing.ONE_HOUR -> {
            val until = AppState.liveSharingUntil.value
                ?: (now() + 3600).also { AppState.liveSharingUntil.value = it }
            if (now() < until) {
                true
            } else {
                AppState.liveSharing.value = LiveSharing.OFF
                AppState.liveSharingUntil.value = null
                false
            }
        }
    }

    private fun distanceM(a: GeoPoint, b: GeoPoint): Float {
        val out = FloatArray(1)
        Location.distanceBetween(a.lat, a.lon, b.lat, b.lon, out)
        return out[0]
    }

    private fun batteryPercent(): Int? {
        val bm = appContext?.getSystemService(BatteryManager::class.java) ?: return null
        return bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
    }

    private fun now() = System.currentTimeMillis() / 1000

    private const val LOC_INTERVAL_S = 30L
    private const val MEET_RESENDS = 3
    private const val MEET_RESEND_MS = 3 * 60_000L
    private const val PRUNE_EVERY_MS = 60_000L
    private const val SOS_RESENDS = 5
    private const val CREW_SOS_RESENDS = 3
    private const val ROTATE_AT_UTC_MS = 8 * 3_600_000L
    private const val SOS_RESEND_MS = 2 * 60_000L
    private const val SOS_KEEP_S = 6 * 3600L
    private const val MSG_KEEP_S = 6 * 3600L
    private const val MSG_KEEP_MAX = 300
    private const val MEET_KEEP_S = 2 * 3600L
    private const val LOC_MOVE_M = 15f
}
