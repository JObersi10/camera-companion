package app.jobersi10.cameracompanion.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.jobersi10.cameracompanion.ColorTable
import app.jobersi10.cameracompanion.PhotoEdits
import app.jobersi10.cameracompanion.R
import app.jobersi10.cameracompanion.edit.CropFrame
import app.jobersi10.cameracompanion.edit.EditVersion
import app.jobersi10.cameracompanion.edit.LocalEdit
import app.jobersi10.cameracompanion.edit.PhotoRecord
import app.jobersi10.cameracompanion.edit.towards
import app.jobersi10.cameracompanion.media.DeepPhoto

/** A photo in the size of the screen. [deep] holds more shades than [picture], if its file does. [draft] is quick to work on. */
class Editable(val picture: Bitmap, val deep: DeepPhoto?) {
    private val draft: Bitmap? = picture.smaller(DRAFT_SIZE)
    private val deepDraft = deep?.shrunk(DRAFT_SIZE)

    fun with(edits: PhotoEdits, table: ColorTable?, isDraft: Boolean): Bitmap = when {
        deep != null -> edits.applyTo(if (isDraft) deepDraft ?: deep else deep, table)
        else -> edits.applyTo(if (isDraft) draft ?: picture else picture, table)
    }

    private companion object {
        const val DRAFT_SIZE = 760
    }
}

private fun Bitmap.smaller(size: Int): Bitmap? {
    val scale = size / maxOf(width, height).toFloat()
    return if (scale >= 0.8f) null else Bitmap.createScaledBitmap(this, (width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1), true)
}

/** [title] says what was changed, as a text resource. */
class EditStep(val title: Int, val edits: PhotoEdits)

class Offer(val title: Int, val from: PhotoEdits, val until: PhotoEdits, val amount: Float)

/** All edits of one photo while the editor is open, with every step that led to them. */
@Stable
class EditorState(record: PhotoRecord?) {
    val versions = mutableStateListOf<EditVersion>().apply { addAll(record?.versions ?: listOf(EditVersion("", PhotoEdits()))) }
    var version by mutableIntStateOf(record?.current ?: 0)
        private set
    val steps = mutableStateListOf(EditStep(R.string.history_opened, versions[version].edits))
    var place by mutableIntStateOf(0)
        private set
    val edits get() = steps[place].edits
    val canUndo get() = place > 0
    val canRedo get() = place < steps.lastIndex
    private var lastChange = 0L

    /** What automatic changes or a preset started from and led to, so that they can be made weaker. */
    var offered by mutableStateOf<Offer?>(null)
        private set

    fun offer(title: Int, better: PhotoEdits) {
        offered = Offer(title, edits, better, 1f)
        change(title, better)
    }

    fun setStrength(amount: Float) {
        val offer = offered ?: return
        offered = Offer(offer.title, offer.from, offer.until, amount)
        change(offer.title, offer.from.towards(offer.until, amount))
    }

    /** False once something else was changed since. */
    val isOfferCurrent get() = offered?.let { it.from.towards(it.until, it.amount) == edits || it.amount == 1f && it.until == edits } == true

    /** The part that is being worked on. */
    var selected by mutableStateOf<String?>(null)
    val local get() = edits.locals.find { it.id == selected }

    /** Moving one slider makes many changes, which count as a single step. */
    fun change(title: Int, edits: PhotoEdits, now: Long = System.currentTimeMillis()) {
        if (edits == this.edits) return
        val isSameMove = place > 0 && place == steps.lastIndex && steps[place].title == title && now - lastChange < SAME_MOVE_MILLIS
        lastChange = now
        while (steps.lastIndex > place) steps.removeAt(steps.lastIndex)
        if (isSameMove) steps[place] = EditStep(title, edits)
        else {
            steps += EditStep(title, edits)
            if (steps.size > MAX_STEPS) steps.removeAt(0)
            place = steps.lastIndex
        }
        versions[version] = versions[version].copy(edits = edits)
    }

    fun goTo(step: Int) {
        place = step.coerceIn(steps.indices)
        lastChange = 0
        versions[version] = versions[version].copy(edits = edits)
        if (local == null) selected = null
    }

    fun undo() = goTo(place - 1)
    fun redo() = goTo(place + 1)

    /** A second way of editing the same photo, starting from this one. */
    fun addVersion(name: String) {
        versions += EditVersion(name, edits)
        open(versions.lastIndex)
    }

    fun open(index: Int) {
        version = index
        steps.clear()
        steps += EditStep(R.string.history_opened, versions[index].edits)
        place = 0
        selected = null
    }

    fun removeVersion() {
        if (versions.size < 2) return
        val index = version
        versions.removeAt(index)
        open(index.coerceAtMost(versions.lastIndex))
    }

    fun changeLocal(title: Int, change: (LocalEdit) -> LocalEdit) {
        val id = selected ?: return
        change(title, edits.copy(locals = edits.locals.map { if (it.id == id) change(it) else it }))
    }

