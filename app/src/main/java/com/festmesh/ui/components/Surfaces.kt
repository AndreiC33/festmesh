package com.festmesh.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes

/** Big condensed all-caps heading, like the section titles on beach-please.ro. */
@Composable
fun DisplayTitle(text: String, modifier: Modifier = Modifier, color: Color = Bp.Label) {
    Text(text.uppercase(), modifier, color = color, style = MaterialTheme.typography.headlineLarge)
}

/** Small uppercase label above a group of controls. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, color = Bp.Label3, style = MaterialTheme.typography.labelMedium)
}

/** Raised dark card with a hairline edge. */
@Composable
fun BpCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .clip(BpShapes.Card)
            .background(Bp.Surface2)
            .border(1.dp, Bp.Edge, BpShapes.Card)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Dot that pulses while [alive]. Green = mesh connected, grey = nobody in range. */
@Composable
fun PulseDot(alive: Boolean, modifier: Modifier = Modifier, color: Color = Bp.Green) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Restart),
        label = "pulse",
    )
    val c = if (alive) color else Bp.Label3
    Box(
        modifier
            .size(10.dp)
            .drawBehind {
                if (alive) {
                    drawCircle(c.copy(alpha = 0.5f * (1f - pulse)), radius = size.minDimension / 2 * (1f + 1.2f * pulse))
                }
                drawCircle(c)
            },
    )
}

/** The map's top status: "● MESH · 3 NEARBY · 41 RELAYED". */
@Composable
fun StatusPill(alive: Boolean, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(36.dp)
            .clip(BpShapes.Pill)
            .background(Bp.Surface.copy(alpha = 0.85f))
            .border(1.dp, Bp.Edge2, BpShapes.Pill)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulseDot(alive)
        Text(text.uppercase(), color = if (alive) Bp.Label else Bp.Label2, style = MaterialTheme.typography.labelMedium)
    }
}

/** ON / 1H / OFF style switch made of pills. */
@Composable
fun <T> SegmentedPill(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    fill: Boolean = false, // true: stretch to the width, equal segments
) {
    Row(
        modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier)
            .clip(BpShapes.Pill)
            .background(Bp.Surface2)
            .border(1.dp, Bp.Edge, BpShapes.Pill)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .height(36.dp)
                    .clip(BpShapes.Pill)
                    .background(if (on) Bp.Green else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(o) }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o).uppercase(),
                    color = if (on) Bp.OnAccent else Bp.Label2,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** Small round colour swatch, used in the colour picker. */
@Composable
fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(2.dp, if (selected) Bp.Label else Color.Transparent, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(role = Role.RadioButton, onClick = onClick),
    )
}
