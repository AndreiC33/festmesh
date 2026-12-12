package com.festmesh.ui.screens

import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.map.MeetPlanner
import com.festmesh.map.Venue
import com.festmesh.mesh.MeshApi
import com.festmesh.state.AppState
import com.festmesh.ui.components.DisplayTitle
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PlaceBadge
import com.festmesh.ui.components.PillSize
import com.festmesh.ui.components.PillVariant
import com.festmesh.ui.components.SectionLabel
import com.festmesh.ui.components.SegmentedPill
import com.festmesh.ui.model.Freshness
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.cleanText
import com.festmesh.ui.model.freshness
import com.festmesh.ui.model.nowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes

private enum class When(val label: String, val minutes: Int?) { NOW("ASAP", null), IN15("In 15 min", 15), IN30("In 30 min", 30) }

/**
 * "Meet up": suggests the 3 fairest named places for everyone with a recent position (me + crew),
 * shows how long each person walks, and sends the chosen one as a normal MEET to the crew.
 * Friends last heard from over 10 min ago (or off site) are left out and listed, so it's clear why.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetSheet(onSent: (placeName: String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val venue = remember { runCatching { Venue.cached(context) }.getOrNull() }
    val friends by AppState.friends.collectAsStateWithLifecycle()
    val me by AppState.me.collectAsStateWithLifecycle()
    val myPos by AppState.myPosition.collectAsStateWithLifecycle()
    val now = remember { nowSeconds() } // a snapshot: suggestions shouldn't jump while you choose

    val meOnSite = venue != null && myPos != null && MeetPlanner.onSite(venue, myPos!!)
    val counted = buildList {
        if (meOnSite) add(MeetPlanner.Person(me?.senderId ?: 0, "You", myPos!!))
        friends.values
            .filter { venue != null && freshness(now, it.timestamp) != Freshness.STALE && MeetPlanner.onSite(venue, it.position) }
            .forEach { add(MeetPlanner.Person(it.senderId, cleanText(it.name, 20), it.position)) }
    }
    val leftOut = friends.values.filter { f -> counted.none { it.id == f.senderId } }
    val suggestions = remember(counted.map { it.id to it.position }) {
        if (venue == null) emptyList() else MeetPlanner.suggest(venue, counted)
    }

    var picked by rememberSaveable { mutableIntStateOf(0) }
    var time by rememberSaveable { mutableStateOf(When.NOW) }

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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DisplayTitle("Meet up")
            Text(
                "The fairest spots for everyone, so nobody crosses the whole festival.",
                style = MaterialTheme.typography.bodyLarge, color = Bp.Label2,
            )

            if (suggestions.isEmpty()) {
                Text(
                    when {
                        myPos == null -> "We need your position first. Wait for GPS (or tap the map in demo mode)."
                        !meOnSite -> "You seem to be away from the festival, so there's no fair spot to suggest yet."
                        else -> "Nobody in your crew has shared a position in the last 10 minutes. Ask them to tap \"I'm here\"."
                    },
                    color = Bp.Gold, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth().background(Bp.Surface2, BpShapes.Card).padding(14.dp),
                )
                PillButton("Close", onClick = onDismiss, variant = PillVariant.QUIET, modifier = Modifier.fillMaxWidth())
                return@Column
            }

            suggestions.forEachIndexed { i, s ->
                val on = i == picked
                Column(
                    Modifier.fillMaxWidth()
                        .background(if (on) Bp.Surface2 else Bp.Surface, BpShapes.Card)
                        .border(if (on) 2.dp else 1.dp, if (on) Bp.Green else Bp.Edge2, BpShapes.Card)
                        .clickable { picked = i }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PlaceBadge(s.place, size = 38.dp)
                        Column(Modifier.weight(1f)) {
                            Text(MeetPlanner.displayName(venue!!, s.place), style = MaterialTheme.typography.titleMedium, color = Bp.Label, fontWeight = FontWeight.Bold)
                            Text(
                                "${s.place.type.label} · everyone there in ~${s.longest.minutes} min",
                                style = MaterialTheme.typography.bodySmall, color = if (on) Bp.Green else Bp.Label2,
                            )
                        }
                        if (i == 0) Text("FAIREST", color = Bp.Green, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    if (on) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            s.walks.sortedBy { it.meters }.forEach { w ->
                                Text(
                                    "${w.person.name} ${w.minutes} min",
                                    color = Bp.Label2, style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.background(Bp.Surface3, BpShapes.Pill).padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (leftOut.isNotEmpty()) {
                Text(
                    "Not counted: " + leftOut.joinToString { "${cleanText(it.name, 20)} (seen ${ageLabel(now, it.timestamp)})" },
                    color = Bp.Label3, style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionLabel("When")
            SegmentedPill(
                options = When.entries.toList(),
                selected = time,
                onSelect = { time = it },
                label = { it.label },
            )

            val choice = suggestions[picked.coerceIn(0, suggestions.lastIndex)]
            PillButton(
                "Send to crew",
                onClick = {
                    val at = time.minutes?.let { nowSeconds() + it * 60L }
                    val name = MeetPlanner.displayName(venue!!, choice.place)
                    MeshApi.dropMeetPoint(choice.place.position, cleanText("Meet at $name", 60), at)
                    onSent(name)
                },
                size = PillSize.L,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
