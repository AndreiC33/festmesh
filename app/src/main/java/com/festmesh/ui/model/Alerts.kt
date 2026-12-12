package com.festmesh.ui.model

import com.festmesh.model.GeoPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * SOS alerts received this session, so the chat can show them in the timeline (the mesh only
 * emits SOS as a one-off event; it keeps no list). Filled by the Notifier. Memory only, capped.
 */
object Alerts {
    data class Sos(val fromName: String, val position: GeoPoint, val receivedAt: Long)

    val sos = MutableStateFlow<List<Sos>>(emptyList())

    fun addSos(fromName: String, position: GeoPoint) {
        sos.update { (it + Sos(fromName, position, nowSeconds())).takeLast(20) }
    }
}
