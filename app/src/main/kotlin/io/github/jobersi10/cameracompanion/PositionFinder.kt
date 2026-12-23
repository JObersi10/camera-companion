package io.github.jobersi10.cameracompanion

import android.annotation.SuppressLint
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.TriggerEvent
import android.hardware.TriggerEventListener
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.Looper
import android.util.Log
import kotlin.math.max
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest

/** How often the phone looks where it is. Satellites take the most battery, so they get as many breaks as possible. */
internal enum class Pace(val intervalMillis: Long, val needsSatellites: Boolean) {
    /** Until the first good position. */
    Searching(5_000, true),
    Riding(5_000, true),
    Walking(20_000, true),

    /** The satellites are off. What Wi-Fi and cell towers say is enough to notice a change, and keeps the camera informed. */
    Still(30_000, false),
}

/** Chooses the [pace] from what is known about the movement. */
internal class PaceKeeper(private val canNoticeMotion: Boolean) {
    var pace = Pace.Searching
        private set
    private var anchor: Location? = null

    /** Returns whether the camera should get [fix]. While resting, the last good one is better than a rough new one. */
    fun onFix(fix: Location): Boolean {
        val from = anchor
        if (pace == Pace.Still && from != null) {
            if (fix.distanceTo(from) <= fix.accuracy + FAR_METERS) return false
            onMotion()
            return false
        }
        val isElsewhere = from == null || fix.distanceTo(from) > max(NEAR_METERS, fix.accuracy)
        if (isElsewhere) anchor = fix
        val restedNanos = fix.elapsedRealtimeNanos - (anchor ?: fix).elapsedRealtimeNanos
        pace = when {
            fix.hasSpeed() && fix.speed > RIDING_SPEED -> Pace.Riding
            canNoticeMotion && restedNanos >= REST_AFTER.inWholeNanoseconds -> Pace.Still
            pace == Pace.Searching && fix.accuracy > GOOD_METERS -> Pace.Searching
            else -> Pace.Walking
        }
        return true
    }

    fun onMotion() {
        anchor = null
        pace = Pace.Searching
    }

    /** Indoors, a good position may never come. */
    fun stopSearching() {
        if (pace == Pace.Searching) pace = Pace.Walking
    }

    private companion object {
        const val GOOD_METERS = 25f
        const val NEAR_METERS = 30f
        const val FAR_METERS = 100f

        /** Meters per second, faster than running. */
        const val RIDING_SPEED = 5f
        val REST_AFTER = 2.minutes
    }
}

/**
 * Finds out where the phone is, with as little battery as possible. When it has not moved for two minutes, the
 * satellites are switched off. A sensor that hardly needs any power then tells when somebody walks or drives off.
 */
class PositionFinder(context: Context) {
    private val locations = context.getSystemService(LocationManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val motion = sensors?.getDefaultSensor(Sensor.TYPE_SIGNIFICANT_MOTION)

    /** Runs until cancelled. The permission was checked by whoever starts it. */
    @SuppressLint("MissingPermission")
    suspend fun run(position: MutableStateFlow<Location?>) {
        val keeper = PaceKeeper(canNoticeMotion = motion != null)
        val pace = MutableStateFlow(keeper.pace)
        val listener = LocationListener { fix ->
            if (keeper.onFix(fix)) position.value = fix
            pace.value = keeper.pace
        }
        val moved = object : TriggerEventListener() {
            override fun onTrigger(event: TriggerEvent) {
                keeper.onMotion()
                pace.value = keeper.pace
            }
        }
        try {
            pace.collectLatest { now ->
                Log.i(TAG, "Looking for the position: $now")
                request(now, listener)
                if (now == Pace.Still) sensors?.requestTriggerSensor(moved, motion)
                try {
                    if (now == Pace.Searching) {
                        delay(SEARCH_MILLIS)
                        keeper.stopSearching()
                        pace.value = keeper.pace
                    }
                    awaitCancellation()
                } finally {
                    if (now == Pace.Still) sensors?.cancelTriggerSensor(moved, motion)
                }
            }
        } finally {
            locations.removeUpdates(listener)
            // Next time, the phone may be somewhere else.
            position.value = null
        }
    }

    /** Asking again with the same listener replaces what it asked for before. */
    @SuppressLint("MissingPermission")
    private fun request(pace: Pace, listener: LocationListener) {
        val known = locations.allProviders
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && LocationManager.FUSED_PROVIDER in known) {
            val request = LocationRequest.Builder(pace.intervalMillis)
                .setQuality(if (pace.needsSatellites) LocationRequest.QUALITY_HIGH_ACCURACY else LocationRequest.QUALITY_LOW_POWER).build()
            locations.requestLocationUpdates(LocationManager.FUSED_PROVIDER, request, { it.run() }, listener)
        } else {
            val provider = if (!pace.needsSatellites && LocationManager.NETWORK_PROVIDER in known) LocationManager.NETWORK_PROVIDER else LocationManager.GPS_PROVIDER
            locations.removeUpdates(listener)
            locations.requestLocationUpdates(provider, pace.intervalMillis, 0f, listener, Looper.getMainLooper())
        }
    }

    private companion object {
        const val TAG = "PositionFinder"
        const val SEARCH_MILLIS = 60_000L
    }
}
