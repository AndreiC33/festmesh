package com.festmesh.mesh

import kotlinx.coroutines.flow.StateFlow

/**
 * Raw bytes in, raw bytes out. Knows nothing about packets or groups.
 * NearbyTransport is the real one; if Nearby fails by hour 4, swap in a
 * UdpWifiTransport (local router, no internet) without touching Router or UI.
 */
interface MeshTransport {
    /** Endpoint ids of currently connected neighbours. */
    val neighbours: StateFlow<Set<String>>

    fun start(myName: String, onBytes: (fromEndpoint: String, bytes: ByteArray) -> Unit)

    fun stop()

    /** Send to every neighbour except [exceptEndpoint] (the one a relayed packet came from). */
    fun send(bytes: ByteArray, exceptEndpoint: String? = null)

    /** Send to one neighbour only (store-and-forward to a phone that just connected). */
    fun sendTo(endpoint: String, bytes: ByteArray)

    /** Chain mode changed: drop neighbours that aren't allowed, connect to ones that are. */
    fun applyChainMode()

    /** The stable name behind an endpoint id (ids can change when a phone reconnects). */
    fun nameOf(endpoint: String): String? = null
}
