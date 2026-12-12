package com.festmesh.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.festmesh.map.Landmark
import com.festmesh.state.AppState
import com.festmesh.ui.model.Crowds
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.theme.Bp

/**
 * "How busy is it there?" for the place card: a 4-step meter, the level in words, about how many
 * people, which way it's going, and the last hour as a sparkline. Nothing at all when the phone
 * has no crowd data yet (AppState.crowd empty).
 */
@Composable
fun CrowdSection(lm: Landmark, now: Long, modifier: Modifier = Modifier) {
    val crowd by AppState.crowd.collectAsStateWithLifecycle()
    val history by Crowds.history.collectAsStateWithLifecycle()
    if (crowd.isEmpty()) return

    val here = crowd[lm.id]
    val people = here?.phones ?: 0
    val level = Crowds.level(lm, people)
    val color by animateColorAsState(level.color(), tween(300), label = "crowd")
    val samples = history[lm.id].orEmpty()

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Meter(level.ordinal + 1, color)
            Spacer(Modifier.width(10.dp))
            Text(level.label.uppercase(), color = color, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.weight(1f))
            Text(
                if (here == null) "No one counted here" else "${Crowds.peopleLabel(people)} people",
                color = Bp.Label, style = MaterialTheme.typography.titleSmall,
            )
        }
        if (samples.size >= 2) Sparkline(samples, color, Modifier.fillMaxWidth().height(30.dp))
        val trend = when (Crowds.trend(samples)) {
            Crowds.Trend.RISING -> "Filling up"
            Crowds.Trend.FALLING -> "Emptying"
            Crowds.Trend.STEADY -> "Steady"
        }
        val stale = here?.let { now - it.updatedAt > 3 * 60 } == true
        Text(
            listOfNotNull(
                if (samples.size >= 2) trend else null,
                if (stale) "updated ${ageLabel(now, here!!.updatedAt)}" else null,
                "estimated from phones nearby",
            ).joinToString(" · "),
            color = Bp.Label3, style = MaterialTheme.typography.bodySmall,
        )
    }
}

private fun Crowds.Level.color() = when (this) {
    Crowds.Level.QUIET -> Bp.Green
    Crowds.Level.LIVELY -> Bp.Green
    Crowds.Level.BUSY -> Bp.Gold
    Crowds.Level.PACKED -> Bp.Red
}

/** Four rising bars, the first [on] of them lit. */
@Composable
private fun Meter(on: Int, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        for (i in 1..4) {
            Box(
                Modifier.size(width = 5.dp, height = (6 + i * 3).dp)
                    .background(if (i <= on) color else Bp.Edge2, RoundedCornerShape(2.dp)),
            )
        }
    }
}

/** The last hour, scaled to its own low..high (with some floor room) so the shape is readable. */
@Composable
private fun Sparkline(samples: List<Crowds.Sample>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val t0 = samples.first().at
        val span = (samples.last().at - t0).coerceAtLeast(1).toFloat()
        val hi = samples.maxOf { it.people }.toFloat()
        val lo0 = samples.minOf { it.people }.toFloat()
        val lo = (lo0 - (hi - lo0) * 0.4f).coerceAtLeast(0f)
        val range = (hi - lo).coerceAtLeast(1f)
        val pts = samples.map { s ->
            Offset((s.at - t0) / span * size.width, size.height - 2.dp.toPx() - ((s.people - lo) / range) * (size.height - 4.dp.toPx()))
        }
        val line = Path().apply { pts.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
        val area = Path().apply {
            addPath(line)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }
        drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color, radius = 3.dp.toPx(), center = pts.last())
    }
}
