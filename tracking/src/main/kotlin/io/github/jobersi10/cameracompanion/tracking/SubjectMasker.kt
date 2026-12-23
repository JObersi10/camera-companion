package io.github.jobersi10.cameracompanion.tracking

import ai.onnxruntime.OrtException
import android.content.Context
import android.util.Log
import java.io.IOException

/** [SubjectCutter] for phones. It is loaded when it is needed first, and where it cannot run it finds nothing. */
class SubjectMasker(private val context: Context, private val kind: CutKind) : AutoCloseable {
    private var cutter: SubjectCutter? = null
    private var hasFailed = false

    fun cut(colors: IntArray): FloatArray? {
        if (hasFailed) return null
        return try {
            (cutter ?: SubjectCutter(context.assets.open(kind.file).use { it.readBytes() }, kind).also { cutter = it }).cut(colors)
        } catch (error: OrtException) {
            fail(error)
        } catch (error: IOException) {
            fail(error)
        } catch (error: RuntimeException) {
            fail(error)
        } catch (error: LinkageError) {
            fail(error)
        }
    }

    private fun fail(error: Throwable): FloatArray? {
        Log.w("SubjectMasker", "$kind cannot be found on this phone", error)
        hasFailed = true
        return null
    }

    override fun close() {
        cutter?.close()
        cutter = null
    }
}
