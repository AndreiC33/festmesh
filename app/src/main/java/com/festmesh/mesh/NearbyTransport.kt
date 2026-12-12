package com.festmesh.mesh

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Google Nearby Connections, Strategy.P2P_CLUSTER (many-to-many, offline).
 *
 * TODO (mesh, hours 1-4 — do this FIRST, it's the riskiest part):
 *  - Nearby.getConnectionsClient(context)
 *  - startAdvertising(myName, SERVICE_ID, lifecycleCallback, AdvertisingOptions(P2P_CLUSTER))
 *  - startDiscovery(SERVICE_ID, discoveryCallback, DiscoveryOptions(P2P_CLUSTER))
 *  - onEndpointFound -> requestConnection (skip if neighbours >= MAX_NEIGHBOURS,
 *    or if chain mode is on and the peer isn't allow-listed)
 *  - onConnectionInitiated -> acceptConnection (no auth prompt for the prototype)
 *  - payloadCallback.onPayloadReceived -> Payload.Type.BYTES -> onBytes(endpointId, bytes)
 *  - send(): sendPayload(neighbours - exceptEndpoint, Payload.fromBytes(bytes))
 *  - every 60 s drop the longest-connected neighbour so the mesh keeps mixing
 *
 * Done when: phone A shows "hello" from phone B, both in airplane mode (BT + Wi-Fi on).
 */
class NearbyTransport(private val context: Context) : MeshTransport {

    private val _neighbours = MutableStateFlow<Set<String>>(emptySet())
    override val neighbours: StateFlow<Set<String>> = _neighbours

    override fun start(myName: String, onBytes: (fromEndpoint: String, bytes: ByteArray) -> Unit) {
        // TODO (mesh)
    }

    override fun stop() {
        // TODO (mesh)
    }

    override fun send(bytes: ByteArray, exceptEndpoint: String?) {
        // TODO (mesh)
    }

    companion object {
        const val SERVICE_ID = "com.festmesh.mesh"
        const val MAX_NEIGHBOURS = 4
    }
}
