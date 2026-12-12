package com.festmesh.ui.components

import dev.chrisbanes.haze.haze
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import com.festmesh.ui.theme.ButtonTextSmall
import androidx.compose.ui.composed
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/**
 * Height from the bottom of the screen to just above the floating tab bar (nav bar + bar + gaps).
 * The map runs under the bar, so its bottom controls pad by this; other tabs already stop above it.
 */
val LocalTabBarSpace = androidx.compose.runtime.compositionLocalOf { 0.dp }

/**
 * What glass panels blur: set by a screen whose background is marked with `Modifier.haze(state)`
 * (the map). null = no blurred background here, panels are plain dark glass.
 * Never provide it inside a bottom sheet or dialog: those are separate windows and can't blur the map.
 */
val LocalGlassHaze = androidx.compose.runtime.staticCompositionLocalOf<HazeState?> { null }

/**
 * Frosted blur on/off for the whole app. false = panels are plain dark glass and Haze does no work
 * (quick way to rule the blur out if a phone gets slow; on Android 11 and older Haze can't blur anyway).
 */
const val GLASS_BLUR = true

/** Marks what glass panels blur ([GLASS_BLUR] off: does nothing). */
fun Modifier.glassSource(state: HazeState): Modifier = if (GLASS_BLUR) haze(state) else this

/** Screen and sheet title: big, extra-bold, sentence case ("Meet up", "The Rollers"). */
@Composable
fun DisplayTitle(text: String, modifier: Modifier = Modifier, color: Color = Bp.Label) {
    Text(text, modifier, color = color, style = MaterialTheme.typography.headlineLarge)
}

/**
 * Night Glass panel: frosted dark glass with a hairline white edge and a soft shadow, for things
 * that float over the map (cards, pills, the tab bar). Over a blurred background ([haze], or
 * [LocalGlassHaze]) the map shows through softly; elsewhere, and on Android 11 and older where
 * Haze can't blur, it is the plain [color].
 */
fun Modifier.glass(
    shape: androidx.compose.ui.graphics.Shape = BpShapes.Panel,
    color: Color = Bp.Glass,
    edge: Color = Bp.GlassEdge,
    elevation: androidx.compose.ui.unit.Dp = 10.dp,
    haze: HazeState? = null,
): Modifier = composed {
    val state = if (GLASS_BLUR) haze ?: LocalGlassHaze.current else null
    Modifier
        .shadow(elevation, shape, clip = false, ambientColor = Color.Black, spotColor = Color.Black)
        .clip(shape)
        .then(if (state != null) Modifier.hazeChild(state, style = frosted(color)) else Modifier.background(color))
        .border(1.dp, edge, shape)
}

/** Blur plus a dark tint strong enough to keep white text readable over the bright sand of the map. */
private fun frosted(color: Color) = HazeStyle(
    backgroundColor = Bp.Bg,
    tint = HazeTint(color.copy(alpha = Bp.GlassTintAlpha)),
    blurRadius = 24.dp,
    noiseFactor = 0.04f,
    fallbackTint = HazeTint(color),
)

/** Small uppercase label above a group of controls. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier, color = Bp.Label3, style = MaterialTheme.typography.labelMedium)
}

/** Rounded dark card with a hairline edge. [floating] = glass card over the map. */
@Composable
fun BpCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    floating: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .then(
                if (floating) Modifier.glass()
                else Modifier.clip(BpShapes.Card).background(Bp.Surface2).border(1.dp, Bp.Edge, BpShapes.Card),
            )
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
            .height(40.dp)
            .glass(BpShapes.Pill)
            .padding(start = 14.dp, end = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PulseDot(alive)
        Text(text, color = if (alive) Bp.Label else Bp.Label2, style = MaterialTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold))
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
            .background(Bp.GlassFill)
            .border(1.dp, Bp.Edge2, BpShapes.Pill)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                (if (fill) Modifier.weight(1f) else Modifier)
                    .height(38.dp)
                    .clip(BpShapes.Pill)
                    .background(if (on) Bp.Green else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(o) }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(o),
                    color = if (on) Bp.OnAccent else Bp.Label2,
                    style = ButtonTextSmall,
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
