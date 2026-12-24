package io.github.jobersi10.cameracompanion

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.util.Log
import android.view.Display
import android.view.View
import android.view.WindowManager
import kotlin.math.min
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** Fills a monitor or an HDMI recorder at the phone with the picture of the camera, and nothing else. */
class CleanOutput(private val activity: Activity) {
    private val displays = activity.getSystemService(DisplayManager::class.java)

    /** The monitor that is plugged in, or null. */
    private val monitor: Flow<Display?> = callbackFlow {
        val listener = object : DisplayManager.DisplayListener {
            fun tell() { trySend(displays.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()) }
            override fun onDisplayAdded(id: Int) = tell()
            override fun onDisplayRemoved(id: Int) = tell()
            override fun onDisplayChanged(id: Int) = Unit
        }
        displays.registerDisplayListener(listener, null)
        listener.tell()
        awaitClose { displays.unregisterDisplayListener(listener) }
    }.distinctUntilChanged()

    /** Runs until it is cancelled. [pictures] delivers what to show, and by how many quarter turns it has to be turned. */
    suspend fun run(pictures: Flow<Pair<Bitmap, Int>>) = coroutineScope {
        monitor.collectLatest { display ->
            if (display == null) return@collectLatest
            val window = PictureWindow(activity, display)
            try {
                window.show()
            } catch (error: WindowManager.InvalidDisplayException) {
                Log.i("CleanOutput", "The monitor is gone", error)
                return@collectLatest
            }
            try {
                pictures.collect { (picture, quarters) -> window.view.show(picture, quarters) }
            } finally {
                window.dismiss()
            }
        }
    }

    private class PictureWindow(context: Context, display: Display) : Presentation(context, display) {
        val view = PictureView(this.context)
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            setContentView(view)
        }
    }
}

/** One picture as large as it fits, on black. */
internal class PictureView(context: Context) : View(context) {
    private var picture: Bitmap? = null
    private var quarters = 0
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    init {
        setBackgroundColor(Color.BLACK)
    }

    fun show(picture: Bitmap, quarters: Int) {
        this.picture = picture
        this.quarters = quarters
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val shown = picture ?: return
        val isSideways = quarters % 2 != 0
        val scale = min(width.toFloat() / if (isSideways) shown.height else shown.width, height.toFloat() / if (isSideways) shown.width else shown.height)
        canvas.drawBitmap(shown, Matrix().apply {
            postTranslate(-shown.width / 2f, -shown.height / 2f)
            postRotate(quarters * 90f)
            postScale(scale, scale)
            postTranslate(width / 2f, height / 2f)
        }, paint)
    }
}
