package com.festmesh.map

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.festmesh.model.Friend
import com.festmesh.model.GeoPoint
import com.festmesh.ui.model.Freshness
import com.festmesh.ui.model.ageLabel
import com.festmesh.ui.model.freshness
import com.festmesh.ui.model.initialOf
import com.festmesh.ui.theme.Bp
import com.festmesh.ui.theme.BodyFont
import kotlin.math.max

/** What's selected on the map: a friend (by senderId) or a landmark (by id). */
sealed interface MapSelection {
    data class OfFriend(val senderId: Int) : MapSelection
    data class OfLandmark(val id: String) : MapSelection
}

/**
 * Pan / zoom state. World coordinates = map-image pixels.
 * screen = world * scale + offset
 */
@Stable
class MapCamera {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var viewport by mutableStateOf(Size.Zero)
        private set
    /** Most zoomed-out view: the map just fills the screen. You can never see past its edges. */
    var fitScale = 1f
        private set
    private var mapSize = Size.Zero
    private var ready = false

    /**
     * Deepest zoom: 2.5 screen pixels per map pixel (at least 3x the fitted view). The bubbles are
     * vectors and stay sharp, but the picture under them only gets blurrier past that.
     */
    private val maxScale get() = max(fitScale * 3f, 2.5f)

    fun toScreen(world: Offset) = world * scale + offset
    fun toWorld(screen: Offset) = (screen - offset) / scale

    /**
     * The map behaves like a map layer, not a picture: it always covers the whole screen (a landscape
     * map on a portrait phone fills the height, you pan sideways), centred on first layout.
     * Later size changes (keyboard, rotation) keep the view.
     */
    internal fun onLayout(view: Size, map: Size) {
        viewport = view
        mapSize = map
        fitScale = max(view.width / map.width, view.height / map.height)
        if (!ready) {
            ready = true
            scale = fitScale
            offset = Offset((view.width - map.width * scale) / 2, (view.height - map.height * scale) / 2)
        } else {
            scale = scale.coerceIn(fitScale, maxScale)
            offset = clamp(offset)
        }
    }

    internal fun transform(centroid: Offset, pan: Offset, zoom: Float) {
        val newScale = (scale * zoom).coerceIn(fitScale, maxScale)
        val newOffset = (offset - centroid) * (newScale / scale) + centroid + pan
        scale = newScale
        offset = clamp(newOffset)
    }

    /** Smoothly centre [world] on screen, zooming in to at least [minScaleFactor] x the fitted view. */
    suspend fun animateTo(world: Offset, minScaleFactor: Float = 1.6f) {
        val s0 = scale
        val o0 = offset
        val s1 = max(scale, fitScale * minScaleFactor).coerceAtMost(maxScale)
        val o1 = clamp(Offset(viewport.width / 2, viewport.height / 2) - world * s1, s1)
        animate(0f, 1f, animationSpec = tween(450, easing = FastOutSlowInEasing)) { v, _ ->
            scale = s0 + (s1 - s0) * v
            offset = o0 + (o1 - o0) * v
        }
    }

    /** Keep the map covering the whole screen: no empty space past its edges. */
    private fun clamp(o: Offset, s: Float = scale): Offset {
        val w = mapSize.width * s
        val h = mapSize.height * s
        fun axis(v: Float, view: Float, size: Float) =
            if (size <= view) (view - size) / 2 else v.coerceIn(view - size, 0f)
        return Offset(axis(o.x, viewport.width, w), axis(o.y, viewport.height, h))
    }
}

@Composable
fun rememberMapCamera(): MapCamera = remember { MapCamera() }

/**
 * The festival map: background (official image, or a placeholder drawing), landmarks,
 * friends' pins and my position. Pins keep the same size on screen at any zoom level.
 */
