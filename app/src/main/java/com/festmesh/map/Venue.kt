package com.festmesh.map

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import com.festmesh.model.GeoPoint
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

enum class LandmarkType(val glyph: String, val label: String) {
    STAGE("🎤", "Stage"),
    BAR("🍹", "Bar"),
    FOOD("🍔", "Food"),
    MEDIC("⛑️", "Medical"),
    TOILETS("🚻", "Toilets"),
    ENTRANCE("🚪", "Entrance"),
    CAMPING("⛺", "Camping"),
    CHILL("🌊", "Chill"),
    EXPERIENCE("🎡", "Experience"),
    SPORT("🏀", "Sport"),
    MUSIC("🎶", "Music spot"),
    SHOP("🛍️", "Shop"),
    PARTNER("⭐", "Partner"),
    CAFE("☕", "Café / bar"),
    FASHION("👕", "Fashion Street"),
    SERVICE("ℹ️", "Service"),
    OTHER("•", "Place");

    companion object {
        fun parse(s: String) = entries.firstOrNull { it.name.equals(s, ignoreCase = true) } ?: OTHER
    }
}

data class Landmark(
    val id: String,
    val name: String,
    val type: LandmarkType,
    val position: GeoPoint,
    val pixel: Offset = Offset.Zero, // centre on the (cropped) map image, in image pixels
    val radius: Float = 0f,          // printed bubble radius in image pixels; > 0 = we redraw it as a vector bubble
    val label: String? = null,       // text in the bubble: "A", "12"
    val color: Color? = null,        // bubble fill, as printed
    val icon: String? = null,        // drawn instead of a label: bar, wc, plus, ...
    val printed: Boolean = false,    // small printed icon we only make tappable (not redrawn)
)

/** Part of the source image that is shown (source pixels). Drops the legend / parking. */
data class Crop(val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * How the official map is drawn (see MapRenderer). venue.json "map.style.mode":
 *  - "original" (default): as printed
 *  - "night": everything inverted grey
 *  - "night-keep-markers": pixels whose hue is in [hueMin, hueMax] and that are saturated/bright
 *    enough keep their original colour (the printed pink/purple markers); the rest goes inverted grey
 */
data class MapStyle(
    val night: Boolean = false,
    val keepMarkers: Boolean = false,
    val hueMin: Float = 265f,
    val hueMax: Float = 345f,
    val satMin: Float = 0.38f,
    val valMin: Float = 0.30f,
    val invert: Float = 0.9f,
    val contrast: Float = 1.15f,
    val brightness: Float = 0.75f,
)

/** Everything we know about the festival site. Loaded from assets/venue.json (works offline). */
data class Venue(
    val name: String,
    val mapImage: String?,      // asset file name, or null = draw the placeholder map
    val crop: Crop?,
    val style: MapStyle,
    val mapWidth: Float,        // world size = shown image size in pixels
    val mapHeight: Float,
    val drawLandmarks: Boolean, // false when the image already shows the markers
    val projection: MapProjection,
    val center: GeoPoint,
    val landmarks: List<Landmark>,
) {
    companion object {
        @Volatile private var cache: Venue? = null

        /** Loaded once per process (the chat and notifications need landmark names too). */
        fun cached(context: Context): Venue = cache ?: load(context).also { cache = it }

        /** The venue if something already loaded it (for code without a Context), else null. */
        fun loadedOrNull(): Venue? = cache

        fun load(context: Context, file: String = "venue.json"): Venue {
            val root = JSONObject(context.assets.open(file).bufferedReader().use { it.readText() })
            val map = root.getJSONObject("map")
            val width = map.getDouble("width").toFloat()
            val height = map.getDouble("height").toFloat()

            val refsJson = map.getJSONArray("refs")
            val refs = (0 until refsJson.length()).map { i ->
                val r = refsJson.getJSONObject(i)
                RefPoint(GeoPoint(r.getDouble("lat"), r.getDouble("lon")), Offset(r.getDouble("x").toFloat(), r.getDouble("y").toFloat()))
            }
            val projection = MapProjection(refs)

            val crop = map.optJSONObject("crop")?.let { Crop(it.getInt("x"), it.getInt("y"), it.getInt("w"), it.getInt("h")) }
            val style = map.optJSONObject("style")?.let { s ->
                val mode = s.optString("mode", "original")
                MapStyle(
                    night = mode.startsWith("night"),
                    keepMarkers = mode == "night-keep-markers",
                    hueMin = s.optDouble("hueMin", 265.0).toFloat(),
                    hueMax = s.optDouble("hueMax", 345.0).toFloat(),
                    satMin = s.optDouble("satMin", 0.38).toFloat(),
                    valMin = s.optDouble("valMin", 0.30).toFloat(),
                    invert = s.optDouble("invert", 0.9).toFloat(),
                    contrast = s.optDouble("contrast", 1.15).toFloat(),
                    brightness = s.optDouble("brightness", 0.75).toFloat(),
                )
            } ?: MapStyle()

            val colors = map.optJSONObject("colors")
            fun colorOf(name: String?): Color? = name?.let { n ->
                val hex = colors?.optString(n)?.takeIf { it.isNotEmpty() } ?: n
                runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
            }

            // Landmarks: either GPS (lat/lon) or a spot on the image (x/y as 0-1 fractions).
            val lm = root.getJSONArray("landmarks")
            val landmarks = (0 until lm.length()).map { i ->
                val o = lm.getJSONObject(i)
                val pixel: Offset
                val pos: GeoPoint
                if (o.has("x")) {
                    pixel = Offset(o.getDouble("x").toFloat() * width, o.getDouble("y").toFloat() * height)
                    pos = projection.toGeo(pixel)
                } else {
                    pos = GeoPoint(o.getDouble("lat"), o.getDouble("lon"))
                    pixel = projection.toPixel(pos)
                }
                Landmark(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    type = LandmarkType.parse(o.getString("type")),
                    position = pos,
                    pixel = pixel,
                    radius = o.optDouble("r", 0.0).toFloat() * width,
                    label = o.optString("label").takeIf { it.isNotEmpty() },
                    color = colorOf(o.optString("color").takeIf { it.isNotEmpty() }),
                    icon = o.optString("icon").takeIf { it.isNotEmpty() },
                    printed = o.optBoolean("printed", false),
                )
            }

            val center = root.optJSONObject("center")?.let { GeoPoint(it.getDouble("lat"), it.getDouble("lon")) }
                ?: projection.toGeo(Offset(width / 2, height / 2))

            return Venue(
                name = root.optString("name"),
                mapImage = if (map.isNull("image")) null else map.getString("image"),
                crop = crop,
                style = style,
                mapWidth = width,
                mapHeight = height,
                drawLandmarks = map.optBoolean("drawLandmarks", true),
                projection = projection,
                center = center,
                landmarks = landmarks,
            )
        }
    }
}

/** Straight-line distance in metres (haversine). Good enough at festival scale. */
fun distanceMeters(a: GeoPoint, b: GeoPoint): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}

