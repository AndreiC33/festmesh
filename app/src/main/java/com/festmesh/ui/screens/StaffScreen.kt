package com.festmesh.ui.screens

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.map.MapSpot
import com.festmesh.map.Venue
import com.festmesh.map.distanceLabel
import com.festmesh.map.distanceMeters
import com.festmesh.mesh.MeshApi
import com.festmesh.model.GeoPoint
import com.festmesh.model.SosAlert
import com.festmesh.model.SosStatus
import com.festmesh.model.StaffServer
import com.festmesh.state.AppState
import com.festmesh.ui.components.BpCard
import com.festmesh.ui.components.DisplayTitle
import com.festmesh.ui.components.HoldToConfirmButton
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PillSize
import com.festmesh.ui.components.PillVariant
import com.festmesh.ui.components.PulseDot
import com.festmesh.ui.components.SectionLabel
import com.festmesh.ui.components.Tag
import com.festmesh.ui.model.Nav
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.cleanText
import com.festmesh.ui.model.hopsLabel
import com.festmesh.ui.model.nowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import com.festmesh.ui.theme.DisplayFont
import com.festmesh.ui.theme.FmIcons
import kotlinx.coroutines.delay

/**
 * Staff tab (only while AppState.staffMode is on): the SOS desk on a staff phone.
 *  - the control-room link + pairing code for a laptop on the same Wi-Fi (A's server, B's page)
 *  - every SOS this phone can read, open calls first, with "On my way" (MeshApi.answerSos)
 * The SOS text (fromName) comes from strangers: shown as plain text, cleaned and capped.
 */
@Composable
fun StaffScreen() {
    val alerts by AppState.sosAlerts.collectAsStateWithLifecycle()
    val server by AppState.staffServer.collectAsStateWithLifecycle()
    val me by AppState.myPosition.collectAsStateWithLifecycle()
    val stats by AppState.meshStats.collectAsStateWithLifecycle()
    val venue = Venue.cached(LocalContext.current)

    var now by remember { mutableLongStateOf(nowSeconds()) }
    LaunchedEffect(Unit) { while (true) { now = nowSeconds(); delay(5_000) } }

    // Open calls first (newest first), then the ones someone is already going to.
    val sorted = remember(alerts) {
        alerts.sortedWith(compareBy<SosAlert> { it.status == SosStatus.COMING }.thenByDescending { it.timestamp })
    }
    val open = alerts.count { it.status != SosStatus.COMING }

    LazyColumn(
        Modifier.fillMaxSize().background(Bp.Bg),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "head") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("Staff phone")
                DisplayTitle("SOS desk")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PulseDot(alive = stats.neighbours > 0, modifier = Modifier.size(8.dp))
                    Text(
                        if (stats.neighbours > 0) "Listening · ${stats.neighbours} phones in range" else "Listening · no phones in range yet",
                        color = Bp.Label2, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        item(key = "control") { ControlRoomCard(server) }

        item(key = "label") {
            SectionLabel(if (open > 0) "Open calls · $open" else "SOS calls")
        }

        if (sorted.isEmpty()) {
            item(key = "empty") {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(64.dp).background(Bp.Surface2, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(FmIcons.Shield, contentDescription = null, tint = Bp.Green, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("No calls right now", color = Bp.Label, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "An SOS from anyone at the festival shows up here as soon as it reaches this phone.",
                        color = Bp.Label3, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                    )
                }
            }
        }

        items(sorted, key = { it.msgId }) { a ->
            SosCallCard(a, me, venue, now, Modifier.animateItem())
        }

        item(key = "leave") {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HoldToConfirmButton("Hold to stop staff mode", onConfirmed = { MeshApi.leaveStaff() })
                Text(
                    "This phone forgets the staff key and stops the control-room link.",
                    color = Bp.Label3, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ControlRoomCard(server: StaffServer?) {
    BpCard(Modifier.fillMaxWidth()) {
        SectionLabel("Control room")
        if (server == null) {
            Text("Starting…", color = Bp.Label2, style = MaterialTheme.typography.bodyMedium)
            return@BpCard
        }
        val url = server.url
        Text(
            url?.removePrefix("http://") ?: "No Wi-Fi yet",
            color = if (url != null) Bp.Label else Bp.Gold,
            style = MaterialTheme.typography.titleLarge,
            fontFamily = if (url != null) FontFamily.Monospace else null,
        )
        Text(
            if (url != null) "Open this address on a laptop on the same Wi-Fi, then type the code."
            else "Turn on this phone's hotspot (or join a Wi-Fi) and connect the control-room laptop to it.",
            color = Bp.Label2, style = MaterialTheme.typography.bodySmall,
        )
        Row(
            Modifier.fillMaxWidth().background(Bp.Bg, BpShapes.Small).border(1.dp, Bp.Edge2, BpShapes.Small)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("CODE", color = Bp.Label3, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
            Text(
                server.pairCode.chunked(3).joinToString(" "),
                color = Bp.Green, fontFamily = DisplayFont, fontSize = 34.sp, letterSpacing = 3.sp,
            )
        }
    }
}

@Composable
private fun SosCallCard(a: SosAlert, me: GeoPoint?, venue: Venue, now: Long, modifier: Modifier = Modifier) {
    val name = cleanText(a.fromName, 20).ifBlank { "Someone" }
    val coming = a.status == SosStatus.COMING
    val accent = if (coming) Bp.Label3 else Bp.Red
    val nearest = venue.landmarks.minByOrNull { distanceMeters(a.position, it.position) }
    val where = listOfNotNull(
        nearest?.let { "${distanceLabel(distanceMeters(a.position, it.position))} from ${it.name}" },
        // Only when this phone is on site (a staff phone at home would say "213 km from you").
        me?.let { distanceMeters(me, a.position) }?.takeIf { it < 3_000 }?.let { "${distanceLabel(it)} from you" },
    ).joinToString(" · ")
    val facts = listOfNotNull(
        "Sent ${ageLabel(now, a.timestamp)}",
        hopsLabel(a.hops),
        a.accuracyM?.let { "±$it m" },
        a.battery?.let { "$it% battery" },
    ).joinToString(" · ")

    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min).animateContentSize()
            .background(if (coming) Bp.Surface else Bp.Red.copy(alpha = 0.08f), BpShapes.Card)
            .border(1.dp, if (coming) Bp.Edge else Bp.Red.copy(alpha = 0.6f), BpShapes.Card),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(accent))
        Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(name, color = Bp.Label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                Tag(if (coming) "On the way" else "Needs help", color = if (coming) Bp.Green else Bp.Red)
            }
            if (where.isNotEmpty()) Text(where, color = Bp.Label, style = MaterialTheme.typography.bodyMedium)
            Text(facts, color = Bp.Label3, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!coming) {
                    PillButton(
                        "On my way", onClick = { MeshApi.answerSos(a.msgId) },
                        size = PillSize.S, variant = PillVariant.DANGER, icon = FmIcons.Navigate,
                    )
                }
                PillButton(
                    "Map", size = PillSize.S, variant = PillVariant.QUIET, icon = FmIcons.Map,
                    onClick = {
                        Nav.showOnMap(MapSpot(a.position, "SOS · $name", "Sent ${ageLabel(nowSeconds(), a.timestamp)} · ${hopsLabel(a.hops)}", MapSpot.Kind.SOS))
                    },
                )
            }
        }
    }
}
