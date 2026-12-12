package com.festmesh.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.mesh.FakeFriends
import com.festmesh.model.LocationMode
import com.festmesh.state.AppState

/** The demo's proof screen: never cut it. */
@Composable
fun MeshDebugScreen() {
    val stats by AppState.meshStats.collectAsStateWithLifecycle()
    val chain by AppState.chainMode.collectAsStateWithLifecycle()
    val mode by AppState.locationMode.collectAsStateWithLifecycle()
    val fake by AppState.fakeFriends.collectAsStateWithLifecycle()
    val granted by AppState.permissionsGranted.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Mesh", style = MaterialTheme.typography.headlineSmall)
        Text("Permissions: ${if (granted) "all granted" else "MISSING"}")
        Text("Neighbours: ${stats.neighbours}")
        Text("Sent: ${stats.sent}   Relayed: ${stats.relayed}   Dropped: ${stats.dropped}")

        ToggleRow("Chain mode (force multi-hop)", chain) { AppState.chainMode.value = it }
        ToggleRow("Demo location (tap map)", mode == LocationMode.DEMO) {
            AppState.locationMode.value = if (it) LocationMode.DEMO else LocationMode.GPS
        }
        ToggleRow("Fake friends (UI dev)", fake) {
            AppState.fakeFriends.value = it
            if (it) FakeFriends.start() else FakeFriends.stop()
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