@Composable
fun FestivalMap(
    venue: Venue,
    image: ImageBitmap?,          // restyled map from MapRenderer; null = still loading / no image
    friends: List<Friend>,
    me: GeoPoint?,
    nowSec: Long,
    selection: MapSelection?,
    camera: MapCamera,
    onTapFriend: (Friend) -> Unit,
    onTapLandmark: (Landmark) -> Unit,
    onTapEmpty: (GeoPoint) -> Unit,
    modifier: Modifier = Modifier,
    showTapAreas: Boolean = false, // debug: outline every landmark's tap area to check positions
    meetSpots: List<GeoPoint> = emptyList(), // active meet points: small gold pins
    spot: MapSpot? = null,                   // "Show on map" target: big pulsing pin
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val pulse by rememberInfiniteTransition(label = "me").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Restart), label = "me",
    )

    // Gesture handlers read the latest lists through these.
    val currentFriends by rememberUpdatedState(friends)
    val tapFriend by rememberUpdatedState(onTapFriend)
    val tapLandmark by rememberUpdatedState(onTapLandmark)
    val tapEmpty by rememberUpdatedState(onTapEmpty)

    val bubbleText = remember(measurer) { BubbleText(measurer) }
    val placeNames = remember(measurer, density) { PlaceNameText(measurer, (130 * density.density).toInt()) }
    val friendHit = with(density) { 30f * this.density }
    val landmarkHit = with(density) { 24f * this.density }

    // Three layers, each with its own graphicsLayer so it's recorded and redrawn on its own:
    //  1. the map (background, bubbles, names): only redraws when the camera, selection or data change
    //  2. the pulsing halos: the only part that animates every frame, and it's just two circles
    //  3. people and pins on top
    // (One Canvas for everything made the pulse redraw the whole map ~50 times a second, which kept
    // the main thread busy and slowed the mesh, whose callbacks run on the same thread.)
    Box(
        modifier
            .onSizeChanged { camera.onLayout(Size(it.width.toFloat(), it.height.toFloat()), Size(venue.mapWidth, venue.mapHeight)) }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ -> camera.transform(centroid, pan, zoom) }
            }
            .pointerInput(venue) {
                detectTapGestures { tap ->
                    val f = currentFriends
                        .map { it to camera.toScreen(venue.projection.toPixel(it.position)) }
                        .filter { (_, p) -> (p - tap).getDistance() < friendHit }
                        .minByOrNull { (_, p) -> (p - tap).getDistance() }
                    if (f != null) { tapFriend(f.first); return@detectTapGestures }
                    val l = venue.landmarks
                        .map { it to camera.toScreen(it.pixel) }
                        .filter { (lm, p) -> (p - tap).getDistance() < max(lm.radius * camera.scale, landmarkHit * 0.6f) }
                        .minByOrNull { (_, p) -> (p - tap).getDistance() }
                    if (l != null) { tapLandmark(l.first); return@detectTapGestures }
                    tapEmpty(venue.projection.toGeo(camera.toWorld(tap)))
                }
            },
    ) {
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val dp = density.density

        // 1. Background, in world coordinates (zooms with the map).
        withTransform({
            translate(camera.offset.x, camera.offset.y)
            scale(camera.scale, camera.scale, pivot = Offset.Zero)
        }) {
            when {
                image != null -> drawImage(
                    image,
                    dstSize = IntSize(venue.mapWidth.toInt(), venue.mapHeight.toInt()),
                    filterQuality = FilterQuality.High,
                )
                venue.mapImage != null -> drawRect(Bp.Surface, size = Size(venue.mapWidth, venue.mapHeight)) // loading
                else -> drawPlaceholderMap(venue.mapWidth, venue.mapHeight, 1f / camera.scale)
            }
        }

        // 2. The printed bubbles, redrawn as vectors exactly over the print: same place, same size
        //    at every zoom, but sharp. This is what makes the image read as a map, not a photo.
        val showLabels = camera.scale > camera.fitScale * 1.5f
        val labelRects = ArrayList<Rect>()
        val selectedLm = (selection as? MapSelection.OfLandmark)?.id
        venue.landmarks.forEach { lm ->
            val p = camera.toScreen(lm.pixel)
            if (!size.toRect().inflate(80 * dp).contains(p)) return@forEach
            when {
                showTapAreas -> drawTapArea(lm, p, landmarkHit, dp, measurer)
                lm.radius > 0f -> drawBubble(lm, p, camera.scale, dp, bubbleText)
                image == null && venue.drawLandmarks && !lm.printed ->
                    drawLandmark(lm, p, dp, measurer, showLabel = showLabels || lm.type == LandmarkType.STAGE, selected = lm.id == selectedLm)
            }
        }
        // Place names, like a map app: only for the big places, only when zoomed in, never overlapping.
        if (image != null && !showTapAreas) {
            // Names never cover a bubble: every readable bubble on screen counts as taken space.
            venue.landmarks.forEach { lm ->
                val r = lm.radius * camera.scale
                if (r >= 4.5f * dp) labelRects += Rect(camera.toScreen(lm.pixel), r)
            }
            venue.landmarks.sortedByDescending { it.radius }.forEach { lm ->
                if (lm.radius < 15f || lm.label == null) return@forEach
                val r = lm.radius * camera.scale
                if (r < 9 * dp) return@forEach
                drawPlaceName(lm, camera.toScreen(lm.pixel), r, dp, placeNames, labelRects)
            }
        }
        // Selected place: black ring (green would vanish on the lime map).
        venue.landmarks.firstOrNull { it.id == selectedLm }?.let { lm ->
            val p = camera.toScreen(lm.pixel)
            val r = max(lm.radius * camera.scale, 10 * dp) + 4 * dp
            drawCircle(Color.Black, r, p, style = Stroke(width = 3f * dp))
            drawCircle(Color.White, r + 2.5f * dp, p, style = Stroke(width = 1.5f * dp))
        }

        // Soft shade at the top and bottom, under the floating status pill / chips / button,
        // so the app's controls sit on the map like in a map app instead of on a busy poster.
        if (image != null) {
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), endY = 90 * dp), size = Size(size.width, 90 * dp))
            val h = 170 * dp
            drawRect(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), startY = size.height - h, endY = size.height),
                topLeft = Offset(0f, size.height - h), size = Size(size.width, h),
            )
        }

        meetSpots.forEach { m ->
            if (spot == null || spot.position != m) drawSpotPin(camera.toScreen(venue.projection.toPixel(m)), Bp.Gold, dp, pulse = null, scale = 0.75f)
        }

    }

    // 2. Pulsing halos: the only thing that moves every frame, so it gets a layer of its own.
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val dp = density.density
        if (me != null) drawMeHalo(camera.toScreen(venue.projection.toPixel(me)), dp, pulse)
        spot?.let { drawSpotHalo(camera.toScreen(venue.projection.toPixel(it.position)), spotColor(it.kind), dp, pulse) }
    }

    // 3. People and pins on top.
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val dp = density.density
        if (me != null) drawMe(camera.toScreen(venue.projection.toPixel(me)), dp)

        // Stale pins underneath, fresh on top, the selected one above all.
        friends
            .sortedWith(compareBy({ selection == MapSelection.OfFriend(it.senderId) }, { it.timestamp }))
            .forEach { f ->
                val p = camera.toScreen(venue.projection.toPixel(f.position))
                drawFriend(f, p, dp, measurer, nowSec, selection == MapSelection.OfFriend(f.senderId))
            }

        // The highlighted spot goes on top of everything: it's what the user asked to see.
        spot?.let { drawSpotPin(camera.toScreen(venue.projection.toPixel(it.position)), spotColor(it.kind), dp, pulse = null, scale = 1f) }
    }
    }
}

