package com.festmesh.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes
import com.festmesh.ui.theme.ButtonText
import com.festmesh.ui.theme.ButtonTextSmall
import kotlinx.coroutines.launch

enum class PillVariant { PRIMARY, QUIET, GOLD, DANGER }
enum class PillSize(val height: Dp, val hPad: Dp) { S(36.dp, 16.dp), M(48.dp, 22.dp), L(60.dp, 28.dp) }

/** Fully rounded button with a bold sentence-case label (Night Glass). */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: PillVariant = PillVariant.PRIMARY,
    size: PillSize = PillSize.M,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val (bg, fg, edge) = when (variant) {
        PillVariant.PRIMARY -> Triple(Bp.Green, Bp.OnAccent, Color.Transparent)
        PillVariant.QUIET -> Triple(Color(0x1FFFFFFF), Bp.Label, Bp.Edge2)
        PillVariant.GOLD -> Triple(Bp.Gold, Bp.OnAccent, Color.Transparent)
        PillVariant.DANGER -> Triple(Bp.Red.copy(alpha = 0.16f), Bp.Red, Bp.Red)
    }
    Row(
        modifier
            .height(size.height)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(BpShapes.Pill)
            .background(bg)
            .border(1.dp, edge, BpShapes.Pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = size.hPad),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
        Text(
            text,
            color = fg,
            style = if (size == PillSize.S) ButtonTextSmall else ButtonText,
            maxLines = 1,
        )
    }
}

/**
 * Press and hold for [holdMillis] to fire [onConfirmed]. Used for SOS so a phone in a pocket
 * can't raise an alarm. Releasing early cancels and the fill drains back.
 */
@Composable
fun HoldToConfirmButton(
    text: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    holdMillis: Int = 3000,
    color: Color = Bp.Red,
) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val confirm by rememberUpdatedState(onConfirmed)

    Box(
        modifier
            .fillMaxWidth()
            .height(PillSize.L.height)
            .clip(BpShapes.Pill)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color, BpShapes.Pill)
            .semantics { contentDescription = "$text. Press and hold for ${holdMillis / 1000} seconds." }
            .pointerInput(holdMillis) {
                detectTapGestures(onPress = {
                    val fill = scope.launch {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        progress.animateTo(1f, tween(holdMillis, easing = LinearEasing))
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        confirm()
                        progress.snapTo(0f)
                    }
                    tryAwaitRelease()
                    if (fill.isActive) {
                        fill.cancel()
                        scope.launch { progress.animateTo(0f, tween(250)) }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .fillMaxWidth(progress.value)
                .background(color),
        )
        Text(
            if (progress.value > 0f) "Keep holding…" else text,
            color = Bp.Label,
            style = ButtonText,
        )
    }
}