    fun addLocal(title: Int, local: LocalEdit) {
        change(title, edits.copy(locals = edits.locals + local))
        selected = local.id
    }

    /** The parts are worked in one after the other, so each sees what those before it did. */
    fun moveLocal(by: Int) = selected?.let { moveLocal(it, by) } == true

    /** Returns whether there was a place to go to. */
    fun moveLocal(id: String, by: Int): Boolean {
        val from = edits.locals.indexOfFirst { it.id == id }
        val to = from + by
        if (from < 0 || to !in edits.locals.indices) return false
        change(R.string.part_moved_order, edits.copy(locals = edits.locals.toMutableList().apply { add(to, removeAt(from)) }))
        return true
    }

    val record get() = PhotoRecord(versions.toList(), version)

    /** How it was when the editor was opened, or when it was last decided to keep it. */
    private var kept = this.record
    val hasNews get() = record.versions != kept.versions

    fun keep() {
        kept = record
    }

    /** As if nothing had been done since. Returns what is left. */
    fun discard(): PhotoRecord = kept

    private companion object {
        const val SAME_MOVE_MILLIS = 900
        const val MAX_STEPS = 200
    }
}

/** Which part of a crop frame a finger holds. */
enum class FrameGrip { Left, Top, Right, Bottom, TopLeft, TopRight, BottomLeft, BottomRight, Inside }

/** The part of [frame] near [x] and [y], or null if the finger is outside. [reach] is how close is close enough. */
fun gripOf(frame: CropFrame, x: Float, y: Float, reachX: Float, reachY: Float): FrameGrip? {
    if (x < frame.left - reachX || x > frame.right + reachX || y < frame.top - reachY || y > frame.bottom + reachY) return null
    // A small frame still has a middle to hold.
    val nearX = minOf(reachX, frame.width / 3)
    val nearY = minOf(reachY, frame.height / 3)
    val isLeft = x < frame.left + nearX
    val isRight = x > frame.right - nearX
    val isTop = y < frame.top + nearY
    val isBottom = y > frame.bottom - nearY
    return when {
        isLeft && isTop -> FrameGrip.TopLeft
        isRight && isTop -> FrameGrip.TopRight
        isLeft && isBottom -> FrameGrip.BottomLeft
        isRight && isBottom -> FrameGrip.BottomRight
        isLeft -> FrameGrip.Left
        isRight -> FrameGrip.Right
        isTop -> FrameGrip.Top
        isBottom -> FrameGrip.Bottom
        else -> FrameGrip.Inside
    }
}

/** [ratio] keeps the shape, as width by height in parts of the photo. Null leaves it free. */
fun CropFrame.moved(grip: FrameGrip, dx: Float, dy: Float, ratio: Float?): CropFrame {
    if (grip == FrameGrip.Inside) {
        val x = dx.coerceIn(-left, 1 - right)
        val y = dy.coerceIn(-top, 1 - bottom)
        return CropFrame(left + x, top + y, right + x, bottom + y)
    }
    val movesLeft = grip in setOf(FrameGrip.Left, FrameGrip.TopLeft, FrameGrip.BottomLeft)
    val movesRight = grip in setOf(FrameGrip.Right, FrameGrip.TopRight, FrameGrip.BottomRight)
    val movesTop = grip in setOf(FrameGrip.Top, FrameGrip.TopLeft, FrameGrip.TopRight)
    val movesBottom = grip in setOf(FrameGrip.Bottom, FrameGrip.BottomLeft, FrameGrip.BottomRight)
    val newLeft = if (movesLeft) (left + dx).coerceIn(0f, right - LEAST_FRAME) else left
    val newRight = if (movesRight) (right + dx).coerceIn(left + LEAST_FRAME, 1f) else right
    val newTop = if (movesTop) (top + dy).coerceIn(0f, bottom - LEAST_FRAME) else top
    val newBottom = if (movesBottom) (bottom + dy).coerceIn(top + LEAST_FRAME, 1f) else bottom
    if (ratio == null) return CropFrame(newLeft, newTop, newRight, newBottom)
    // The opposite side stays where it is. An edge without a neighbour grows to both sides.
    val centerX = (left + right) / 2
    val centerY = (top + bottom) / 2
    val roomX = if (movesLeft) right else if (movesRight) 1 - left else 2 * minOf(centerX, 1 - centerX)
    val roomY = if (movesTop) bottom else if (movesBottom) 1 - top else 2 * minOf(centerY, 1 - centerY)
    val wanted = if (movesLeft || movesRight) newRight - newLeft else (newBottom - newTop) * ratio
    val wide = wanted.coerceAtMost(minOf(roomX, roomY * ratio)).coerceAtLeast(LEAST_FRAME)
    val high = wide / ratio
    val startX = if (movesLeft) right - wide else if (movesRight) left else centerX - wide / 2
    val startY = if (movesTop) bottom - high else if (movesBottom) top else centerY - high / 2
    return CropFrame(startX, startY, startX + wide, startY + high)
}

private const val LEAST_FRAME = 0.05f
