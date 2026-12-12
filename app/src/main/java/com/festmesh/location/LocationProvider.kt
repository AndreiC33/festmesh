package com.festmesh.location

import android.annotation.SuppressLint
import android.content.Context
import android.os.Looper
import com.festmesh.mesh.MeshLog
import com.festmesh.model.GeoPoint
import com.festmesh.model.LocationMode
import com.festmesh.state.AppState
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/**
 * GPS mode: writes AppState.myPosition from the fused location provider (works offline:
 * GPS needs no signal). DEMO mode: ignores GPS; the map screen writes myPosition from taps.
 * Mesh's sharing loop turns myPosition into LOC packets.
 */
class LocationProvider(context: Context) {

    private val client = LocationServices.getFusedLocationProviderClient(context)

    /** Accuracy of the last GPS fix, in metres. */
    var lastAccuracyM: Int? = null
        private set

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            if (AppState.locationMode.value == LocationMode.DEMO) return
            lastAccuracyM = if (loc.hasAccuracy()) loc.accuracy.toInt() else null
            AppState.myPosition.value = GeoPoint(loc.latitude, loc.longitude)
        }
    }

    @SuppressLint("MissingPermission") // only started after MainActivity got location permission
    fun start() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L)
            .setMinUpdateIntervalMillis(5_000L)
            .build()
        try {
            client.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            MeshLog.add("GPS not started: no location permission")
        }
    }

    fun stop() {
        client.removeLocationUpdates(callback)
    }
}
