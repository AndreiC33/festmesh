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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.festmesh.mesh.Mesh
import com.festmesh.mesh.MeshApi
import com.festmesh.mesh.MeshDebug
import com.festmesh.mesh.MeshLog
import com.festmesh.model.LocationMode
import com.festmesh.state.AppState

/** The demo's proof screen: never cut it. Owned by person A (mesh). */
@Composable
fun MeshDebugScreen() {
    val stats by AppState.meshStats.collectAsStateWithLifecycle()
    val chain by AppState.chainMode.collectAsStateWithLifecycle()
    val mode by AppState.locationMode.collectAsStateWithLifecycle()
    val fake by AppState.fakeFriends.collectAsStateWithLifecycle()
    val granted by AppState.permissionsGranted.collectAsStateWithLifecycle()
    val log by MeshLog.lines.collectAsStateWithLifecycle()
    val group by AppState.group.collectAsStateWithLifecycle()
    val me by AppState.me.collectAsStateWithLifecycle()
    val clockDrops by MeshDebug.clockDrops.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Mesh", style = MaterialTheme.typography.headlineSmall)
        Text("Me: ${me?.name ?: "no identity"} (${Mesh.myEndpointName})")
        Text("Group: ${group?.name ?: "none"}")
        Text("Permissions: ${if (granted) "all granted" else "MISSING"}")
        Text("Neighbours: ${stats.neighbours}")
        Text("Sent: ${stats.sent}   Relayed: ${stats.relayed}   Dropped: ${stats.dropped} (clock: $clockDrops)")
        if (!Mesh.isLocationToggleOn(context)) {
            Text(
                "Location is OFF: turn it on in quick settings (Android 8-11 can't find phones without it)",
                color = MaterialTheme.colorScheme.error,
            )
        }

        ToggleRow("Chain mode (force multi-hop)", chain) { AppState.chainMode.value = it }
        ToggleRow("Demo location (tap map)", mode == LocationMode.DEMO) {
            AppState.locationMode.value = if (it) LocationMode.DEMO else LocationMode.GPS
        }
        ToggleRow("Fake friends (UI dev)", fake) {
            AppState.fakeFriends.value = it
            if (it) FakeFriends.start() else FakeFriends.stop()
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { Mesh.joinTestGroup() }) { Text("Join TEST group") }
            Button(onClick = { Mesh.sendHello() }) { Text("Send hello") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { Mesh.restart(context) }) { Text("Restart mesh") }
            OutlinedButton(onClick = {
                val pos = AppState.myPosition.value
                if (pos == null) MeshLog.add("test MEET not sent: no position yet")
                else MeshApi.dropMeetPoint(pos, "Test meet")
            }) { Text("Send test MEET") }
        }

        Text("Log", style = MaterialTheme.typography.titleMedium)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(log) { line ->
                Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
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
