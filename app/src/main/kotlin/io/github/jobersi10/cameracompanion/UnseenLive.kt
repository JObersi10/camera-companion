package io.github.jobersi10.cameracompanion

import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The live view while nobody looks at it, because a gimbal follows somebody or the phone records it. */
class UnseenLive(context: Context) {
    private val mutableIsOn = MutableStateFlow(false)
    val isOn = mutableIsOn.asStateFlow()
    private val mutableIsAllowed = MutableStateFlow(true)

    /** False after it was stopped from the notification, until the app is opened again. */
    val isAllowed = mutableIsAllowed.asStateFlow()
    fun stop() {
        mutableIsAllowed.value = false
    }

    fun allow() {
        mutableIsAllowed.value = true
    }

    private val awake = context.getSystemService(PowerManager::class.java)?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CameraCompanion:LiveView")?.apply { setReferenceCounted(false) }

    /** Keeps the phone's processor awake as long as [collect] calls back. Without pictures, the phone soon sleeps again. */
    suspend fun run(collect: suspend (onPicture: () -> Unit) -> Unit) {
        mutableIsOn.value = true
        try {
            collect { awake?.acquire(AWAKE_MILLIS) }
        } finally {
            mutableIsOn.value = false
            if (awake?.isHeld == true) awake.release()
        }
    }

    private companion object {
        const val AWAKE_MILLIS = 15_000L
    }
}
