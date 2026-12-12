package com.festmesh.location

import android.content.Context

/**
 * Writes AppState.myPosition.
 *  - GPS mode: FusedLocationProviderClient, PRIORITY_HIGH_ACCURACY, every ~10 s
 *  - DEMO mode: position comes from taps on the map (or a recorded path replay),
 *    for demoing indoors where GPS jumps around
 *
 * TODO (mesh): start/stop, and ask Router to send LOC every 30 s or after moving > 15 m
 * (only while AppState.liveSharing is ON or ONE_HOUR).
 */
class LocationProvider(private val context: Context) {

    fun start() {
        // TODO
    }

    fun stop() {
        // TODO
    }
}
