package com.festmesh.mesh

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.festmesh.state.AppState
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlin.random.Random

/**
 * Google Nearby Connections, Strategy.P2P_CLUSTER (many-to-many, offline:
 * Bluetooth / BLE / Wi-Fi, no internet needed). All callbacks arrive on the main thread.
 *
 * Self-healing: a watchdog retries discovered phones every 15 s and restarts discovery after
 * 45 s alone; failed phones are retried every 3-5 s, then every 30 s (never given up for good).
 *
 * Retries: Nearby reports a phone as "found" only once, so after a failed attempt or a
 * disconnect we retry ourselves every 3-5 s while the phone is still discovered.
 * Only the phone with the "smaller" name asks, also when retrying (simultaneous requests
 * collide); if still nothing after ~15 s, the other side asks itself (one-sided discovery).
 *
 * Chain mode (ChainMode): only allow-listed names are requested or accepted.
 *
 * TODO (mesh, later):
 *  - every 60 s drop the longest-connected neighbour so the mesh keeps mixing
 */
class NearbyTransport(context: Context) : MeshTransport {

    private val client = Nearby.getConnectionsClient(context)
    private val strategy = Strategy.P2P_CLUSTER

    private val _neighbours = MutableStateFlow<Set<String>>(emptySet())
    override val neighbours: StateFlow<Set<String>> = _neighbours

