package app.jobersi10.cameracompanion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Surface
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.HeldPhone
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/**
 * How far this phone was turned since somebody began to collect this. Null while it was turned so far up or down that there is no left and right.
 * It ends at once on a phone that cannot tell. The compass is left out, because the motors of a gimbal would disturb it.
 */
fun phoneAim(context: Context): Flow<GimbalAngles?> = callbackFlow {
    val sensors = context.getSystemService(SensorManager::class.java)
    val sensor = sensors?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    if (sensor == null) {
        close()
        return@callbackFlow
    }
    val rotation = FloatArray(9)
    val held = HeldPhone()
    val (topX, topY) = when (context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.rotation) {
        Surface.ROTATION_90 -> 1f to 0f
        Surface.ROTATION_180 -> 0f to -1f
        Surface.ROTATION_270 -> -1f to 0f
        else -> 0f to 1f
    }
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            SensorManager.getRotationMatrixFromVector(rotation, event.values)
            trySend(held.aim(rotation, topX, topY))
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }
    sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
    awaitClose { sensors.unregisterListener(listener) }
}.conflate()
