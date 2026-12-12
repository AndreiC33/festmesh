package com.festmesh.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Debug switches for checking the map (toggled from the Design tab). In memory only. */
object MapDebug {
    /** Outline every landmark's tap area, to line venue.json up with the printed markers. */
    var showTapAreas by mutableStateOf(false)
}
