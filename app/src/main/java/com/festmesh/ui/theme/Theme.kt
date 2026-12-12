package com.festmesh.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** Night Glass: big, soft corners everywhere. */
object BpShapes {
    val Pill = RoundedCornerShape(percent = 50)   // buttons, chips, status pills
    val Card = RoundedCornerShape(24.dp)          // cards and lists on a screen
    val Panel = RoundedCornerShape(28.dp)         // glass cards floating over the map
    val Sheet = RoundedCornerShape(32.dp)         // bottom sheets (float with a small margin)
    val Small = RoundedCornerShape(16.dp)         // inputs, small tiles
}

private val BpColorScheme = darkColorScheme(
    primary = Bp.Green,
    onPrimary = Bp.OnAccent,
    primaryContainer = Bp.Surface3,
    onPrimaryContainer = Bp.Green,
    secondary = Bp.Gold,
    onSecondary = Bp.OnAccent,
    tertiary = Bp.Magenta,
    onTertiary = Bp.OnAccent,
    error = Bp.Red,
    onError = Bp.Label,
    background = Bp.Bg,
    onBackground = Bp.Label,
    surface = Bp.Bg,
    onSurface = Bp.Label,
    surfaceVariant = Bp.Surface2,
    onSurfaceVariant = Bp.Label2,
    surfaceContainerLowest = Bp.Bg,
    surfaceContainerLow = Bp.Surface,
    surfaceContainer = Bp.Surface,
    surfaceContainerHigh = Bp.Surface2,
    surfaceContainerHighest = Bp.Surface3,
    outline = Bp.Edge2,
    outlineVariant = Bp.Edge,
)

private val BpMaterialShapes = Shapes(
    small = BpShapes.Small,
    medium = BpShapes.Card,
    large = BpShapes.Card,
)

/** Dark only: the festival runs mostly at night, and the organisers' site is dark too. */
@Composable
fun BpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BpColorScheme,
        typography = BpTypography,
        shapes = BpMaterialShapes,
        content = content,
    )
}