    private val pending = mutableSetOf<String>()        // connection requested, not finished yet
    private val names = mutableMapOf<String, String>()  // endpointId -> endpoint name (for logs)
    private val discovered = mutableMapOf<String, String>() // seen by discovery recently: id -> name
    private val lostAt = mutableMapOf<String, Long>()        // id -> when Nearby last said "lost"
    private val handler = Handler(Looper.getMainLooper())
    private val retries = mutableMapOf<String, Int>()       // endpointId -> retries since last success
    private var running = false
    private var myName = ""
    private var onBytes: ((String, ByteArray) -> Unit)? = null

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val bytes = payload.asBytes() ?: return
            onBytes?.invoke(endpointId, bytes)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            names[endpointId] = info.endpointName
            if (!ChainMode.permits(info.endpointName)) {
                MeshLog.add("chain mode: rejecting ${info.endpointName}")
                client.rejectConnection(endpointId)
                return
            }
            if (_neighbours.value.size >= MAX_NEIGHBOURS) {
                MeshLog.add("reject ${label(endpointId)}: already $MAX_NEIGHBOURS neighbours")
                client.rejectConnection(endpointId)
                return
            }
            pending += endpointId   // in progress (incoming or outgoing) until onConnectionResult
            // No PIN prompt for the prototype: accept straight away.
            client.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener {
                    pending.remove(endpointId)
                    MeshLog.add("accept failed ${label(endpointId)}: ${it.message}, will retry")
                    scheduleRetry(endpointId)
                }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pending.remove(endpointId)
            if (result.status.isSuccess) {
                retries.remove(endpointId)
                _neighbours.update { it + endpointId }
                MeshLog.add("connected to ${label(endpointId)}")
                publishPeers()
            } else {
                MeshLog.add("connection to ${label(endpointId)} failed: ${result.status.statusCode}, will retry")
                scheduleRetry(endpointId)
            }
            publishStats()
        }

        override fun onDisconnected(endpointId: String) {
            _neighbours.update { it - endpointId }
            MeshLog.add("disconnected from ${label(endpointId)}")
            publishStats()
            publishPeers()
            scheduleRetry(endpointId)
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != SERVICE_ID) return
            names[endpointId] = info.endpointName
            discovered[endpointId] = info.endpointName
            lostAt.remove(endpointId)
            retries.remove(endpointId)
            MeshLog.add("found ${info.endpointName}")
            publishPeers()
            maybeConnect(endpointId, ignoreTieBreak = false)
            scheduleFallback(endpointId)
        }

        // Nearby's "lost" is noisy (found/lost every few seconds on some phones), so keep
        // the phone on the list for LOST_GRACE_MS and keep retrying instead of forgetting it.
        override fun onEndpointLost(endpointId: String) {
            val at = System.currentTimeMillis()
            lostAt[endpointId] = at
            MeshLog.add("lost ${label(endpointId)} (keeping it ${LOST_GRACE_MS / 1000} s)")
            handler.postDelayed({
                if (lostAt[endpointId] == at) {
                    discovered.remove(endpointId)
                    lostAt.remove(endpointId)
                    publishPeers()
                }
            }, LOST_GRACE_MS)
        }
    }

    /** Requests a connection if it still makes sense (seen, not connected, room left). */
    private fun maybeConnect(endpointId: String, ignoreTieBreak: Boolean) {
        if (!running) return
        val name = discovered[endpointId] ?: return
        if (!ChainMode.permits(name)) return
        if (endpointId in _neighbours.value || endpointId in pending) return
        // The same phone can appear under two ids (discovery vs. its own incoming connection):
        // compare by name too.
        if (_neighbours.value.any { names[it] == name }) return
        if (_neighbours.value.size + pending.size >= MAX_NEIGHBOURS) return
        // Tie-break so two phones don't both request at once: only the "smaller" name asks.
        if (!ignoreTieBreak && myName >= name) return
        pending += endpointId
        client.requestConnection(myName, endpointId, lifecycleCallback)
            .addOnSuccessListener { MeshLog.add("requested connection to $name") }
            .addOnFailureListener {
                pending.remove(endpointId)
                if ((it as? ApiException)?.statusCode == ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT) {
                    MeshLog.add("already connected to $name")
                } else {
                    MeshLog.add("request to $name failed: ${it.message}, will retry")
                    scheduleRetry(endpointId)
                }
            }
    }

    /**
     * Retries keep the tie-break (only the "smaller" name asks), because two phones asking at
     * the same moment collide (STATUS_ENDPOINT_IO_ERROR). The other side gets a fallback.
     */
    private fun scheduleRetry(endpointId: String) {
        if (!running) return
        val n = (retries[endpointId] ?: 0) + 1
        retries[endpointId] = n
        if (n == MAX_RETRIES + 1) MeshLog.add("${label(endpointId)} keeps failing: retrying every ${SLOW_RETRY_MS / 1000} s")
        val base = if (n > MAX_RETRIES) SLOW_RETRY_MS else RETRY_MS   // slow down, never give up for good
        val delayMs = base + Random.nextLong(0, RETRY_JITTER_MS)
        handler.postDelayed({ maybeConnect(endpointId, ignoreTieBreak = false) }, delayMs)
        scheduleFallback(endpointId)
    }

    /** The "bigger" name asks itself only if still not connected after a while (one-sided discovery). */
    private fun scheduleFallback(endpointId: String) {
        val name = discovered[endpointId] ?: return
        if (myName < name) return   // we're the asking side anyway
        handler.postDelayed({ maybeConnect(endpointId, ignoreTieBreak = true) }, FALLBACK_MS + Random.nextLong(0, RETRY_JITTER_MS))
    }

    override fun start(myName: String, onBytes: (fromEndpoint: String, bytes: ByteArray) -> Unit) {
        this.myName = myName
        this.onBytes = onBytes
        running = true

        // Clear sessions a previous run of the app may have left in Play Services
        // (seen after reinstalling while connected: a "ghost" link that blocks new connections).
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()

        startRadio()
        aloneSinceMs = System.currentTimeMillis()
        handler.postDelayed(watchdog, WATCHDOG_MS)
    }

    private fun startRadio() {
        client.startAdvertising(
            myName, SERVICE_ID, lifecycleCallback,
            AdvertisingOptions.Builder().setStrategy(strategy).build(),
        )
            .addOnSuccessListener { MeshLog.add("advertising as $myName") }
            .addOnFailureListener { MeshLog.add("advertising FAILED: ${it.message}") }

        client.startDiscovery(
            SERVICE_ID, discoveryCallback,
            DiscoveryOptions.Builder().setStrategy(strategy).build(),
        )
            .addOnSuccessListener { MeshLog.add("discovering") }
            .addOnFailureListener { MeshLog.add("discovery FAILED: ${it.message}") }
    }

    /** When we last had zero neighbours with nobody connecting (for the stalled-discovery restart). */
    private var aloneSinceMs = 0L

    /**
     * Self-healing, every WATCHDOG_MS: retry every phone that's still discovered (never give up
     * for good), and if we've been alone for RADIO_RESTART_MS, restart advertising + discovery,
     * which can silently stall on some phones.
     */
    private val watchdog = object : Runnable {
        override fun run() {
            if (!running) return
            discovered.keys.toList().forEach { id ->
                if (id !in _neighbours.value && id !in pending) {
                    maybeConnect(id, ignoreTieBreak = false)
                    scheduleFallback(id)
                }
            }
            val now = System.currentTimeMillis()
            if (_neighbours.value.isNotEmpty() || pending.isNotEmpty()) {
                aloneSinceMs = now
            } else if (now - aloneSinceMs >= RADIO_RESTART_MS) {
                MeshLog.add("no phones for ${RADIO_RESTART_MS / 1000} s: restarting discovery")
                client.stopAdvertising()
                client.stopDiscovery()
                startRadio()
                aloneSinceMs = now
            }
            handler.postDelayed(this, WATCHDOG_MS)
        }
    }

    override fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        discovered.clear()
        lostAt.clear()
        retries.clear()
        ChainMode.peers.value = emptySet()
        ChainMode.connected.value = emptySet()
        client.stopAdvertising()
        client.stopDiscovery()
        client.stopAllEndpoints()
        pending.clear()
        _neighbours.value = emptySet()
        publishStats()
        MeshLog.add("mesh stopped")
    }

    override fun send(bytes: ByteArray, exceptEndpoint: String?) {
        val targets = _neighbours.value.filter { it != exceptEndpoint }
        if (targets.isEmpty()) return
        client.sendPayload(targets, Payload.fromBytes(bytes))
            .addOnFailureListener { MeshLog.add("send failed: ${it.message}") }
    }

    override fun nameOf(endpoint: String): String? = names[endpoint]

    override fun sendTo(endpoint: String, bytes: ByteArray) {
        if (endpoint !in _neighbours.value) return
        client.sendPayload(endpoint, Payload.fromBytes(bytes))
            .addOnFailureListener { MeshLog.add("send to ${label(endpoint)} failed: ${it.message}") }
    }

    override fun applyChainMode() {
        if (!running) return
        _neighbours.value.filter { !ChainMode.permits(names[it] ?: it) }.forEach { id ->
            client.disconnectFromEndpoint(id)   // no onDisconnected callback for our own disconnect
            _neighbours.update { it - id }
            MeshLog.add("chain mode: disconnected ${label(id)}")
        }
        publishStats()
        publishPeers()
        discovered.keys.toList().forEach { id ->
            retries.remove(id)
            maybeConnect(id, ignoreTieBreak = false)
            scheduleFallback(id)
        }
    }

    private fun publishPeers() {
        val connectedNames = _neighbours.value.mapNotNull { names[it] }.toSet()
        ChainMode.connected.value = connectedNames
        ChainMode.peers.value = discovered.values.toSet() + connectedNames
    }

    private fun label(endpointId: String) = names[endpointId] ?: endpointId

    private fun publishStats() {
        AppState.meshStats.update { it.copy(neighbours = _neighbours.value.size) }
    }

    companion object {
        const val SERVICE_ID = "com.festmesh.mesh"
        const val MAX_NEIGHBOURS = 4
        private const val RETRY_MS = 3_000L
        private const val RETRY_JITTER_MS = 2_000L
        private const val FALLBACK_MS = 15_000L
        private const val LOST_GRACE_MS = 60_000L
        private const val MAX_RETRIES = 10
        private const val SLOW_RETRY_MS = 30_000L
        private const val WATCHDOG_MS = 15_000L
        private const val RADIO_RESTART_MS = 45_000L
    }
}
