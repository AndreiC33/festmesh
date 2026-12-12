package com.festmesh.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.festmesh.map.Landmark
import com.festmesh.map.LandmarkType
import com.festmesh.map.MapSpot
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.FmIcons

/** Line icon for a place type (used when the place has no printed number / letter). */
fun LandmarkType.icon(): ImageVector = when (this) {
    LandmarkType.STAGE -> FmIcons.Mic
    LandmarkType.BAR -> FmIcons.Cocktail
    LandmarkType.FOOD -> FmIcons.Food
    LandmarkType.MEDIC -> FmIcons.Cross
    LandmarkType.TOILETS -> FmIcons.Toilet
    LandmarkType.ENTRANCE -> FmIcons.Door
    LandmarkType.CHILL -> FmIcons.Wave
    LandmarkType.EXPERIENCE -> FmIcons.Spark
    LandmarkType.SPORT -> FmIcons.Ball
    LandmarkType.MUSIC -> FmIcons.Note
    LandmarkType.SHOP, LandmarkType.FASHION -> FmIcons.Bag
    LandmarkType.PARTNER -> FmIcons.Star
    LandmarkType.CAFE -> FmIcons.Cup
    LandmarkType.SERVICE -> FmIcons.Info
    LandmarkType.CAMPING, LandmarkType.OTHER -> FmIcons.Dot
}

/**
 * A place as the official map prints it: coloured bubble with its number / letter, or the
 * bar / WC / first-aid icon. Same look in cards, search, meet-up and the compass.
 */
@Composable
fun PlaceBadge(lm: Landmark, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val bg = lm.color ?: Bp.Surface3
    Box(modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        val label = lm.label
        when {
            label != null -> Text(
                label, color = Color.White, fontWeight = FontWeight.Black,
                fontSize = (size.value * if (label.length >= 2) 0.36f else 0.46f).sp,
            )
            else -> Icon(
                when (lm.icon) {
                    "bar" -> FmIcons.Cocktail
                    "wc" -> FmIcons.Toilet
                    "plus" -> FmIcons.Cross
                    else -> lm.type.icon()
                },
                contentDescription = null,
                tint = if (lm.color != null) Color.White else Bp.Label,
                modifier = Modifier.size(size * 0.52f),
            )
        }
    }
}

fun MapSpot.Kind.color(): Color = when (this) {
    MapSpot.Kind.MEET -> Bp.Gold
    MapSpot.Kind.SOS -> Bp.Red
    MapSpot.Kind.HERE -> Bp.Magenta
}

fun MapSpot.Kind.icon(): ImageVector = when (this) {
    MapSpot.Kind.MEET -> FmIcons.Flag
    MapSpot.Kind.SOS -> FmIcons.Sos
    MapSpot.Kind.HERE -> FmIcons.Pin
}

/** Spot badge in the people-pin style: black disc, coloured ring, coloured icon. */
@Composable
fun SpotBadge(kind: MapSpot.Kind, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val c = kind.color()
    Box(
        modifier.size(size).background(Color.Black, CircleShape).border(2.5.dp, c, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(kind.icon(), contentDescription = null, tint = c, modifier = Modifier.size(size * 0.5f)) }
}
