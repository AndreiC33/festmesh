package com.festmesh.ui.screens

import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.map.Venue
import com.festmesh.map.distanceLabel
import com.festmesh.map.distanceMeters
import com.festmesh.mesh.MeshApi
import com.festmesh.model.GeoPoint
import com.festmesh.model.MySos
import com.festmesh.model.SosStatus
import com.festmesh.state.AppState
import com.festmesh.ui.components.DisplayTitle
import com.festmesh.ui.components.HoldToConfirmButton
import com.festmesh.ui.components.PulseDot
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.nowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import com.festmesh.ui.theme.FmIcons

/** An SOS older than this no longer shows as "active" on the map. */
const val SOS_ACTIVE_SECONDS = 60 * 60L

fun MySos.isActive(now: Long = nowSeconds()) = now - timestamp < SOS_ACTIVE_SECONDS

/**
 * SOS: hold for 3 s (no pocket-dials) to send my spot to my crew AND to festival staff
 * (MeshApi.sendSos). While an SOS is active the sheet shows where it stands instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SosSheet(venue: Venue, me: GeoPoint?, demoMode: Boolean, onDismiss: () -> Unit) {
    val mine by AppState.mySos.collectAsStateWithLifecycle()
    val active = mine?.takeIf { it.isActive() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // Night Glass: a rounded glass sheet that floats a little above the screen edges.
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
        shape = BpShapes.Sheet,
        containerColor = Bp.GlassSheet,
        contentColor = Bp.Label,
        scrimColor = Bp.Bg.copy(alpha = 0.6f),
        dragHandle = { BottomSheetDefaults.DragHandle(width = 40.dp, height = 5.dp, color = Bp.Label3) },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            DisplayTitle("SOS", color = Bp.Red)
            if (active != null) {
                SosProgress(active)
            } else {
                Text(
                    "Sends your spot to your crew and to festival staff, phone to phone, even with no signal.",
                    style = MaterialTheme.typography.bodyLarge, color = Bp.Label2,
                )
            }

            if (me != null) {
                val nearest = venue.landmarks.minByOrNull { distanceMeters(me, it.position) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(FmIcons.Pin, contentDescription = null, tint = Bp.Red)
                    Text(
                        if (nearest != null) "Your spot · ${distanceLabel(distanceMeters(me, nearest.position))} from ${nearest.name}" else "Your spot",
                        style = MaterialTheme.typography.titleSmall, color = Bp.Label,
                    )
                }
                HoldToConfirmButton(
                    if (active != null) "Hold to send again" else "Hold to send SOS",
                    onConfirmed = { MeshApi.sendSos(); onDismiss() },
                )
                Text(
                    "For emergencies only. Staff see your name and where you are.",
                    style = MaterialTheme.typography.bodySmall, color = Bp.Label3,
                )
            } else {
                Text(
                    if (demoMode) "No position yet. Close this and tap the map to set your spot."
                    else "No position yet. GPS is still looking for you. Find a steward or call 112 if you can.",
                    style = MaterialTheme.typography.bodyMedium, color = Bp.Label,
                    modifier = Modifier.fillMaxWidth().background(Bp.Surface2, BpShapes.Card)
                        .border(1.dp, Bp.Edge2, BpShapes.Card).padding(14.dp),
                )
            }
        }
    }
}

/** Sent → Received by staff → Help coming, as three steps with a line between them. */
@Composable
fun SosProgress(s: MySos, modifier: Modifier = Modifier) {
    val step = when (s.status) { SosStatus.SENT -> 0; SosStatus.DELIVERED -> 1; SosStatus.COMING -> 2 }
    val title = when (s.status) {
        SosStatus.SENT -> "Looking for staff…"
        SosStatus.DELIVERED -> "Staff received your SOS"
        SosStatus.COMING -> "Help is on the way"
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PulseDot(alive = step < 2, color = if (step == 2) Bp.Green else Bp.Red, modifier = Modifier.size(10.dp))
            Text(title, color = Bp.Label, style = MaterialTheme.typography.titleMedium)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf("Sent", "Received", "Coming").forEachIndexed { i, label ->
                val on = i <= step
                val c by animateColorAsState(if (on) (if (step == 2) Bp.Green else Bp.Red) else Bp.Edge2, tween(300), label = "step")
                if (i > 0) Box(Modifier.weight(1f).height(2.dp).background(if (i <= step) c else Bp.Edge2))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(12.dp).background(if (on) c else Color.Transparent, CircleShape).border(2.dp, c, CircleShape))
                }
                Text(
                    label.uppercase(),
                    color = if (on) Bp.Label else Bp.Label3,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = 6.dp, end = 6.dp),
                )
            }
        }
        Text(
            when (s.status) {
                SosStatus.SENT -> "Sent ${ageLabel(nowSeconds(), s.timestamp)}. Your crew has it; it's hopping towards staff."
                SosStatus.DELIVERED -> "A staff phone has your location. Stay where you are if you can."
                SosStatus.COMING -> "Someone from the festival is coming to you. Stay where you are if you can."
            },
            color = Bp.Label2, style = MaterialTheme.typography.bodySmall,
        )
    }
}
