package io.github.jobersi10.cameracompanion.tracking

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sqrt

/** A place in a picture, in pixels. */
data class Box(val left: Float, val top: Float, val width: Float, val height: Float) {
    val centerX get() = left + width / 2
    val centerY get() = top + height / 2
}

/** [certainty] runs from 0 to 1. */
data class Sighting(val box: Box, val certainty: Float)

/**
 * A picture that can hand out a square part of itself. Places outside of it are black. The colours are as
 * Android keeps them, with red above green above blue.
 */
interface PictureSource {
    val width: Int
    val height: Int

    /** The square from ([left], [top]) with sides of [size], drawn into a square of [side] pixels. */
    fun square(left: Int, top: Int, size: Int, side: Int): IntArray
}

/**
 * Follows anything that was shown to it once, with OpenCV's VitTrack: a small neural network that compares
 * the surroundings of the last place with the first look. It runs on this phone. Not for more than one thread.
 *
 * The steps around the network follow the description of OpenCV's TrackerVit, under the Apache licence.
 */
class VitTracker(model: ByteArray) : AutoCloseable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(2)
        environment.createSession(model, options)
    }
    private var firstLook: OnnxTensor? = null
    private var place: Box? = null

    fun start(picture: PictureSource, box: Box) {
        firstLook?.close()
        firstLook = null
        val size = sizeAround(box, 2)
        firstLook = tensor(picture.square(leftOf(box, size), topOf(box, size), size, FIRST_SIDE), FIRST_SIDE)
        place = box
    }

    /** After something else found the subject again, the search goes on from there. */
    fun moveTo(box: Box) {
        if (place != null) place = box
    }

    /** Null before [start]. The place is only remembered if it is certain enough. */
    fun find(picture: PictureSource): Sighting? {
        val look = firstLook ?: return null
        val last = place ?: return null
        val size = sizeAround(last, 4)
        val left = leftOf(last, size)
        val top = topOf(last, size)
        val answer = compare(look, picture.square(left, top, size, SEARCH_SIDE))
        val best = answer.scores.indices.maxBy { answer.scores[it] }
        val certainty = answer.scores[best]
        fun plane(values: FloatArray, number: Int) = values[number * CELLS * CELLS + best]
        val centerX = (best % CELLS + plane(answer.offsets, 0)) / CELLS * size + left
        val centerY = (best / CELLS + plane(answer.offsets, 1)) / CELLS * size + top
        val width = (plane(answer.sizes, 0) * size).coerceIn(MIN_SIZE, picture.width.toFloat())
        val height = (plane(answer.sizes, 1) * size).coerceIn(MIN_SIZE, picture.height.toFloat())
        val box = Box(centerX - width / 2, centerY - height / 2, width, height)
        if (certainty >= BELIEVABLE) place = box
        return Sighting(box, certainty.coerceIn(0f, 1f))
    }

    /** What the network says about each of 16 by 16 places: how alike it looks, its size, and its exact middle. */
    private class Answer(val scores: FloatArray, val sizes: FloatArray, val offsets: FloatArray)

    private fun compare(look: OnnxTensor, surroundings: IntArray): Answer {
        val search = tensor(surroundings, SEARCH_SIDE)
        try {
            val result = session.run(mapOf("template" to look, "search" to search))
            try {
                return Answer(favourMiddle(numbers(result, "output1")), numbers(result, "output2"), numbers(result, "output3"))
            } finally {
                result.close()
            }
        } finally {
            search.close()
        }
    }

    private fun numbers(result: OrtSession.Result, name: String): FloatArray {
        val buffer = (result.get(name).get() as OnnxTensor).floatBuffer
        return FloatArray(buffer.remaining()).also { buffer.get(it) }
    }

    /** Places far from the last one need to look better to be believed. */
    private fun favourMiddle(scores: FloatArray) = FloatArray(scores.size) { scores[it] * window[it / CELLS] * window[it % CELLS] }

    private fun sizeAround(box: Box, factor: Int) = ceil(sqrt(box.width * box.height) * factor).toInt().coerceAtLeast(factor)
    private fun leftOf(box: Box, size: Int) = (box.centerX - size / 2f).toInt()
    private fun topOf(box: Box, size: Int) = (box.centerY - size / 2f).toInt()

    /** All red values, then all green ones, then blue, shifted and scaled the way the network learned them. */
    private fun tensor(colors: IntArray, side: Int): OnnxTensor {
        val values = FloatArray(colors.size * 3)
        for (plane in 0..2) for (index in colors.indices) {
            val value = (colors[index] shr (16 - 8 * plane) and 0xff) / 255f
            values[plane * colors.size + index] = (value - MEAN[plane]) / SPREAD[plane]
        }
        return OnnxTensor.createTensor(environment, FloatBuffer.wrap(values), longArrayOf(1, 3, side.toLong(), side.toLong()))
    }

    override fun close() {
        firstLook?.close()
        session.close()
    }

    private companion object {
        const val FIRST_SIDE = 128
        const val SEARCH_SIDE = 256
        const val CELLS = 16
        const val BELIEVABLE = 0.2f
        const val MIN_SIZE = 8f
        val MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        val SPREAD = floatArrayOf(0.229f, 0.224f, 0.225f)
        val window = FloatArray(CELLS) { 0.5f * (1 - cos(2 * PI / (CELLS + 1) * (it + 1)).toFloat()) }
    }
}
