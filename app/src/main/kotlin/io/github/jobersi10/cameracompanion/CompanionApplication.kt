package io.github.jobersi10.cameracompanion

import android.app.Application

class CompanionApplication : Application() {
    val cameras by lazy { CameraRepository(this) }
}
