package com.festmesh.mesh

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * Foreground service that owns the Router + NearbyTransport, so Android doesn't kill
 * the mesh when the screen turns off.
 *
 * TODO (mesh):
 *  - create a notification channel, call startForeground(...) in onStartCommand
 *  - create Router(NearbyTransport(this)) and start it
 *  - start it from MainActivity after permissions are granted
 */
class MeshService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // TODO (mesh)
        return START_STICKY
    }
}
