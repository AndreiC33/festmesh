package com.festmesh.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream

/**
 * Loads the official map for the Map tab:
 *  - crops it to the festival grounds (drops the legend, parking, camping and the title lettering)
 *  - optionally restyles it for night use (venue.json "map.style.mode", default "original")
 *  - turns on mipmaps, so the zoomed-out view stays sharp instead of shimmering
 *
 * Runs once per app start on a background thread. Style thresholds come from venue.json.
 */
object MapRenderer {

    /** Kept for the whole app session, so switching tabs doesn't re-render. Key = what affects the pixels. */
    private var cached: Pair<Any, ImageBitmap>? = null

    suspend fun render(context: Context, venue: Venue): ImageBitmap? = withContext(Dispatchers.Default) {
        val name = venue.mapImage ?: return@withContext null
        val key = Triple(name, venue.crop, venue.style)
        cached?.let { (k, img) -> if (k == key) return@withContext img }
        val bitmap = runCatching { decode(context, name, venue.crop) }.getOrNull() ?: return@withContext null
        if (venue.style.night) restyle(bitmap, venue.style)
        // The whole map is shown at ~0.45x on a phone: without mipmaps, downscaling skips pixels
        // and thin lines / small letters break up. Mipmaps make it look like a proper smaller image.
        bitmap.setHasMipMap(true)
        bitmap.prepareToDraw()
        bitmap.asImageBitmap().also { cached = key to it }
    }

    private fun decode(context: Context, name: String, crop: Crop?): Bitmap {
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val bmp: Bitmap? = context.assets.open(name).use { input ->
            if (crop == null) {
                BitmapFactory.decodeStream(input, null, opts)
            } else {
                // Decode only the cropped part: never holds the full 3840 x 2016 image in memory.
                regionDecoder(input).run {
                    try { decodeRegion(Rect(crop.x, crop.y, crop.x + crop.w, crop.y + crop.h), opts) } finally { recycle() }
                }
            }
        }
        requireNotNull(bmp) { "Couldn't decode $name" }
        return if (bmp.isMutable) bmp else bmp.copy(Bitmap.Config.ARGB_8888, true).also { bmp.recycle() }
    }

    @Suppress("DEPRECATION")
    private fun regionDecoder(input: InputStream): BitmapRegionDecoder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(input)!!
        else BitmapRegionDecoder.newInstance(input, false)!!

    private fun restyle(bmp: Bitmap, s: MapStyle) {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)

        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16 and 0xFF) / 255f
            val g = (c shr 8 and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val mx = maxOf(r, g, b)
            val mn = minOf(r, g, b)

            if (s.keepMarkers && mx > s.valMin && mx > 0f && (mx - mn) / mx > s.satMin) {
                val d = mx - mn
                var hue = when (mx) {
                    r -> ((g - b) / d) % 6f
                    g -> (b - r) / d + 2f
                    else -> (r - g) / d + 4f
                } * 60f
                if (hue < 0f) hue += 360f
                if (hue >= s.hueMin && hue <= s.hueMax) continue // printed marker: keep as is
            }

            // Night grey: luminance -> partial invert -> contrast -> brightness
            val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
            var v = lum * (1f - s.invert) + (1f - lum) * s.invert
            v = ((v - 0.5f) * s.contrast + 0.5f) * s.brightness
            val gray = (v.coerceIn(0f, 1f) * 255f).toInt()
            px[i] = (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
    }
}
