package com.festmesh.mesh

import android.content.Context
import android.os.Build
import kotlin.random.Random

/**
 * Holds the running transport (and later the Router). Started by MeshService.
 * For now incoming bytes are just logged, which is enough for the "hello" test.
 */
object Mesh {
    /** Shown to other phones, e.g. "Pixel 7#3fa2". The random part keeps names unique. */
    val myEndpointName: String by lazy {
        "${Build.MODEL}#${Random.nextInt(0x1000, 0xFFFF).toString(16)}"
    }

    var transport: MeshTransport? = null
        private set

    fun start(context: Context) {
        if (transport != null) return
        val t = NearbyTransport(context.applicationContext)
        transport = t
        t.start(myEndpointName) { from, bytes ->
            // TODO (mesh): hand bytes to Router instead of logging them.
            MeshLog.add("received: ${bytes.decodeToString()}")
        }
    }

    fun stop() {
        transport?.stop()
        transport = null
    }

    fun restart(context: Context) {
        stop()
        start(context)
    }

    /** Debug: send a text to every neighbour. */
    fun sendHello() {
        val t = transport
        if (t == null) {
            MeshLog.add("mesh not running (check permissions)")
            return
        }
        val n = t.neighbours.value.size
        t.send("hello from $myEndpointName".encodeToByteArray())
        MeshLog.add("sent hello to $n neighbour(s)")
    }
}
