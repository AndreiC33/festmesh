package com.festmesh.mesh

import com.festmesh.state.AppState
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Demo control: with AppState.chainMode on, this phone only connects to the phones ticked in
 * [allowed]. Lets you force A -> B -> C on one table (A and C both tick only B; B ticks both),
 * so messages between A and C must hop through B.
 */
object ChainMode {
    /** Endpoint names this phone may connect to while chain mode is on. */
    val allowed = MutableStateFlow<Set<String>>(emptySet())

    /** Names of phones seen recently or connected, for the tick list on the Mesh tab. */
    val peers = MutableStateFlow<Set<String>>(emptySet())

    /** Names of phones connected right now. */
    val connected = MutableStateFlow<Set<String>>(emptySet())

    /** Turning chain mode on pre-ticks the phones we're connected to, so nothing drops. */
    fun setEnabled(on: Boolean) {
        if (on && allowed.value.isEmpty()) allowed.value = connected.value
        AppState.chainMode.value = on
    }

    fun permits(name: String): Boolean = !AppState.chainMode.value || name in allowed.value
}