/** "40 m", "350 m", "1.2 km". */
fun distanceLabel(m: Double): String = when {
    m < 10 -> "here"
    m < 1000 -> "${(m / 10).toInt() * 10} m"
    else -> "%.1f km".format(m / 1000)
}

// ---- Crowd zones (model/Crowd.kt) ---------------------------------------------------------------

/**
 * How far around a place still counts as "at" it, in metres. A stage crowd spreads wide, a food
 * stall is a queue. Used by every phone to pick its zone, so change it only together with A.
 */
fun LandmarkType.zoneRadiusM(): Double = when (this) {
    LandmarkType.STAGE -> 45.0
    LandmarkType.CAMPING -> 40.0
    LandmarkType.MUSIC -> 25.0
    LandmarkType.CHILL -> 20.0
    LandmarkType.SPORT -> 18.0
    LandmarkType.EXPERIENCE, LandmarkType.ENTRANCE, LandmarkType.FASHION -> 15.0
    LandmarkType.BAR, LandmarkType.MEDIC, LandmarkType.PARTNER, LandmarkType.OTHER -> 10.0
    LandmarkType.TOILETS, LandmarkType.SHOP, LandmarkType.SERVICE -> 8.0
    LandmarkType.FOOD, LandmarkType.CAFE -> 7.0
}

/**
 * The one place a phone at [p] counts towards: the nearest landmark whose zone circle contains it
 * (ties: lower index). null = between places. Same answer on every phone with the same venue.json.
 */
fun Venue.zoneOf(p: GeoPoint): Landmark? {
    var best: Landmark? = null
    var bestD = Double.MAX_VALUE
    for (lm in landmarks) {
        val d = distanceMeters(p, lm.position)
        if (d <= lm.type.zoneRadiusM() && d < bestD) { best = lm; bestD = d }
    }
    return best
}

/** Index of a zone in venue.json order: what goes on the wire instead of the id string. */
fun Venue.zoneIndex(lm: Landmark): Int = landmarks.indexOfFirst { it.id == lm.id }
