package com.festmesh.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.festmesh.model.Friend
import com.festmesh.ui.model.Freshness
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.freshness
import com.festmesh.ui.model.hopsLabel
import com.festmesh.ui.model.initialOf
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BpShapes

/**
 * Coloured circle with the person's initial. Ages with the position:
 * FRESH = solid, AGING = dimmed, STALE = dashed outline only ("ghost").
 */
@Composable
fun FriendAvatar(
    name: String,
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    fresh: Freshness = Freshness.FRESH,
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
    Box(
        modifier
            .size(size)
            .alpha(if (fresh == Freshness.AGING) 0.55f else 1f)
            .drawBehind {
                if (fresh == Freshness.STALE) {
                    drawCircle(color, radius = this.size.minDimension / 2 - 2f, style = Stroke(width = 3f, pathEffect = dash))
                } else {
                    drawCircle(color)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initialOf(name),
            color = if (fresh == Freshness.STALE) color else Bp.OnAccent,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (size.value * 0.42f).sp,
        )
    }
}

/** Friend row at the bottom of the map: avatar, name, "2 min ago · 3 hops", battery. */
@Composable
fun FriendChip(friend: Friend, nowSec: Long, onClick: () -> Unit, modifier: Modifier = Modifier, battery: Int? = null) {
    val fresh = freshness(nowSec, friend.timestamp)
    Row(
        modifier
            .clip(BpShapes.Pill)
            .background(Bp.Surface2)
            .border(1.dp, Bp.Edge, BpShapes.Pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FriendAvatar(friend.name, Color(friend.colorArgb), fresh = fresh)
        Column {
            Text(friend.name, color = Bp.Label, style = MaterialTheme.typography.titleSmall)
            val parts = listOfNotNull(
                ageLabel(nowSec, friend.timestamp),
                hopsLabel(friend.hops),
                battery?.let { "$it%" },
            )
            Text(parts.joinToString(" · "), color = Bp.Label2, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Small tag like "3 HOPS" or "MEET 23:30". */
@Composable
fun Tag(text: String, color: Color = Bp.Label2, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier
            .clip(CircleShape)
            .border(1.dp, color.copy(alpha = 0.5f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = color,
        style = MaterialTheme.typography.labelSmall,
    )
}
