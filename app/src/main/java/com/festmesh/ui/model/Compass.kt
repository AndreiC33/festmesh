package com.festmesh.ui.model

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.festmesh.model.GeoPoint
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Phone heading for the find-friend compass. Uses only sensors on the phone: no network, nothing
 * is stored or sent.
 *
 * [degrees] = where the top of the phone points, 0 = true north, clockwise. [needsCalibration]
 * = the magnetometer reports low accuracy (a figure-8 wave fixes it).
 */
data class Heading(val degrees: Float, val needsCalibration: Boolean)

/** Null while there's no reading yet; stays null on phones without a rotation-vector sensor. */
@Composable
fun rememberHeading(near: GeoPoint?): State<Heading?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Heading?>(null) }
    // Magnetic -> true north. Computed once per rough position (it changes very slowly).
    val declination = remember(near?.let { (it.lat * 10).toInt() to (it.lon * 10).toInt() }) {
        near?.let {
            GeomagneticField(it.lat.toFloat(), it.lon.toFloat(), 0f, System.currentTimeMillis()).declination
        } ?: 0f
    }

    DisposableEffect(declination) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sm == null || sensor == null) return@DisposableEffect onDispose { }

        val rot = FloatArray(9)
        val remapped = FloatArray(9)
        val orient = FloatArray(3)
        var smoothSin = 0f
        var smoothCos = 1f
        var first = true
        var lowAccuracy = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, e.values)
                // Upright phone (looking at the screen while walking): measure along the camera axis.
                val upright = abs(rot[7]) > 0.7f
                val (ax, ay) = axesFor(displayRotation(context), upright)
                SensorManager.remapCoordinateSystem(rot, ax, ay, remapped)
                SensorManager.getOrientation(remapped, orient)
                val deg = Math.toDegrees(orient[0].toDouble()).toFloat() + declination
                // Low-pass on the unit circle, so 359° -> 1° doesn't swing through 180°.
                val r = Math.toRadians(deg.toDouble())
                val k = if (first) 1f else 0.15f
                smoothSin += k * (sin(r).toFloat() - smoothSin)
                smoothCos += k * (cos(r).toFloat() - smoothCos)
                first = false
                val out = (Math.toDegrees(atan2(smoothSin, smoothCos).toDouble()).toFloat() + 360f) % 360f
                state.value = Heading(out, lowAccuracy)
            }

            override fun onAccuracyChanged(s: Sensor, accuracy: Int) {
                lowAccuracy = accuracy <= SensorManager.SENSOR_STATUS_ACCURACY_LOW
            }
        }
        sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { sm.unregisterListener(listener) }
    }
    return state
}

/** Compass bearing from [from] to [to], 0 = true north, clockwise. */
fun bearingDegrees(from: GeoPoint, to: GeoPoint): Float {
    val a = Location("").apply { latitude = from.lat; longitude = from.lon }
    val b = Location("").apply { latitude = to.lat; longitude = to.lon }
    return (a.bearingTo(b) + 360f) % 360f
}

/** -180..180: how far to turn (positive = to your right). */
fun turnDegrees(heading: Float, bearing: Float): Float = ((bearing - heading + 540f) % 360f) - 180f

private fun axesFor(rotation: Int, upright: Boolean): Pair<Int, Int> {
    val y = if (upright) SensorManager.AXIS_Z else SensorManager.AXIS_Y
    val minusY = if (upright) SensorManager.AXIS_MINUS_Z else SensorManager.AXIS_MINUS_Y
    return when (rotation) {
        Surface.ROTATION_90 -> y to SensorManager.AXIS_MINUS_X
        Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to minusY
        Surface.ROTATION_270 -> minusY to SensorManager.AXIS_X
        else -> SensorManager.AXIS_X to y
    }
}

@Suppress("DEPRECATION")
private fun displayRotation(context: Context): Int =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) context.display?.rotation ?: Surface.ROTATION_0
    else (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
