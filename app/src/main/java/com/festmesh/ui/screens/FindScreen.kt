package com.festmesh.ui.screens

import com.festmesh.ui.theme.FmIcons
import com.festmesh.ui.components.SpotBadge
import com.festmesh.ui.components.PlaceBadge
import com.festmesh.map.MapSpot
import com.festmesh.map.Landmark
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.festmesh.map.distanceLabel
import com.festmesh.map.distanceMeters
import com.festmesh.model.GeoPoint
import com.festmesh.ui.components.FriendAvatar
import com.festmesh.ui.components.Tag
import com.festmesh.ui.model.Freshness
import com.festmesh.ui.model.bearingDegrees
import com.festmesh.ui.model.rememberHeading
import com.festmesh.ui.model.turnDegrees
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.DisplayFont
import kotlin.math.abs

/** What the compass points at. [subtitle] e.g. "seen 1 min ago · 2 hops". */
data class FindTarget(
    val name: String,
    val color: Color,
    val position: GeoPoint,
    val subtitle: String,
    val freshness: Freshness = Freshness.FRESH,
    val accuracyM: Int? = null,
    val isPlace: Boolean = false,
    val placeLabel: String? = null, // bubble text for places ("A", "12")
    val landmark: Landmark? = null,  // when finding a place: drawn as its map bubble
    val spotKind: MapSpot.Kind? = null, // when finding a shared spot (meet, SOS, I'm here)
)

/**
 * Full-screen "find" mode: one big arrow towards a friend (or place) and the distance.
 * Made for a dark, packed crowd where reading a map is hard. The arrow follows the phone's own
 * compass; positions come from the mesh (friends) or venue.json (places). Screen stays on.
 */
@Composable
fun FindScreen(target: FindTarget, me: GeoPoint?, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val heading by rememberHeading(me)
    val distance = me?.let { distanceMeters(it, target.position) }
    val bearing = me?.let { bearingDegrees(it, target.position) }
    // "Close" = within the GPS error of both phones (no point pretending to be more precise).
    val closeM = maxOf(12.0, (target.accuracyM ?: 0).toDouble())
    val isClose = distance != null && distance <= closeM

    // Arrow angle on screen: bearing minus heading. Without a compass, north is up.
    val rawAngle = when {
        bearing == null -> 0f
        heading != null -> turnDegrees(heading!!.degrees, bearing)
        else -> bearing
    }
    // Unwrap so the animation always takes the short way round (170° -> -170° is 20°, not 340°).
    var unwrapped by remember { mutableFloatStateOf(rawAngle) }
    LaunchedEffect(rawAngle) {
        val delta = ((rawAngle - unwrapped) % 360f + 540f) % 360f - 180f
        unwrapped += delta
    }
    val angle by animateFloatAsState(unwrapped, tween(180), label = "arrow")

    // A small tick when you turn to face them, and when you arrive.
    val haptics = LocalHapticFeedback.current
    val facing = heading != null && bearing != null && abs(rawAngle) < 12f
    var wasFacing by remember { mutableStateOf(false) }
    LaunchedEffect(facing) {
        if (facing && !wasFacing) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        wasFacing = facing
    }
    LaunchedEffect(isClose) { if (isClose) haptics.performHapticFeedback(HapticFeedbackType.LongPress) }

    val accent = if (isClose) Bp.Green else target.color
    val pulse = rememberInfiniteTransition(label = "pulse")
    val pulseScale by pulse.animateFloat(1f, 1.12f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "p")

    Box(
        Modifier.fillMaxSize().background(Bp.Bg).clickable(enabled = false) {}
            .statusBarsPadding().navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Who / what
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (target.landmark != null) {
                    PlaceBadge(target.landmark, size = 44.dp)
                } else if (target.spotKind != null) {
                    SpotBadge(target.spotKind, size = 44.dp)
                } else if (target.isPlace) {
                    Box(Modifier.size(44.dp).background(target.color, CircleShape), contentAlignment = Alignment.Center) {
                        Text(target.placeLabel ?: "•", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    }
                } else {
                    FriendAvatar(target.name, target.color, size = 44.dp, fresh = target.freshness)
                }
                Column(Modifier.weight(1f)) {
                    Text(target.name, color = Bp.Label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(target.subtitle, color = Bp.Label2, style = MaterialTheme.typography.bodySmall)
                }
                Box(
                    Modifier.size(44.dp).background(Bp.Surface2, CircleShape).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) { Icon(FmIcons.Close, contentDescription = "Close", tint = Bp.Label) }
            }

            if (target.freshness == Freshness.STALE) {
                Spacer(Modifier.height(12.dp))
                Tag("Old position · this is where they last were", color = Bp.Gold)
            }

            Spacer(Modifier.weight(1f))

            // The arrow
            Box(Modifier.fillMaxWidth(0.86f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2, size.height / 2)
                    val r = size.minDimension / 2
                    // Dial: ring + ticks, rotating with the phone so "N" stays north.
                    drawCircle(Bp.Edge2, r - 2.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                    val dial = if (heading != null) -heading!!.degrees else 0f
                    rotate(dial, c) {
                        for (i in 0 until 72) {
                            val long = i % 18 == 0
                            val len = (if (long) 14 else 6).dp.toPx()
                            rotate(i * 5f, c) {
                                drawLine(
                                    if (i == 0) Bp.Red else Bp.Label3,
                                    Offset(c.x, c.y - r + 6.dp.toPx()), Offset(c.x, c.y - r + 6.dp.toPx() + len),
                                    strokeWidth = (if (long) 3f else 1.5f).dp.toPx(),
                                )
                            }
                        }
                    }
                    if (isClose) {
                        // Arrived: no arrow, just a pulsing ring.
                        drawCircle(accent.copy(alpha = 0.25f), r * 0.42f * pulseScale, c)
                        drawCircle(accent, r * 0.42f * pulseScale, c, style = Stroke(4.dp.toPx()))
                    } else if (bearing != null) {
                        rotate(angle, c) {
                            val tip = Offset(c.x, c.y - r * 0.66f)
                            val path = Path().apply {
                                moveTo(tip.x, tip.y)
                                lineTo(c.x + r * 0.30f, c.y + r * 0.28f)
                                lineTo(c.x, c.y + r * 0.12f)
                                lineTo(c.x - r * 0.30f, c.y + r * 0.28f)
                                close()
                            }
                            drawPath(path, accent)
                            drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(2.dp.toPx()))
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // Distance + plain-words direction
            Text(
                when {
                    distance == null -> "—"
                    isClose -> "HERE"
                    else -> distanceLabel(distance).uppercase()
                },
                color = accent, fontFamily = DisplayFont, fontSize = 64.sp, lineHeight = 64.sp,
            )
            Text(
                when {
                    me == null -> "Waiting for your location…"
                    isClose -> if (target.isPlace) "You're there" else "You're very close. Look around!"
                    heading == null -> "No compass on this phone: north is up"
                    else -> directionWords(rawAngle)
                },
                color = Bp.Label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
            )

            Spacer(Modifier.weight(1f))

            Text(
                when {
                    heading?.needsCalibration == true -> "Compass is unsure: wave your phone in a figure 8"
                    else -> "Hold your phone flat or upright in front of you"
                },
                color = if (heading?.needsCalibration == true) Bp.Gold else Bp.Label3,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
            )
        }
    }
}

private fun directionWords(turn: Float): String {
    val a = abs(turn)
    val side = if (turn > 0) "right" else "left"
    return when {
        a < 12f -> "Straight ahead"
        a < 45f -> "Ahead, slightly $side"
        a < 135f -> "To your $side"
        else -> "Behind you"
    }
}
