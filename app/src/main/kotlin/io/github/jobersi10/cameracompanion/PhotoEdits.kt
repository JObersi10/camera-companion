package io.github.jobersi10.cameracompanion

import android.graphics.Bitmap
import io.github.jobersi10.cameracompanion.edit.ChannelCurves
import io.github.jobersi10.cameracompanion.edit.ColorGrade
import io.github.jobersi10.cameracompanion.edit.CropFrame
import io.github.jobersi10.cameracompanion.edit.HueChange
import io.github.jobersi10.cameracompanion.edit.LocalEdit
import io.github.jobersi10.cameracompanion.edit.automaticEdits
import io.github.jobersi10.cameracompanion.edit.bitmapSource
import io.github.jobersi10.cameracompanion.edit.deepSource
import io.github.jobersi10.cameracompanion.edit.render
import io.github.jobersi10.cameracompanion.media.DeepPhoto
import kotlin.math.pow

enum class CropShape(val label: String, val ratio: Float) {
    Square("1:1", 1f), Portrait("4:5", 4f / 5), Classic("3:2", 3f / 2), ClassicUpright("2:3", 2f / 3),
    Wide("16:9", 16f / 9), Story("9:16", 9f / 16);

    fun turned() = entries.find { kotlin.math.abs(it.ratio * ratio - 1) < 0.01f }
}

/**
 * Everything that is changed about a photo. The photo itself stays as it is: these numbers are worked in anew
 * each time it is shown or saved. Sliders run from -1 to 1, where 0 changes nothing, unless noted otherwise.
 */
data class PhotoEdits(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val warmth: Float = 0f,
    val tint: Float = 0f,
    /** From 0 to 1. */
    val sharpness: Float = 0f,
    /** Below 0 it brightens the corners, which corrects lenses that darken them. */
    val vignette: Float = 0f,
    val clarity: Float = 0f,
    val dehaze: Float = 0f,
    /** From 0 to 1, against grain in the brightness and against coloured specks. */
    val noise: Float = 0f,
    val colorNoise: Float = 0f,
    /** From 0 to 1. */
    val grain: Float = 0f,
    /** From 0 to 1, against purple and green edges. */
    val fringes: Float = 0f,
    val curves: ChannelCurves = ChannelCurves(),
    /** Changes for single colours, by the number of the colour in [io.github.jobersi10.cameracompanion.edit.HUES]. */
    val mixer: Map<Int, HueChange> = emptyMap(),
    val grade: ColorGrade = ColorGrade(),
    /** File name of a LUT, and how much of it shows from 0 to 1. */
    val lut: String? = null,
    val lutStrength: Float = 1f,
    /** Quarter turns clockwise. */
    val turns: Int = 0,
    val isMirrored: Boolean = false,
    val isUpsideDown: Boolean = false,
    /** Degrees clockwise. The picture is enlarged just enough to leave no empty corners. */
    val angle: Float = 0f,
    /** Straightens walls that lean because the camera looked up or sideways. */
    val vertical: Float = 0f,
    val horizontal: Float = 0f,
    val crop: CropShape? = null,
    /** A part chosen by hand. It wins over [crop]. */
    val frame: CropFrame? = null,
    val locals: List<LocalEdit> = emptyList(),
) {
    val isUnchanged get() = this == PhotoEdits()

    /** Only what moves pixels, such as turning and cropping. */
    val shapeOnly get() = PhotoEdits(
        turns = turns, isMirrored = isMirrored, isUpsideDown = isUpsideDown, angle = angle, vertical = vertical, horizontal = horizontal, crop = crop, frame = frame,
    )

    /** Everything else, for using it on another photo. Shapes that were found in one photo would not fit another. */
    val lookOnly get() = copy(
        turns = 0, isMirrored = false, isUpsideDown = false, angle = 0f, vertical = 0f, horizontal = 0f, crop = null, frame = null, locals = emptyList(),
    )

    /** Takes over the look of [other], and keeps its own shape and parts. */
    fun withLookOf(other: PhotoEdits) = other.lookOnly.copy(
        turns = turns, isMirrored = isMirrored, isUpsideDown = isUpsideDown, angle = angle, vertical = vertical, horizontal = horizontal,
        crop = crop, frame = frame, locals = locals,
    )

    /** A quarter turn clockwise, together with the frame. */
    fun turned() = copy(turns = (turns + 1) % 4, frame = frame?.run { CropFrame(1 - bottom, left, 1 - top, right) }, crop = crop?.turned())

    /** Left and right swapped as the user sees them, no matter how the photo was turned before. */
    fun mirrored() = if (turns % 2 == 0) copy(isMirrored = !isMirrored).leaningBack() else copy(isUpsideDown = !isUpsideDown).leaningBack()

    /** Top and bottom swapped. */
    fun flipped() = (if (turns % 2 == 0) copy(isUpsideDown = !isUpsideDown) else copy(isMirrored = !isMirrored))
        .copy(angle = 0f - angle, vertical = 0f - vertical, frame = frame?.run { CropFrame(left, 1 - bottom, right, 1 - top) })

    private fun leaningBack() = copy(angle = 0f - angle, horizontal = 0f - horizontal, frame = frame?.run { CropFrame(1 - right, top, 1 - left, bottom) })

    /** [table] belongs to [lut]. */
    fun applyTo(source: Bitmap, table: ColorTable? = null): Bitmap = if (isUnchanged) source else render(bitmapSource(source), this, table)

    /** Works with all shades that the photo holds. Only the result is a normal picture. */
    fun applyTo(photo: DeepPhoto, table: ColorTable? = null): Bitmap = render(deepSource(photo), this, table)

    /** Brightness from 0 to 1 after all light sliders. */
    fun tone(light: Float): Float {
        var value = light
        // Exposure bends towards white instead of cutting off, except for the part that has room anyway.
        val gain = 2f.pow(exposure * MAX_STOPS)
        value *= gain
        if (gain > 1f && value > SHOULDER) {
            val top = gain - SHOULDER
            val over = (value - SHOULDER) / top
            value = SHOULDER + (1 - SHOULDER) * (over * (1 + top / (1 - SHOULDER))) / (1 + over * top / (1 - SHOULDER))
        }
        value = value.coerceIn(0f, 1f)
        value += shadows * 0.6f * value.pow(0.8f) * (1 - value).pow(3)
        value += highlights * 0.6f * (1 - value).pow(0.8f) * value.pow(3)
        value += blacks * 0.14f * (1 - value).pow(6)
        value += whites * 0.14f * value.coerceAtLeast(0f).pow(6)
        value = value.coerceIn(0f, 1f)
        if (contrast != 0f) {
            // An S around the middle for more contrast, and a flatter line for less.
            val bent = if (value < 0.5f) 2 * value * value else 1 - 2 * (1 - value) * (1 - value)
            value = if (contrast > 0) value + (bent - value) * contrast else 0.5f + (value - 0.5f) * (1 + contrast * 0.6f)
        }
        return value.coerceIn(0f, 1f)
    }

    companion object {
        const val MAX_STOPS = 2f
        const val MAX_ANGLE = 15f
        private const val SHOULDER = 0.75f

        /** Suggests light and colour from [pixels]. */
        fun automatic(pixels: IntArray): PhotoEdits = automaticEdits(pixels)
    }
}
