package com.festmesh.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.state.AppState

/**
 * TODO (app):
 *  - name + colour picker -> AppState.me
 *  - Create group -> GroupCrypto.newGroup, show QR (zxing BarcodeEncoder) of GroupCrypto.toQrString
 *  - Join group -> ScanContract launcher, GroupCrypto.fromQrString -> AppState.group
 *  - live-sharing toggle: On / Off / 1 hour (AppState.liveSharing)
 */
@Composable
fun GroupScreen() {
    val group by AppState.group.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Your group", style = MaterialTheme.typography.headlineSmall)
        Text(group?.name ?: "Not in a group yet")
        Button(onClick = { /* TODO create group + show QR */ }) { Text("Create group") }
        Button(onClick = { /* TODO scan QR to join */ }) { Text("Join with QR") }
    }
}
