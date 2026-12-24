package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the logo and the banner for app stores into app/build/store. Copy them to fastlane/metadata when the logo changes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class StorePicturesTest {
    private val context = ApplicationProvider.getApplicationContext<CompanionApplication>()
    private val folder = File("build/store").apply { mkdirs() }

    private fun Canvas.logo(area: Rect) {
        // What launchers cut off around the middle of an icon.
        val edge = area.width() / 4
        listOf(R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground).forEach { part ->
            context.getDrawable(part)!!.apply { setBounds(area.left - edge, area.top - edge, area.right + edge, area.bottom + edge) }.draw(this)
        }
    }

    private fun save(name: String, picture: Bitmap) = File(folder, name).outputStream().use { assertTrue(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) }

    @Test
    fun icon() = save("icon.png", Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888).also { Canvas(it).logo(Rect(0, 0, 512, 512)) })

    @Test
    fun banner() {
        val banner = drawnScene(1024, 683).let { 
            // Mirrored, so that the hiker does not stand behind the text.
            Bitmap.createBitmap(it, 0, 120, 1024, 500, android.graphics.Matrix().apply { setScale(-1f, 1f) }, false)
        }.copy(Bitmap.Config.ARGB_8888, true).apply { setHasAlpha(false) }
        Canvas(banner).apply {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(0f, 0f, 760f, 0f, 0xe6101426.toInt(), 0x00101426, Shader.TileMode.CLAMP)
            drawRect(0f, 0f, 1024f, 500f, paint)
            val logo = Bitmap.createBitmap(132, 132, Bitmap.Config.ARGB_8888).also { Canvas(it).logo(Rect(0, 0, 132, 132)) }
            drawRoundRect(RectF(64f, 96f, 196f, 228f), 32f, 32f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.BitmapShader(logo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(android.graphics.Matrix().apply { setTranslate(64f, 96f) }) }
            })
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 58f; typeface = Typeface.DEFAULT_BOLD }
            drawText("Camera Companion", 64f, 306f, text)
            text.apply { textSize = 28f; typeface = Typeface.DEFAULT; color = 0xffe4e8f5.toInt() }
            drawText("For Sony, GoPro and Blackmagic cameras,", 64f, 356f, text)
            drawText("and for DJI gimbals", 64f, 394f, text)
        }
        save("featureGraphic.png", banner)
    }
}
