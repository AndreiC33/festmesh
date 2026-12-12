package com.festmesh.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.map.Venue
import com.festmesh.map.distanceMeters
import com.festmesh.mesh.MeshApi
import com.festmesh.model.SosStatus
import com.festmesh.state.AppState
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Staff phone, on every tab except Staff: the newest open SOS as a banner at the top, with
 * "On my way" right on it (MeshApi.answerSos) and a way to the full desk. Closing it hides that
 * one call here; it stays open on the Staff tab. Answered calls (COMING) disappear by themselves.
 */
/** SOS calls closed from the banner on this phone. Shared by every tab (each tab draws its own). */
private val closedSos = MutableStateFlow<Set<Long>>(emptySet())

@Composable
fun BoxScope.StaffSosBanner(onOpenDesk: () -> Unit) {
    val staff by AppState.staffMode.collectAsStateWithLifecycle()
    val alerts by AppState.sosAlerts.collectAsStateWithLifecycle()
    val hidden by closedSos.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) {
        while (true) { delay(15_000); now = System.currentTimeMillis() / 1000 }
    }
    if (!staff) return
    val open = alerts.filter { it.status != SosStatus.COMING && it.msgId !in hidden }
    val a = open.firstOrNull() ?: return                       // sosAlerts is newest first

    val context = LocalContext.current
    val near = remember(a.msgId, a.position) {
        val venue = runCatching { Venue.cached(context) }.getOrNull()
        venue?.landmarks?.minByOrNull { distanceMeters(a.position, it.position) }?.let { lm ->
            val d = distanceMeters(a.position, lm.position).toInt()
            if (d < 15) "at ${lm.name}" else "${d} m from ${lm.name}"
        }
    }
    val ago = ((now - a.timestamp) / 60).let { if (it < 1) "just now" else "$it min ago" }
    val details = listOfNotNull(near, ago, "${a.hops} hop${if (a.hops == 1) "" else "s"}").joinToString(" · ")

    Column(
        Modifier
            .align(Alignment.TopCenter)
            .statusBarsPadding()
            .padding(12.dp)
            .fillMaxWidth()
            .clip(BpShapes.Card)
            .background(Bp.Surface2)
            .border(1.5.dp, Bp.Red, BpShapes.Card)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Bp.Red))
            Spacer(Modifier.width(8.dp))
            Text(
                "SOS · ${a.fromName.take(20)} needs help",
                color = Bp.Label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "✕",
                color = Bp.Label2,
                modifier = Modifier.clip(CircleShape).clickable { closedSos.update { it + a.msgId } }.padding(6.dp),
            )
        }
        Text(details, color = Bp.Label2, style = MaterialTheme.typography.bodySmall)
        if (open.size > 1) {
            Text("+${open.size - 1} more open call${if (open.size > 2) "s" else ""}", color = Bp.Label3, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).clip(BpShapes.Pill).background(Bp.Red)
                    .clickable { MeshApi.answerSos(a.msgId) }.padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("ON MY WAY", color = Bp.Label, fontWeight = FontWeight.Black) }
            Box(
                Modifier.weight(1f).clip(BpShapes.Pill).border(1.dp, Bp.Edge2, BpShapes.Pill)
                    .clickable(onClick = onOpenDesk).padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) { Text("OPEN DESK", color = Bp.Label, fontWeight = FontWeight.Bold) }
        }
    }
}
