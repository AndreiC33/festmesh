package com.festmesh.ui.screens

import androidx.compose.material3.BottomSheetDefaults
import com.festmesh.ui.theme.FmIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.festmesh.map.Venue
import com.festmesh.map.distanceLabel
import com.festmesh.map.distanceMeters
import com.festmesh.mesh.MeshApi
import com.festmesh.model.GeoPoint
import com.festmesh.ui.components.DisplayTitle
import com.festmesh.ui.components.PillButton
import com.festmesh.ui.components.PillSize
import com.festmesh.ui.model.HERE_NOTE_MAX_BYTES
import com.festmesh.ui.model.cleanText
import com.festmesh.ui.model.nameBytes
import com.festmesh.ui.model.nowSeconds
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import kotlinx.coroutines.delay

/** Router rule (mesh/Router.kt): max one HERE per person every 10 s. The UI shows it instead of silently dropping. */
private const val HERE_COOLDOWN_SECONDS = 10L

private val QuickNotes = listOf("At the bar", "Front left", "By the sound desk", "At the entrance", "Leaving soon")

/**
 * "I'm here": share my current spot with the crew, with an optional short note.
 * The note travels inside the encrypted HERE packet, so only the crew can read it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HereSheet(
    venue: Venue,
    me: GeoPoint?,
    demoMode: Boolean,
    lastShareAt: Long,
    onShared: (sharedAtSec: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val focus = LocalFocusManager.current
    var note by rememberSaveable { mutableStateOf("") }

    // Seconds left before another share is allowed; ticks down while the sheet is open.
    var now by remember { mutableLongStateOf(nowSeconds()) }
    val wait = (lastShareAt + HERE_COOLDOWN_SECONDS - now).coerceAtLeast(0)
    LaunchedEffect(lastShareAt) {
        while (true) { now = nowSeconds(); delay(500) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
            DisplayTitle("I'm here")
            Text(
                "Your crew gets a pin at your spot, with an optional note.",
                style = MaterialTheme.typography.bodyLarge,
                color = Bp.Label2,
            )

            // Where am I? Nearest landmark makes the pin easy to find in a crowd.
            if (me != null) {
                val nearest = venue.landmarks.minByOrNull { distanceMeters(me, it.position) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(FmIcons.Pin, contentDescription = null, tint = Bp.Green)
                    Text(
                        if (nearest != null) "Your spot · ${distanceLabel(distanceMeters(me, nearest.position))} from ${nearest.name}" else "Your spot",
                        style = MaterialTheme.typography.titleSmall,
                        color = Bp.Label,
                    )
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().clip(BpShapes.Card).background(Bp.Surface2).border(1.dp, Bp.Edge2, BpShapes.Card).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(FmIcons.Sos, contentDescription = null, tint = Bp.Label)
                    Text(
                        if (demoMode) "No position yet. Close this and tap the map to set your spot."
                        else "No position yet. GPS is still looking for you.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Bp.Label,
                    )
                }
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = cleanText(it, HERE_NOTE_MAX_BYTES) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Note (optional)") },
                placeholder = { Text("Left of the sound desk") },
                supportingText = { Text("${nameBytes(note)}/$HERE_NOTE_MAX_BYTES", color = Bp.Label3) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                shape = BpShapes.Small,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Bp.Label,
                    unfocusedTextColor = Bp.Label,
                    focusedContainerColor = Bp.Surface2,
                    unfocusedContainerColor = Bp.Surface2,
                    focusedBorderColor = Bp.Green,
                    unfocusedBorderColor = Bp.Edge2,
                    focusedLabelColor = Bp.Green,
                    unfocusedLabelColor = Bp.Label3,
                    focusedPlaceholderColor = Bp.Label3,
                    unfocusedPlaceholderColor = Bp.Label3,
                    cursorColor = Bp.Green,
                ),
            )

            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickNotes.forEach { q ->
                    Text(
                        q,
                        Modifier
                            .clip(BpShapes.Pill)
                            .background(if (note == q) Bp.Green else Bp.Surface2)
                            .border(1.dp, Bp.Edge2, BpShapes.Pill)
                            .clickable(role = Role.Button) { note = q }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (note == q) Bp.OnAccent else Bp.Label,
                    )
                }
            }

            PillButton(
                text = if (wait > 0) "Wait $wait s" else "Share my spot",
                onClick = {
                    val pos = me ?: return@PillButton
                    MeshApi.shareHere(pos, note.trim().ifBlank { null })
                    onShared(nowSeconds())
                },
                enabled = me != null && wait == 0L,
                icon = FmIcons.Pin,
                size = PillSize.L,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
