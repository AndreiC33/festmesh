package com.festmesh.mesh

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Last 50 mesh events, newest first: shown on the Mesh tab and in Logcat (tag "FestMesh"). */
object MeshLog {
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines

    private val time = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun add(message: String) {
        Log.d("FestMesh", message)
        val line = "${time.format(Date())}  $message"
        _lines.update { (listOf(line) + it).take(50) }
    }
}
