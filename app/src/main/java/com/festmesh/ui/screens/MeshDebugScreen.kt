package com.festmesh.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.mesh.ChainMode
import com.festmesh.mesh.FakeFriends
import com.festmesh.mesh.Mesh
import com.festmesh.mesh.MeshApi
import com.festmesh.mesh.MeshDebug
import com.festmesh.mesh.MeshLog
import com.festmesh.mesh.Staff
import com.festmesh.model.LocationMode
import com.festmesh.model.SosStatus
import com.festmesh.state.AppState
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.flow.update

/**
 * The demo's proof screen: never cut it. Owned by person A (mesh).
 * The whole tab scrolls (controls first, then the log), so it fits small screens.
 */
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
    val peers by ChainMode.peers.collectAsStateWithLifecycle()
    val allowed by ChainMode.allowed.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }
        }

        item {
            ToggleRow("Chain mode (force multi-hop)", chain) { ChainMode.setEnabled(it) }
        }
        if (chain) {
            item {
                Text(
                    if (peers.isEmpty()) "No phones seen yet" else "Only connect to the ticked phones:",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            items(peers.sorted()) { name ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = name in allowed,
                        onCheckedChange = { on -> ChainMode.allowed.update { if (on) it + name else it - name } },
                    )
                    Text(name)
                }
            }
        }

        item { StaffSection() }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            }
        }

        items(log) { line ->
            Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Test controls for staff mode + SOS receipts (B builds the real staff screen). */
@Composable
private fun StaffSection() {
    val staffMode by AppState.staffMode.collectAsStateWithLifecycle()
    val server by AppState.staffServer.collectAsStateWithLifecycle()
    val alerts by AppState.sosAlerts.collectAsStateWithLifecycle()
    val mySos by AppState.mySos.collectAsStateWithLifecycle()
    val scan = rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents
        if (text != null && !MeshApi.joinStaff(text)) MeshLog.add("not a valid staff QR")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Staff / SOS", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { MeshApi.sendSos() }) { Text("Send test SOS") }
            if (staffMode) {
                OutlinedButton(onClick = { MeshApi.leaveStaff() }) { Text("Leave staff mode") }
            } else {
                OutlinedButton(onClick = {
                    scan.launch(
                        ScanOptions().setPrompt("Scan the staff QR").setBeepEnabled(false).setOrientationLocked(false),
                    )
                }) { Text("Scan staff QR") }
            }
        }
        mySos?.let { Text("My SOS: ${it.status}") }
        // Signed festival offers (model/Offer.kt): test send on the control-room phone, list on all.
        val offers by AppState.offers.collectAsStateWithLifecycle()
        if (staffMode && com.festmesh.mesh.Offers.organiserKey != null) {
            OutlinedButton(onClick = {
                // A real bar from venue.json, so the card shows distance + SHOW ON MAP.
                val bar = com.festmesh.map.Venue.loadedOrNull()?.landmarks
                    ?.filter { it.type == com.festmesh.map.LandmarkType.BAR }?.randomOrNull()
                val id = MeshApi.sendOffer(
                    com.festmesh.model.OfferKind.OFFER,
                    "2-for-1 at ${bar?.name ?: "the bar"}".take(40),
                    "Next 15 min, show this screen.",
                    placeId = bar?.id, radiusM = if (bar != null) 1000 else null, minutes = 15,
                )
                if (id == null) MeshLog.add("test offer not sent (see log)")
            }) { Text("Send test offer (control room)") }
        }
        offers.forEach { o -> Text("${o.kind}: ${o.title}${o.sponsor?.let { " · $it" } ?: ""}") }
        if (staffMode) {
            Text("STAFF MODE: ${Staff.name}")
            Text(
                server?.let { "Control room: ${it.url ?: "no Wi-Fi address yet"}   code ${it.pairCode}" }
                    ?: "Web server off (mesh not running)",
                fontFamily = FontFamily.Monospace,
            )
            if (alerts.isEmpty()) Text("No SOS yet", style = MaterialTheme.typography.bodySmall)
            alerts.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${a.fromName}: ${a.status}, ${a.hops} hop(s)", Modifier.weight(1f))
                    if (a.status != SosStatus.COMING) Button(onClick = { MeshApi.answerSos(a.msgId) }) { Text("Coming") }
                }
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