private fun spotColor(kind: MapSpot.Kind) = when (kind) {
    MapSpot.Kind.MEET -> Bp.Gold
    MapSpot.Kind.SOS -> Bp.Red
    MapSpot.Kind.HERE -> Bp.Magenta
}

/** The growing, fading ring under a highlighted spot pin (layer 2). */
private fun DrawScope.drawSpotHalo(p: Offset, color: Color, dp: Float, pulse: Float) {
    drawCircle(color.copy(alpha = 0.5f * (1f - pulse)), (8f + 34f * pulse) * dp, p)
    drawCircle(color, (8f + 34f * pulse) * dp, p, style = Stroke(width = 2f * dp), alpha = 1f - pulse)
}

/** The growing, fading glow under my dot (layer 2). */
private fun DrawScope.drawMeHalo(p: Offset, dp: Float, pulse: Float) {
    drawCircle(Bp.Green.copy(alpha = 0.45f * (1f - pulse)), (12f + 22f * pulse) * dp, p)
}

/** Map-app style pin in the people-pin style: black teardrop, ring and dot in [color], tip on the spot. */
private fun DrawScope.drawSpotPin(p: Offset, color: Color, dp: Float, pulse: Float?, scale: Float) {
    if (pulse != null) {
        drawCircle(color.copy(alpha = 0.5f * (1f - pulse)), (8f + 34f * pulse) * dp, p)
        drawCircle(color, (8f + 34f * pulse) * dp, p, style = Stroke(width = 2f * dp), alpha = 1f - pulse)
    }
    val r = 17f * dp * scale
    val head = Offset(p.x, p.y - 2.6f * r)
    fun teardrop(radius: Float): Path = Path().apply {
        // Tip at p, sides tangent to the head circle.
        val d = head.y - p.y // negative
        val dist = kotlin.math.abs(d)
        val angle = kotlin.math.asin((radius / dist).coerceAtMost(1f))
        val tx = radius * kotlin.math.cos(angle)
        val ty = radius * kotlin.math.sin(angle)
        moveTo(p.x, p.y)
        lineTo(head.x - tx, head.y + ty)
        arcTo(Rect(head, radius), 180f - Math.toDegrees(angle.toDouble()).toFloat(), 180f + 2 * Math.toDegrees(angle.toDouble()).toFloat(), false)
        close()
    }
    drawCircle(Color.Black.copy(alpha = 0.35f), 4f * dp * scale, p) // shadow dot on the ground
    drawPath(teardrop(r + 1.5f * dp * scale), Color.Black)   // thin black edge, like the people pins
    drawPath(teardrop(r), color)                              // coloured ring
    drawPath(teardrop(r - 3.5f * dp * scale), Color.Black)   // black body
    drawCircle(color, r * 0.32f, head)
}

