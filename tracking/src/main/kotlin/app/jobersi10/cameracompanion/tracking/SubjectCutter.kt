package app.jobersi10.cameracompanion.tracking

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

/** The networks that this class can run, both of them small versions of U²-Net. */
enum class CutKind(internal val file: String, val side: Int) {
    /** What a photo is about. By the authors of U²-Net, under the Apache licence, which also covers how pictures are prepared. */
    Subject("u2netp.onnx", 320),

    /** Trained by xiongzhu666 and published under the MIT licence. tools/convert_sky_network.py made this file of it. */
    Sky("skyseg.onnx", 384),
}

/** Finds a part of a photo with a neural network. It runs on this phone. */
class SubjectCutter(model: ByteArray, private val kind: CutKind) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment().apply { setTelemetry(false) }
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(4)
        environment.createSession(model, options)
    }

    /** Takes a square of pixels in the size of [kind] and answers for each, from 0 to 1, how much it belongs to the part. */
    fun cut(colors: IntArray): FloatArray {
        val side = kind.side
        require(colors.size == side * side)
        val isSubject = kind == CutKind.Subject
        val brightest = if (!isSubject) 255f else colors.maxOf { maxOf(it shr 16 and 0xff, it shr 8 and 0xff, it and 0xff) }.coerceAtLeast(1).toFloat()
        val values = FloatArray(colors.size * 3)
        for (plane in 0..2) for (index in colors.indices) {
            values[plane * colors.size + index] = ((colors[index] shr (16 - 8 * plane) and 0xff) / brightest).let { if (isSubject) (it - MEAN[plane]) / SPREAD[plane] else it }
        }
        val input = OnnxTensor.createTensor(environment, FloatBuffer.wrap(values), longArrayOf(1, 3, side.toLong(), side.toLong()))
        val answer = try {
            val result = session.run(mapOf(session.inputNames.first() to input))
            try {
                val buffer = (result.get(0) as OnnxTensor).floatBuffer
                FloatArray(colors.size).also { buffer.get(it) }
            } finally {
                result.close()
            }
        } finally {
            input.close()
        }
        if (!isSubject) return answer
        // The strongest answer counts as certain, unless the network found next to nothing.
        val low = answer.min()
        val high = answer.max()
        if (high < 0.2f || high - low < 0.05f) return FloatArray(answer.size)
        return FloatArray(answer.size) { (answer[it] - low) / (high - low) }
    }

    override fun close() = session.close()

    private companion object {
        val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        val SPREAD = floatArrayOf(0.229f, 0.224f, 0.225f)
    }
}
