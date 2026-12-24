package app.jobersi10.cameracompanion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import app.jobersi10.cameracompanion.core.GimbalAngles
import app.jobersi10.cameracompanion.core.aimOf
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

/**
 * Where the back of this phone looks, for as long as somebody collects it. Null while it looks almost straight up or down.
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
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            SensorManager.getRotationMatrixFromVector(rotation, event.values)
            trySend(aimOf(rotation))
        }

        override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
    }
    sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
    awaitClose { sensors.unregisterListener(listener) }
}.conflate()