// ---------------------------------------------------------------------------------------------
// Drawing helpers

/** Bubble labels are measured once at a big size, then scaled down: crisp at any zoom, no re-layout per frame. */
private class BubbleText(private val measurer: TextMeasurer) {
    private val cache = HashMap<String, TextLayoutResult>()
    fun layout(text: String): TextLayoutResult = cache.getOrPut(text) {
        measurer.measure(text, TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Black, fontSize = 40.sp, color = Color.White))
    }
}

/** A printed bubble, redrawn: fill in the printed colour, white letter / number / icon, scaled with the map. */
private fun DrawScope.drawBubble(lm: Landmark, p: Offset, scale: Float, dp: Float, text: BubbleText) {
    // A little larger than the print, so its soft (blurry) edge never shows around ours.
    val r = lm.radius * scale + max(0.75f * dp, 1.6f * scale)
    if (r < 1.5f * dp) return
    drawCircle(lm.color ?: Bp.Magenta, r, p)
    if (r < 4.5f * dp) return // too small to read: a clean dot, like the print at this size
    val label = lm.label
    when {
        label != null -> {
            val t = text.layout(label)
            val target = r * (if (label.length >= 2) 1.0f else 1.25f) // glyph height vs bubble radius
            val s = target / t.size.height * 1.25f
            withTransform({ scale(s, s, pivot = p) }) {
                drawText(t, topLeft = p - Offset(t.size.width / 2f, t.size.height / 2f))
            }
        }
        lm.icon != null -> drawBubbleIcon(lm.icon, p, r, text)
    }
}

