package com.festmesh.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.festmesh.map.MapDebug
import com.festmesh.mesh.FakeFriends
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.model.LiveSharing
import com.festmesh.state.AppState
import com.festmesh.ui.components.BpCard
import com.festmesh.ui.components.ColorSwatch
import com.festmesh.ui.components.DisplayTitle
import com.festmesh.ui.components.FriendAvatar
import com.festmesh.ui.components.FriendChip
import com.festmesh.ui.components.HoldToConfirmButton
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PillSize
import com.festmesh.ui.components.PillVariant
import com.festmesh.ui.components.SectionLabel
import com.festmesh.ui.components.SegmentedPill
import com.festmesh.ui.components.StatusPill
import com.festmesh.ui.components.Tag
import com.festmesh.ui.model.Freshness
import com.festmesh.ui.model.rememberNowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import com.festmesh.ui.theme.FriendPalette

/**
 * Temporary review screen: every design token and component in one scrollable page,
 * so the look can be checked on a real phone. Remove the DESIGN tab before the demo.
 */
@Composable
fun DesignGalleryScreen() {
    val now = rememberNowSeconds()
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SectionLabel("FestMesh design system")
            Text("FIND YOUR CREW", style = MaterialTheme.typography.displayMedium, color = Bp.Label)
            Text(
                "Tokens from beach-please.ro. Fonts are placeholders until Geist and a Gravity look-alike are bundled.",
                color = Bp.Label2,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Section("Colours") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Swatch("Bg", Bp.Bg); Swatch("Surface", Bp.Surface); Swatch("Surface 2", Bp.Surface2); Swatch("Surface 3", Bp.Surface3)
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Swatch("Me / go", Bp.Green); Swatch("SOS", Bp.Red); Swatch("Meet", Bp.Gold); Swatch("I'm here", Bp.Magenta)
            }
            SectionLabel("Friend colours")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                var picked by remember { mutableIntStateOf(0) }
                FriendPalette.forEachIndexed { i, c -> ColorSwatch(Color(c), selected = i == picked, onClick = { picked = i }) }
            }
        }

        Section("Type") {
            Text("DISPLAY LARGE", style = MaterialTheme.typography.displayLarge, color = Bp.Label)
            Text("HEADLINE · MEET AT BAR 2", style = MaterialTheme.typography.headlineMedium, color = Bp.Label)
            Text("Title · Ana shared her location", style = MaterialTheme.typography.titleMedium, color = Bp.Label)
            Text("Body · Phones pass small encrypted messages to each other, so your crew stays on the map without signal.", style = MaterialTheme.typography.bodyMedium, color = Bp.Label2)
            Text("Small · 2 min ago · 3 hops", style = MaterialTheme.typography.bodySmall, color = Bp.Label3)
        }

        Section("Buttons") {
            PillButton("I'm here", onClick = {}, size = PillSize.L, icon = Icons.Filled.Place, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Send", onClick = {}, icon = Icons.Filled.Send)
                PillButton("Cancel", onClick = {}, variant = PillVariant.QUIET)
                PillButton("Meet here", onClick = {}, variant = PillVariant.GOLD)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Small", onClick = {}, size = PillSize.S)
                PillButton("Quiet", onClick = {}, size = PillSize.S, variant = PillVariant.QUIET)
                PillButton("Disabled", onClick = {}, size = PillSize.S, enabled = false)
            }
            var sosCount by remember { mutableIntStateOf(0) }
            HoldToConfirmButton("Hold for SOS", onConfirmed = { sosCount++ })
            Text("SOS fired $sosCount times (test)", color = Bp.Label3, style = MaterialTheme.typography.bodySmall)
        }

        Section("Status and controls") {
            StatusPill(alive = true, text = "Mesh · 3 nearby · 41 relayed")
            StatusPill(alive = false, text = "Searching for phones…")
            var sharing by remember { mutableStateOf(LiveSharing.ON) }
            SegmentedPill(
                options = listOf(LiveSharing.ON, LiveSharing.ONE_HOUR, LiveSharing.OFF),
                selected = sharing,
                onSelect = { sharing = it },
                label = { when (it) { LiveSharing.ON -> "On"; LiveSharing.ONE_HOUR -> "1 hour"; LiveSharing.OFF -> "Ghost" } },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag("3 hops"); Tag("Meet 23:30", color = Bp.Gold); Tag("SOS", color = Bp.Red)
            }
        }

        Section("People") {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LabeledAvatar("Fresh", Freshness.FRESH)
                LabeledAvatar("Aging", Freshness.AGING)
                LabeledAvatar("Stale", Freshness.STALE)
            }
            val sample = remember(now) {
                listOf(
                    sampleFriend(101, "Ana", FriendPalette[0], now - 30, hops = 0),
                    sampleFriend(102, "Vlad", FriendPalette[1], now - 240, hops = 3),
                    sampleFriend(103, "Ioana", FriendPalette[2], now - 1500, hops = 5),
                )
            }
            sample.forEachIndexed { i, f -> FriendChip(f, now, onClick = {}, battery = listOf(82, 40, 9)[i]) }
        }

        Section("Testing") {
            // Only clears it in memory: the saved profile comes back on the next app start.
            PillButton("Replay onboarding", onClick = { AppState.me.value = null }, variant = PillVariant.QUIET)
            // Outlines every venue.json landmark on the Map tab, to line them up with the printed markers.
            PillButton(
                if (MapDebug.showTapAreas) "Hide map tap areas" else "Show map tap areas",
                onClick = { MapDebug.showTapAreas = !MapDebug.showTapAreas },
                variant = if (MapDebug.showTapAreas) PillVariant.PRIMARY else PillVariant.QUIET,
            )
            // Fake crew: 2 messages, a meet request with answers, then an SOS (starts in 5 s,
            // so you can leave the app and see the notifications).
            PillButton("Play fake crew chat", onClick = { FakeFriends.playScript(5) }, variant = PillVariant.QUIET)
        }

        Section("Cards") {
            BpCard(Modifier.fillMaxWidth()) {
                SectionLabel("Smart meet point")
                Text("BAR 2", style = MaterialTheme.typography.headlineMedium, color = Bp.Gold)
                Text("Everyone there in 4 min or less", color = Bp.Label2, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Tag("Ana 2 min"); Tag("Vlad 4 min") }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DisplayTitle(title)
        content()
    }
}

@Composable
private fun Swatch(name: String, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(64.dp).background(color, BpShapes.Small).border(1.dp, Bp.Edge2, BpShapes.Small))
        Text(name, color = Bp.Label2, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun LabeledAvatar(label: String, fresh: Freshness) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FriendAvatar("Ana", Color(FriendPalette[0]), size = 44.dp, fresh = fresh)
        Text(label, color = Bp.Label3, style = MaterialTheme.typography.labelSmall)
    }
}

private fun sampleFriend(id: Int, name: String, color: Long, ts: Long, hops: Int) = Friend(
    senderId = id,
    name = name,
    colorArgb = color,
    position = GeoPoint(43.95, 28.63),
    timestamp = ts,
    hops = hops,
    isManual = false,
)
