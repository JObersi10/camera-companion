package io.github.jobersi10.cameracompanion.media

import android.graphics.Bitmap

/** Opens Sony's 10-bit 4:2:2 HIF photos, which Android's own decoder cannot. */
internal object HeifDecoder {
    init {
        System.loadLibrary("companion_media")
    }

    /** Returns a picture whose longer side is about [maxSize], or null if it cannot be read. */
    external fun decode(data: ByteArray, maxSize: Int): Bitmap?
}