/** White icons for the facility bubbles, drawn as shapes so they stay sharp. */
private fun DrawScope.drawBubbleIcon(icon: String, p: Offset, r: Float, text: BubbleText) {
    val w = Color.White
    when (icon) {
        "bar" -> { // cocktail glass
            val glass = Path().apply {
                moveTo(p.x - 0.48f * r, p.y - 0.42f * r)
                lineTo(p.x + 0.48f * r, p.y - 0.42f * r)
                lineTo(p.x, p.y + 0.12f * r)
                close()
            }
            drawPath(glass, w)
            drawLine(w, Offset(p.x, p.y + 0.05f * r), Offset(p.x, p.y + 0.42f * r), strokeWidth = 0.12f * r)
            drawLine(w, Offset(p.x - 0.26f * r, p.y + 0.44f * r), Offset(p.x + 0.26f * r, p.y + 0.44f * r), strokeWidth = 0.12f * r, cap = StrokeCap.Round)
        }
        "plus" -> {
            drawRect(w, topLeft = Offset(p.x - 0.13f * r, p.y - 0.5f * r), size = Size(0.26f * r, r))
            drawRect(w, topLeft = Offset(p.x - 0.5f * r, p.y - 0.13f * r), size = Size(r, 0.26f * r))
        }
        else -> { // wc and anything else: short text
            val t = text.layout(if (icon == "wc") "WC" else icon.take(2).uppercase())
            val s = (0.8f * r) / t.size.height * 1.25f
            withTransform({ scale(s, s, pivot = p) }) { drawText(t, topLeft = p - Offset(t.size.width / 2f, t.size.height / 2f)) }
        }
    }
}

private val PlaceNameInk = Color(0xFF3A0A36)

/** Name under a big bubble ("NIBIRU ARENA"), map-style: dark text with a white halo, skipped if it would overlap. */
/**
 * Place names laid out once and kept (the measurer's own cache holds only 8 texts, far fewer than
 * the names on the map, so without this every name was laid out again on every frame).
 */
private class PlaceNameText(private val measurer: TextMeasurer, private val maxWidthPx: Int) {
    private val cache = HashMap<String, TextLayoutResult>()
    private val style = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.3.sp, color = PlaceNameInk)
    fun layout(name: String): TextLayoutResult = cache.getOrPut(name) {
        measurer.measure(name.uppercase(), style, constraints = androidx.compose.ui.unit.Constraints(maxWidth = maxWidthPx))
    }
}

private fun DrawScope.drawPlaceName(lm: Landmark, p: Offset, r: Float, dp: Float, names: PlaceNameText, taken: MutableList<Rect>) {
    val t = names.layout(lm.name)
    val topLeft = Offset(p.x - t.size.width / 2f, p.y + r + 3 * dp)
    // Starts just below its own bubble's box, so only OTHER bubbles and names can block it.
    val rect = Rect(topLeft, Size(t.size.width.toFloat(), t.size.height.toFloat())).inflate(1.5f * dp)
    val screen = size.toRect()
    if (!screen.contains(rect.topLeft) || !screen.contains(rect.bottomRight) || taken.any { it.overlaps(rect) }) return
    taken += rect
    // Colour and outline are set at draw time: the measurer's cache ignores them in the style.
    drawText(t, color = Color.White, topLeft = topLeft, drawStyle = Stroke(width = 3f * dp, join = StrokeJoin.Round))
    drawText(t, color = PlaceNameInk, topLeft = topLeft, drawStyle = Fill)
}

private val SeaColor = Color(0xFF07161D)
private val BeachColor = Color(0xFF15130E)
private val Dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))

/** Stand-in until the official map image arrives: grid, venue fence, beach and sea on the east. */
private fun DrawScope.drawPlaceholderMap(w: Float, h: Float, px: Float) {
    drawRect(Bp.Surface, size = Size(w, h))
    val gridStep = 100f
    var x = gridStep
    while (x < w) { drawLine(Bp.Edge, Offset(x, 0f), Offset(x, h), strokeWidth = px); x += gridStep }
    var y = gridStep
    while (y < h) { drawLine(Bp.Edge, Offset(0f, y), Offset(w, y), strokeWidth = px); y += gridStep }
    drawRect(BeachColor, topLeft = Offset(w * 0.78f, 0f), size = Size(w * 0.05f, h))
    drawRect(SeaColor, topLeft = Offset(w * 0.83f, 0f), size = Size(w * 0.17f, h))
    drawRoundRect(
        Bp.Edge2,
        topLeft = Offset(w * 0.06f, h * 0.085f),
        size = Size(w * 0.74f, h * 0.865f),
        cornerRadius = CornerRadius(40f, 40f),
        style = Stroke(width = 2f * px * 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f * px, 10f * px))),
    )
}

