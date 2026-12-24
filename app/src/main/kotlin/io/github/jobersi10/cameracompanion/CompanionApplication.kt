package io.github.jobersi10.cameracompanion

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class CompanionApplication : Application() {
    val cameras by lazy { CameraRepository(this) }
    private val mutableIsVisible = MutableStateFlow(false)

    /** Whether the app is on the screen. */
    val isVisible = mutableIsVisible.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        Diary(this).begin()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0

            override fun onActivityStarted(activity: Activity) {
                started++
                mutableIsVisible.value = true
            }

            override fun onActivityStopped(activity: Activity) {
                started--
                // While the phone is turned, one activity ends before the next one begins.
                if (started <= 0 && !activity.isChangingConfigurations) mutableIsVisible.value = false
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}
