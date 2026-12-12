package com.festmesh.mesh

import android.content.Context
import com.festmesh.state.AppState
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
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

/**
 * Google Nearby Connections, Strategy.P2P_CLUSTER (many-to-many, offline:
 * Bluetooth / BLE / Wi-Fi, no internet needed). All callbacks arrive on the main thread.
 *
 * TODO (mesh, later):
 *  - chain mode: only connect to allow-listed endpoint names (forces A -> B -> C in a small room)
 *  - every 60 s drop the longest-connected neighbour so the mesh keeps mixing
 */
class NearbyTransport(context: Context) : MeshTransport {

    private val client = Nearby.getConnectionsClient(context)
    private val strategy = Strategy.P2P_CLUSTER

    private val _neighbours = MutableStateFlow<Set<String>>(emptySet())
    override val neighbours: StateFlow<Set<String>> = _neighbours

    private val pending = mutableSetOf<String>()        // connection requested, not finished yet
    private val names = mutableMapOf<String, String>()  // endpointId -> endpoint name (for logs)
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
            if (_neighbours.value.size >= MAX_NEIGHBOURS) {
                MeshLog.add("reject ${label(endpointId)}: already $MAX_NEIGHBOURS neighbours")
                client.rejectConnection(endpointId)
                return
            }
            // No PIN prompt for the prototype: accept straight away.
            client.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener { MeshLog.add("accept failed ${label(endpointId)}: ${it.message}") }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pending.remove(endpointId)
            if (result.status.isSuccess) {
                _neighbours.update { it + endpointId }
                MeshLog.add("connected to ${label(endpointId)}")
            } else {
                MeshLog.add("connection to ${label(endpointId)} failed: ${result.status.statusCode}")
            }
            publishStats()
        }

        override fun onDisconnected(endpointId: String) {
            _neighbours.update { it - endpointId }
            MeshLog.add("disconnected from ${label(endpointId)}")
            publishStats()
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (info.serviceId != SERVICE_ID) return
            names[endpointId] = info.endpointName
            if (endpointId in _neighbours.value || endpointId in pending) return
            if (_neighbours.value.size + pending.size >= MAX_NEIGHBOURS) return
            // Tie-break so two phones don't both request at once: only the "smaller" name asks.
            if (myName >= info.endpointName) {
                MeshLog.add("found ${info.endpointName}, waiting for it to connect")
                return
            }
            MeshLog.add("found ${info.endpointName}, requesting connection")
            pending += endpointId
            client.requestConnection(myName, endpointId, lifecycleCallback)
                .addOnFailureListener {
                    pending.remove(endpointId)
                    MeshLog.add("request to ${info.endpointName} failed: ${it.message}")
                }
        }

        override fun onEndpointLost(endpointId: String) {
            MeshLog.add("lost ${label(endpointId)}")
        }
    }

    override fun start(myName: String, onBytes: (fromEndpoint: String, bytes: ByteArray) -> Unit) {
        this.myName = myName
        this.onBytes = onBytes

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

    override fun stop() {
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

    private fun label(endpointId: String) = names[endpointId] ?: endpointId

    private fun publishStats() {
        AppState.meshStats.update { it.copy(neighbours = _neighbours.value.size) }
    }

    companion object {
        const val SERVICE_ID = "com.festmesh.mesh"
        const val MAX_NEIGHBOURS = 4
    }
}
