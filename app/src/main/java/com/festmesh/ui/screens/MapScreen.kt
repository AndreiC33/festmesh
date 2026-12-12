package com.festmesh.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
 *  - draw assets/festival_map.png on a Canvas (pinch-zoom + pan)
 *  - my dot + friends' pins via MapProjection.toPixel; fade pins to grey as they age;
 *    "2 min ago · 3 hops" label; different icon for isManual (tapped "I'm here")
 *  - tap -> bottom sheet with optional note + Share -> Router.sendOwn(HERE)
 *  - long-press -> drop a meeting point (MEET)
 */
@Composable
fun MapScreen() {
    val friends by AppState.friends.collectAsStateWithLifecycle()
    val me by AppState.myPosition.collectAsStateWithLifecycle()

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Festival map goes here", style = MaterialTheme.typography.headlineSmall)
        Text("Me: ${me ?: "no position yet"}")
        friends.values.forEach { f ->
            Text("${f.name}: ${"%.5f".format(f.position.lat)}, ${"%.5f".format(f.position.lon)} · ${f.hops} hops")
        }
    }
}