private fun DrawScope.drawLandmark(
    lm: Landmark, p: Offset, dp: Float, measurer: TextMeasurer, showLabel: Boolean, selected: Boolean,
) {
    val big = lm.type == LandmarkType.STAGE
    val r = (if (big) 18f else 14f) * dp
    drawCircle(Bp.Surface2, r, p)
    drawCircle(if (selected) Bp.Green else Bp.Edge2, r, p, style = Stroke(width = (if (selected) 2.5f else 1f) * dp))
    val glyph = measurer.measure(lm.type.glyph, TextStyle(fontSize = if (big) 17.sp else 13.sp))
    drawText(glyph, topLeft = p - Offset(glyph.size.width / 2f, glyph.size.height / 2f))
    if (showLabel) {
        val label = measurer.measure(
            lm.name.uppercase(),
            TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.4.sp, color = if (big) Bp.Label else Bp.Label2),
        )
        drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y + r + 3 * dp))
    }
}

/** Debug overlay: the tap circle and name, to check positions against the printed markers. */
private fun DrawScope.drawTapArea(lm: Landmark, p: Offset, radius: Float, dp: Float, measurer: TextMeasurer) {
    drawCircle(Bp.Green.copy(alpha = 0.18f), radius, p)
    drawCircle(Bp.Green, radius, p, style = Stroke(width = 1.5f * dp))
    drawCircle(Bp.Green, 2.5f * dp, p)
    val label = measurer.measure(
        lm.name,
        TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 9.sp, color = Bp.Green),
    )
    drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y + radius + 2 * dp))
}

/** Me: same style as friends (black disc, coloured ring) in green, plus a pulse. */
private fun DrawScope.drawMe(p: Offset, dp: Float) {
    drawCircle(Color.Black, 12.5f * dp, p)
    drawCircle(Bp.Green, 10.5f * dp, p, style = Stroke(width = 3f * dp))
    drawCircle(Bp.Green, 4.5f * dp, p)
}

private fun DrawScope.drawFriend(
    f: Friend, p: Offset, dp: Float, measurer: TextMeasurer, nowSec: Long, selected: Boolean,
) {
    val color = Color(f.colorArgb)
    val fresh = freshness(nowSec, f.timestamp)
    val r = 17f * dp
    val alpha = if (fresh == Freshness.AGING) 0.6f else 1f

    // Black pins with a ring in the person's colour: the official map is bright lime and pink,
    // so black is the one thing that never blends in. A thin black edge keeps rings off the map.
    val ring = 3.5f * dp
    if (selected) drawCircle(Bp.Green, r + 8 * dp, p, style = Stroke(width = 2.5f * dp))
    if (f.isManual) {
        drawCircle(Color.Black, r + 6f * dp, p)
        drawCircle(Bp.Magenta.copy(alpha = alpha), r + 3.5f * dp, p, style = Stroke(width = 3f * dp))
    }

    if (fresh == Freshness.STALE) {
        drawCircle(Color.Black.copy(alpha = 0.65f), r, p)
        drawCircle(color, r - ring / 2, p, style = Stroke(width = 2.5f * dp, pathEffect = Dash))
    } else {
        drawCircle(Color.Black, r + 1f * dp, p)
        drawCircle(color.copy(alpha = alpha), r - ring / 2, p, style = Stroke(width = ring))
    }
    val initial = measurer.measure(
        initialOf(f.name),
        TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = color.copy(alpha = alpha)),
    )
    drawText(initial, topLeft = p - Offset(initial.size.width / 2f, initial.size.height / 2f))

    // Name tag under the pin: "Ana · 2 min ago"
    val tag = measurer.measure(
        "${f.name} · ${ageLabel(nowSec, f.timestamp)}",
        TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Bp.Label),
    )
    val tagTop = Offset(p.x - tag.size.width / 2f, p.y + r + 6 * dp)
    val padX = 6 * dp
    val padY = 2 * dp
    drawRoundRect(
        Color.Black.copy(alpha = 0.85f),
        topLeft = tagTop - Offset(padX, padY),
        size = Size(tag.size.width + 2 * padX, tag.size.height + 2 * padY),
        cornerRadius = CornerRadius(50f * dp, 50f * dp),
    )
    drawText(tag, topLeft = tagTop)
}
