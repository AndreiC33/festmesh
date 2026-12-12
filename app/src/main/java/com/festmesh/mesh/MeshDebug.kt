package com.festmesh.mesh

import kotlinx.coroutines.flow.MutableStateFlow

/** Extra counters for the Mesh tab that aren't part of the shared contract. */
object MeshDebug {
    /** Packets dropped by the timestamp window: usually a phone with a wrong clock. */
    val clockDrops = MutableStateFlow(0)
}
