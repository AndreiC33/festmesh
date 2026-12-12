package com.festmesh.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
 *  - LazyColumn of AppState.messages (name, text, "3 hops · 1 min ago")
 *  - text field (max 140 bytes) + send -> Router.sendOwn(MSG)
 *  - quick buttons: "Meet at my pin", "At the bar", "Battery low"
 */
@Composable
fun ChatScreen() {
    val messages by AppState.messages.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Group chat", style = MaterialTheme.typography.headlineSmall)
        messages.forEach { m -> Text("${m.senderName}: ${m.text}") }
    }
}
