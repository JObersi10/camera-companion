package app.jobersi10.cameracompanion.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class VisualTrackerTest {
    private val background = Texture(seed = 1, hue = 90)
    private val subject = Texture(seed = 2, hue = 0)
    private val other = Texture(seed = 3, hue = 200)

    /** Soft random blotches of one colour, a little like real surfaces. */
    private class Texture(seed: Int, val hue: Int, private val side: Texture? = null, private val share: Float = 0f) {
        private val random = Random(seed)
        private val coarse = List(41 * 31) { random.nextFloat() * 200 + 20 }

        /** Halfway turned, both sides of it can be seen. */
        fun at(x: Float, y: Float): Float = if (side == null) own(x, y) else own(x, y) * (1 - share) + side.at(x, y) * share

        private fun own(x: Float, y: Float): Float {
            val column = (x / 8).toInt().coerceIn(0, 39)
            val row = (y / 8).toInt().coerceIn(0, 29)
            val right = x / 8 - column
            val down = y / 8 - row
            fun value(c: Int, r: Int) = coarse[r * 41 + c]
            return (value(column, row) * (1 - right) + value(column + 1, row) * right) * (1 - down) +
                (value(column, row + 1) * (1 - right) + value(column + 1, row + 1) * right) * down
        }
    }

    private inner class Scene(val shift: Float = 0f, val light: Float = 1f, val noise: Random = Random(9)) {
        private val pixels = FloatArray(WIDTH * HEIGHT) { background.at((it % WIDTH + shift).mod(WIDTH - 1f), (it / WIDTH).toFloat()) }
        private val hues = IntArray(WIDTH * HEIGHT) { background.hue }

        fun put(what: Texture, x: Float, y: Float, size: Float = 40f) = apply {
            for (row in 0 until HEIGHT) for (column in 0 until WIDTH) {
                val inX = (column - x) / size + 0.5f
                val inY = (row - y) / size + 0.5f
                if (inX in 0f..1f && inY in 0f..1f) {
                    pixels[row * WIDTH + column] = what.at(inX * 40, inY * 40)
                    hues[row * WIDTH + column] = what.hue
                }
            }
        }

        fun picture(): TrackingPicture {
            val values = FloatArray(pixels.size) { (pixels[it] * light + noise.nextFloat() * 10).coerceIn(0f, 255f) }
            val colors = ByteArray(pixels.size) {
                val value = values[it].toInt()
                when (hues[it]) {
                    0 -> colorGroup(value, value / 4, value / 4)
                    90 -> colorGroup(value / 3, value, value / 4)
                    else -> colorGroup(value / 4, value / 3, value)
                }
            }
            return TrackingPicture(WIDTH, HEIGHT, values, colors)
        }
    }

    private fun started(x: Float = 100f, y: Float = 100f) = VisualTracker().apply {
        start(Scene().put(subject, x, y).picture(), x / WIDTH, y / HEIGHT, 40f / WIDTH, 40f / HEIGHT)
    }

    private fun assertNear(x: Float, y: Float, box: FocusBox?, tolerance: Float = 4f) {
        assertNotNull("lost at $x, $y", box)
        assertEquals(x, box!!.centerX * WIDTH, tolerance)
        assertEquals(y, box.centerY * HEIGHT, tolerance)
    }

    @Test
    fun `follows the subject while background and light change`() {
        val tracker = started()
        for (step in 1..40) {
            val x = 100f + step * 3
            val y = 100f + step
            assertNear(x, y, tracker.update(Scene(shift = step * 2f, light = 1 - step * 0.01f).put(subject, x, y).picture()))
        }
    }

    @Test
    fun `follows a subject that comes closer`() {
        val tracker = started()
        var box: FocusBox? = null
        for (step in 1..40) box = tracker.update(Scene().put(subject, 100f + step, 100f, 40f + step * 0.6f).picture())
        assertNear(140f, 100f, box, tolerance = 6f)
        assertEquals(64f, box!!.height * HEIGHT, 12f)
    }

    @Test
    fun `reports a hidden subject as lost, ignores others and finds it again`() {
        val tracker = started()
        repeat(5) { assertNotNull(tracker.update(Scene().put(subject, 100f, 100f).picture())) }
        repeat(20) { assertNull(tracker.update(Scene().put(other, 110f, 100f).picture())) }
        repeat(5) { assertNull(tracker.update(Scene().picture())) }
        val pictures = List(2) { Scene().put(subject, 112f, 104f).picture() }
        assertNear(112f, 104f, pictures.firstNotNullOfOrNull(tracker::update))
    }

    @Test
    fun `a subject that leaves the frame is lost, not swapped, and found on the other side`() {
        val tracker = started(x = 250f)
        for (step in 1..14) tracker.update(Scene(shift = step * 4f).put(subject, 250f + step * 8, 100f).picture())
        repeat(30) { assertNull(tracker.update(Scene(shift = 60f + it * 4).put(other, 200f, 100f).picture())) }
        val pictures = List(4) { Scene(shift = 200f).put(other, 200f, 100f).put(subject, 60f, 140f).picture() }
        assertNear(60f, 140f, pictures.firstNotNullOfOrNull(tracker::update), tolerance = 6f)
    }

    @Test
    fun `it tells somebody who runs off from a snap to something else`() {
        val runs = started(x = 60f).apply { isLocked = true }
        var x = 60f
        for (step in 1..9) {
            x += step * 4f
            assertNear(x, 100f, runs.update(Scene().put(subject, x, 100f).picture()), tolerance = 8f)
        }
        // Gone from one picture to the next, and the same thing is suddenly far away.
        val snaps = started(x = 60f).apply { isLocked = true }
        repeat(5) { snaps.update(Scene().put(subject, 60f, 100f).picture()) }
        assertNull(snaps.update(Scene().put(subject, 160f, 100f).picture()))
    }

    @Test
    fun `after a snap, the same thing far away is not taken for the subject two pictures later`() {
        val tracker = started(x = 60f).apply { isLocked = true }
        repeat(5) { tracker.update(Scene().put(subject, 60f, 100f).picture()) }
        // Hidden for a moment while something alike stands elsewhere, then visible again.
        repeat(6) { tracker.update(Scene().put(subject, 200f, 100f).picture())?.let { box -> assertNear(60f, 100f, box, tolerance = 30f) } }
        val back = (1..6).firstNotNullOfOrNull { tracker.update(Scene().put(subject, 60f, 100f).put(subject, 200f, 100f).picture()) }
        assertNear(60f, 100f, back)
    }

    @Test
    fun `something in the room that looks just like the subject is not taken for it, also while the camera turns`() {
        val tracker = started(x = 80f).apply { isLocked = true }
        // The camera turns slowly, so the double moves with the background, and the subject does not.
        fun scene(step: Int) = Scene(shift = step * 0.5f).put(subject, 230f - step * 0.5f, 100f)
        fun room(step: Int) = Framing(-step * 0.5f / WIDTH, 0f)
        for (step in 0..120) assertNear(80f, 100f, tracker.update(scene(step).put(subject, 80f, 100f).picture(), room = room(step)))
        assertEquals(1, tracker.doubleCount)
        for (step in 121..200) assertNull("step $step", tracker.update(scene(step).picture(), room = room(step)))
        val back = (201..215).firstNotNullOfOrNull { step -> tracker.update(scene(step).put(subject, 50f, 100f).picture(), room = room(step)) }
        assertNear(50f, 100f, back)
    }

    /** Somebody whose shirt is the followed box, and whose head is above it. */
    private fun body(x: Float, y: Float) = Body(
        FocusBox(BoxKind.Face, false, x / WIDTH, (y - 25) / HEIGHT, 16f / WIDTH, 20f / HEIGHT), FocusBox(BoxKind.Tracking, false, x / WIDTH, y / HEIGHT, 40f / WIDTH, 40f / HEIGHT),
    )

    private fun people(vararg bodies: Body) = People(bodies.map { it.head }, isNew = true)

    private fun startedOnSomebody(x: Float) = VisualTracker().apply {
        isLocked = true
        start(Scene().put(subject, x, 100f).picture(), x / WIDTH, 100f / HEIGHT, 40f / WIDTH, 40f / HEIGHT, body(x, 100f))
    }

    @Test
    fun `when somebody was chosen, a thing that looks just like them is not followed`() {
        val tracker = startedOnSomebody(80f)
        repeat(10) { assertNear(80f, 100f, tracker.update(Scene().put(subject, 80f, 100f).picture(), people = people(body(80f, 100f)))) }
        // They are gone, and their jacket hangs on a chair.
        repeat(60) { assertNull(tracker.update(Scene().put(subject, 200f, 100f).picture(), people = people())) }
        val back = (1..15).firstNotNullOfOrNull { tracker.update(Scene().put(subject, 200f, 100f).put(subject, 60f, 100f).picture(), people = people(body(60f, 100f))) }
        assertNear(60f, 100f, back, tolerance = 8f)
    }

    @Test
    fun `things on a table that look like somebody are not taken for the lost subject, but somebody seen from behind is once they move`() {
        fun faceless(x: Float) = body(x, 100f).head.let { People(listOf(it), isNew = true, withFace = emptySet()) }
        val tracker = startedOnSomebody(80f)
        repeat(10) { tracker.update(Scene().put(subject, 80f, 100f).picture(), people = people(body(80f, 100f))) }
        repeat(20) { assertNull(tracker.update(Scene().picture(), people = people())) }
        repeat(60) { assertNull("a thing", tracker.update(Scene().put(subject, 110f, 100f).picture(), people = faceless(110f))) }
        val back = (1..40).firstNotNullOfOrNull { step -> (110f - step).let { x -> tracker.update(Scene().put(subject, x, 100f).picture(), people = faceless(x)) } }
        assertNotNull("somebody who walks", back)
    }

    /** Head and shoulders, with the head [size] pixels high. */
    private fun Scene.putSomebody(x: Float, y: Float, size: Float) = put(subject, x, y + size * 1.5f, size * 2).put(other, x, y, size)
    private fun head(x: Float, y: Float, size: Float) = FocusBox(BoxKind.Face, false, x / WIDTH, y / HEIGHT, size * 0.8f / WIDTH, size / HEIGHT)

    @Test
    fun `somebody who comes so close that only the face is left is still followed, and also when they go back`() {
        val tracker = VisualTracker().apply { isLocked = true }
        fun size(step: Int) = 24f + step * 1.2f
        fun y(step: Int) = 60f + step * 1.8f
        tracker.start(Scene().putSomebody(150f, y(0), size(0)).picture(), 150f / WIDTH, (y(0) + 14) / HEIGHT, 58f / WIDTH, 58f / HEIGHT, Body.ofFace(head(150f, y(0), size(0) / 1.28f)))
        for (step in (1..70) + (0..30).map { 70 } + (69 downTo 0)) {
            // Close up, somebody is only noticed now and then.
            val seen = if (step < 30 || step % 6 == 0) people(Body(head(150f, y(step), size(step)), head(150f, y(step), size(step)))) else People(emptyList(), isNew = step % 3 == 0)
            val box = tracker.update(Scene().putSomebody(150f, y(step), size(step)).picture(), people = seen)
            assertNotNull("lost at $step", box)
            assertEquals("beside them at $step", 150f, box!!.centerX * WIDTH, size(step) * 0.5f)
        }
        assertEquals(60f, tracker.update(Scene().putSomebody(150f, y(0), size(0)).picture())!!.centerY * HEIGHT, 40f)
    }

    @Test
    fun `somebody close to the camera is never swapped for a small face on the wall behind them`() {
        for (clothes in listOf(subject, other)) staysOnMe(clothes)
    }

    private fun staysOnMe(clothes: Texture) {
        val tracker = VisualTracker().apply { isLocked = true }
        fun scene(isThere: Boolean) = Scene().put(other, 190f, 90f, 12f).put(clothes, 190f, 106f, 24f).also { if (isThere) it.putSomebody(150f, 90f, 80f) }
        val poster = Body(head(190f, 90f, 12f), head(190f, 90f, 12f))
        val me = Body(head(150f, 90f, 80f), head(150f, 90f, 80f))
        tracker.start(scene(true).picture(), 150f / WIDTH, 138f / HEIGHT, 190f / WIDTH, 190f / HEIGHT, me)
        repeat(20) { tracker.update(scene(true).picture(), people = people(me)) }
        // The network misses the large face, and sees only the poster, as it did in the log.
        repeat(60) { step ->
            val box = tracker.update(scene(true).picture(), people = if (step % 10 == 9) people(me, poster) else people(poster))
            assertNotNull("lost at $step", box)
            assertEquals("at $step", 150f, box!!.centerX * WIDTH, 20f)
        }
        // In the same clothes it cannot be told by them, only by its size.
        assertEquals(if (clothes === subject) 0 else 1, tracker.strangerCount)
        // They leave, and the poster still hangs there.
        repeat(150) { step -> assertNull("on the poster at $step", tracker.update(scene(false).picture(), people = people(poster))) }
        assertNotNull((1..20).firstNotNullOfOrNull { tracker.update(scene(true).picture(), people = people(me, poster)) })
    }

    @Test
    fun `somebody right in front of the camera is found again, although a small face was followed by mistake`() {
        // In the log the large face was seen ten times a second for five seconds, and refused.
        val tracker = startedOnSomebody(80f)
        repeat(20) { tracker.update(Scene().put(subject, 80f, 100f).picture(), people = people(body(80f, 100f))) }
        repeat(20) { tracker.update(Scene().picture(), people = people()) }
        fun scene() = Scene().put(other, 250f, 100f).put(subject, 237f, 100f, size = 14f)
        // A small one that is a bit like them is followed for a while.
        assertNotNull((1..60).map { tracker.update(scene().picture(), people = people(body(250f, 100f))) }.last())
        // Then they stand close, in light that changes all colours.
        val me = head(110f, 120f, 110f)
        val back = (1..30).map { tracker.update(scene().put(background, 110f, 120f, 110f).picture(), people = People(listOf(me, body(250f, 100f).head), isNew = it % 3 == 0)) }
        assertEquals(110f, back.last()!!.centerX * WIDTH, 15f)
    }

    @Test
    fun `whoever was measured much too small is taken back although they look five times as large now`() {
        // In the log a face was in plain view for five minutes, and nobody believed that it was theirs.
        val tracker = startedOnSomebody(80f)
        repeat(20) { tracker.update(Scene().put(subject, 80f, 100f).picture(), people = people(body(80f, 100f))) }
        val before = body(80f, 100f).head
        repeat(4) { step -> tracker.update(Scene().put(subject, 80f, 100f).picture(), people = people(Body(before.copy(width = before.width / (1.5f + step * 0.5f), height = before.height / (1.5f + step * 0.5f)), body(80f, 100f).chest))) }
        repeat(40) { tracker.update(Scene().picture(), people = people()) }
        val large = head(160f, 90f, 56f)
        fun back() = Scene().put(subject, 160f, 120f, 110f).picture()
        assertNotNull((1..60).firstNotNullOfOrNull { tracker.update(back(), people = people(Body(large, large))) })
    }

    @Test
    fun `whoever walked away is not swapped for somebody who steps in front of the camera`() {
        val tracker = startedOnSomebody(80f)
        val large = head(230f, 120f, 110f)
        for (step in 0..60) assertNear(80f + step / 2f, 100f, tracker.update(
            Scene().put(other, 230f, 120f, 110f).put(subject, 80f + step / 2f, 100f).picture(), people = people(body(80f + step / 2f, 100f), Body(large, large)),
        ), tolerance = 8f)
    }

    @Test
    fun `somebody on a poster is not taken for the one who was lost`() {
        val tracker = startedOnSomebody(80f)
        fun scene() = Scene().put(subject, 220f, 100f)
        repeat(40) { assertNear(80f, 100f, tracker.update(scene().put(subject, 80f, 100f).picture(), people = people(body(80f, 100f), body(220f, 100f)))) }
        repeat(60) { assertNull(tracker.update(scene().picture(), people = people(body(220f, 100f)))) }
        assertNotNull((1..15).firstNotNullOfOrNull { tracker.update(scene().put(subject, 120f, 100f).picture(), people = people(body(120f, 100f), body(220f, 100f))) })
    }

    @Test
    fun `a poster that was taken for them gives itself away by never moving, and is remembered`() {
        val tracker = startedOnSomebody(80f)
        val noise = Random(5)
        // The poster is never seen together with them, and has a bit of the colour of their clothes.
        fun poster(x: Float) = Scene().put(other, x, 100f).put(subject, x - 13f, 100f, size = 14f)
        fun shaky(x: Float) = body(x + noise.nextFloat() - 0.5f, 100f + noise.nextFloat() - 0.5f)
        repeat(30) { tracker.update(Scene().put(subject, 80f, 100f).picture(), people = people(shaky(80f))) }
        repeat(20) { tracker.update(Scene().picture(), people = people()) }
        val seconds = (0 until 400).map { tracker.update(poster(220f).picture(), people = people(shaky(220f))) }
        // Otherwise this would prove nothing.
        assertNotNull(seconds.firstNotNullOfOrNull { it })
        assertNull("still on the poster", seconds.last())
        // Also not after the camera turned, so that it hangs somewhere else.
        repeat(100) { assertNull(tracker.update(poster(120f).picture(), people = people(shaky(120f)))) }
        assertNotNull((1..15).firstNotNullOfOrNull { tracker.update(poster(240f).put(subject, 90f, 100f).picture(), people = people(shaky(90f), shaky(240f))) })
    }

    @Test
    fun `whoever looks smaller for a moment, turned away or leaning back, is not noted as a stranger`() {
        val tracker = VisualTracker().apply { isLocked = true }
        fun person(x: Float, size: Float) = head(x, 90f, size).let { Body(it, it) }
        // Their clothes lie in front of something that the smaller box takes for theirs.
        fun scene() = Scene().put(other, 190f, 90f, 12f).put(other, 190f, 106f, 24f).putSomebody(150f, 90f, 80f).picture()
        tracker.start(scene(), 150f / WIDTH, 138f / HEIGHT, 190f / WIDTH, 190f / HEIGHT, person(150f, 80f))
        repeat(20) { tracker.update(scene(), people = people(person(150f, 80f))) }
        repeat(8) { tracker.update(scene(), people = people(person(190f, 12f))) }
        assertEquals("they are alone", 0, tracker.strangerCount)
        tracker.update(scene(), people = people(person(150f, 80f), person(190f, 12f)))
        assertEquals("now somebody else is beside them", 1, tracker.strangerCount)
    }

    @Test
    fun `whoever was once followed is never refused for having been left for something else`() {
        val tracker = startedOnSomebody(80f)
        fun me(x: Float) = Scene().put(subject, x, 100f).picture()
        repeat(20) { tracker.update(me(80f), people = people(body(80f, 100f))) }
        repeat(20) { tracker.update(Scene().picture(), people = people()) }
        for (step in 0..40) tracker.update(me(120f + step), people = people(body(120f + step, 100f)))
        // A tap on a thing, and then on them again.
        tracker.start(Scene().put(subject, 160f, 100f).put(other, 260f, 100f).picture(), 260f / WIDTH, 100f / HEIGHT, 40f / WIDTH, 40f / HEIGHT)
        assertEquals(0, tracker.strangerCount)
    }

    @Test
    fun `somebody who walks about is not refused, although they were taken for a stranger`() {
        val tracker = startedOnSomebody(80f)
        fun poster() = Scene().put(other, 250f, 100f).put(subject, 237f, 100f, size = 14f)
        // In plain view, somebody in these clothes stood beside them, so they are known as a stranger.
        repeat(40) { tracker.update(poster().put(subject, 80f, 100f).picture(), people = people(body(80f, 100f), body(250f, 100f))) }
        assertEquals(1, tracker.strangerCount)
        repeat(20) { tracker.update(Scene().picture(), people = people()) }
        // Now the subject wears that as well, and walks.
        val back = (0..90).firstNotNullOfOrNull { step ->
            val x = 100f + step
            tracker.update(Scene().put(other, x, 100f).put(subject, x - 13f, 100f, size = 14f).picture(), people = people(body(x, 100f)))
        }
        assertNotNull(back)
    }

    @Test
    fun `whoever stands still after coming back is not taken for a picture`() {
        val tracker = startedOnSomebody(80f)
        repeat(30) { tracker.update(Scene().put(subject, 80f, 100f).picture(), people = people(body(80f, 100f))) }
        repeat(20) { tracker.update(Scene().picture(), people = people()) }
        (1..15).firstNotNullOfOrNull { tracker.update(Scene().put(subject, 150f, 100f).picture(), people = people(body(150f, 100f))) }
        repeat(300) { assertNear(150f, 100f, tracker.update(Scene().put(subject, 150f, 100f).picture(), people = people(body(150f, 100f)))) }
    }

    @Test
    fun `whoever was chosen may come back to where they were before`() {
        val tracker = startedOnSomebody(80f)
        // Back and forth, so that they were seen at every place many times.
        for (step in 0..150) {
            val x = 160f + 80 * kotlin.math.sin(step / 12f - 1.57f)
            tracker.update(Scene().put(subject, x, 100f).picture(), people = people(body(x, 100f)))
        }
        repeat(30) { tracker.update(Scene().picture(), people = people()) }
        val back = (1..15).firstNotNullOfOrNull { tracker.update(Scene().put(subject, 160f, 100f).picture(), people = people(body(160f, 100f))) }
        assertNear(160f, 100f, back, tolerance = 8f)
    }

    @Test
    fun `a chosen thing is followed as before, whoever walks by`() {
        val tracker = started(x = 80f).apply { isLocked = true }
        repeat(60) { assertNear(80f, 100f, tracker.update(Scene().put(subject, 80f, 100f).put(other, 200f, 100f).picture(), people = people(body(200f, 100f)))) }
        assertEquals(false, tracker.isPerson)
    }

    @Test
    fun `whoever stepped out is recognised while the camera turns to them, wherever they are`() {
        val tracker = started(x = 250f).apply { isLocked = true }
        for (step in 1..12) tracker.update(Scene().put(subject, 250f + step * 8, 100f).picture())
        repeat(10) { tracker.update(Scene(shift = it * 9f).picture()) }
        // Seen for the first time in the middle, because the picture was blurred before.
        assertNotNull((1..8).firstNotNullOfOrNull { step -> tracker.update(Scene(shift = 90f + step * 6).put(subject, 180f - step * 6, 100f).picture()) })
    }

    @Test
    fun `after the subject left, something alike in the middle is not taken for it, but the subject itself is`() {
        val tracker = started(x = 250f).apply { isLocked = true }
        for (step in 1..14) tracker.update(Scene(shift = step * 4f).put(subject, 250f + step * 8, 100f).picture())
        // The same shape in the middle, which hardly differs in colour.
        repeat(40) { assertNull(tracker.update(Scene(shift = 60f + it).put(other, 160f, 100f).picture())) }
        val back = (0..40).firstNotNullOfOrNull { step -> tracker.update(Scene(shift = 100f).put(other, 160f, 100f).put(subject, 300f - minOf(step, 10) * 3f, 100f).picture()) }
        // On its way in from the right, and not at 160, where the other one stands.
        assertNear(285f, 100f, back, tolerance = 20f)
    }

    @Test
    fun `keeps up with a subject that moves half its size per frame`() {
        val tracker = started(x = 40f)
        for (step in 1..11) {
            // Speeds up first, as real things do.
            val x = 40f + if (step < 4) step * step * 3f else 27f + (step - 3) * 22f
            assertNear(x, 100f, tracker.update(Scene().put(subject, x, 100f).picture()), tolerance = 6f)
        }
    }

    @Test
    fun `finds a subject that jumps by more than twice its size between two frames`() {
        val tracker = started()
        repeat(3) { tracker.update(Scene().put(subject, 100f, 100f).picture()) }
        assertNear(195f, 110f, tracker.update(Scene().put(subject, 195f, 110f).picture()), tolerance = 6f)
    }

    /** Smears the picture sideways, as a quick movement does while the camera exposes. */
    private fun TrackingPicture.blurred(length: Int) = TrackingPicture(
        width, height,
        FloatArray(pixels.size) { i ->
            val row = i / width
            (-length / 2..length / 2).map { pixels[row * width + (i % width + it).coerceIn(0, width - 1)] }.average().toFloat()
        },
        colors,
    )

    @Test
    fun `holds on while quick movement blurs the subject and is exact again afterwards`() {
        val tracker = started(x = 60f)
        repeat(3) { tracker.update(Scene().put(subject, 60f, 100f).picture()) }
        for (step in 1..6) {
            val x = 60f + step * 25
            assertNear(x, 100f, tracker.update(Scene().put(subject, x, 100f).picture().blurred(36)), tolerance = 12f)
        }
        repeat(2) { tracker.update(Scene().put(subject, 214f, 100f).picture()) }
        assertNear(214f, 100f, tracker.update(Scene().put(subject, 214f, 100f).picture()))
    }

    private fun face(x: Float, y: Float) = FocusBox(BoxKind.Face, true, x / WIDTH, (y - 8) / HEIGHT, 24f / WIDTH, 24f / HEIGHT)

    @Test
    fun `a person is picked up again by their face, even when they look different`() {
        val tracker = started()
        repeat(8) { tracker.update(Scene().put(subject, 100f, 100f).picture(), listOf(face(100f, 100f))) }
        repeat(5) { assertNull(tracker.update(Scene().picture())) }
        // Same colours, but another pattern, as after turning around.
        val turned = Texture(seed = 7, hue = 0)
        assertNear(220f, 120f, tracker.update(Scene().put(turned, 220f, 120f).picture(), listOf(face(220f, 120f))))
        assertNear(224f, 120f, tracker.update(Scene().put(turned, 224f, 120f).picture()), tolerance = 6f)
    }

    @Test
    fun `a thing in front of somebody is never swapped for their face, but found again itself`() {
        val tracker = VisualTracker().apply {
            isLocked = true
            start(Scene().put(subject, 100f, 100f).picture(), 100f / WIDTH, 100f / HEIGHT, 40f / WIDTH, 40f / HEIGHT, isThing = true)
        }
        repeat(8) { tracker.update(Scene().put(subject, 100f, 100f).picture(), listOf(face(100f, 100f))) }
        repeat(5) { assertNull(tracker.update(Scene().picture())) }
        // Somebody in the same colours, such as the hand and the face behind it.
        val somebody = Texture(seed = 7, hue = 0)
        repeat(20) { assertNull(tracker.update(Scene().put(somebody, 220f, 120f).picture(), listOf(face(220f, 120f)), people = people(body(220f, 120f)))) }
        val back = (1..20).firstNotNullOfOrNull { tracker.update(Scene().put(subject, 120f, 110f).put(somebody, 220f, 120f).picture(), listOf(face(220f, 120f)), people = people(body(220f, 120f))) }
        assertNear(120f, 110f, back, tolerance = 8f)
    }

    private fun thing() = VisualTracker().apply {
        isLocked = true
        start(Scene().put(subject, 100f, 100f).picture(), 100f / WIDTH, 100f / HEIGHT, 40f / WIDTH, 40f / HEIGHT, isThing = true)
    }

    @Test
    fun `a thing is found again closer, further away, and from a side that was seen before`() {
        for (size in listOf(28f, 32f, 46f, 60f, 70f)) {
            val tracker = thing()
            repeat(20) { tracker.update(Scene().put(subject, 100f, 100f).picture()) }
            repeat(10) { tracker.update(Scene().picture()) }
            fun next() = tracker.update(Scene().put(subject, 130f, 110f, size).picture())
            assertNotNull("size $size", (1..15).firstNotNullOfOrNull { next() })
            // The first look is a rough one. Right after it, the box sits on the thing and stays there.
            val boxes = List(20) { next() }
            boxes.forEach { assertNotNull("lost again in size $size", it) }
            assertNear(130f, 110f, boxes.last(), tolerance = size * 0.2f)
        }
        val side = Texture(seed = 21, hue = 0)
        val tracker = thing()
        fun turned(share: Float) = Texture(seed = 2, hue = 0, side, share)
        for (i in 1..90) assertNotNull("lost while it turned, at $i", tracker.update(Scene().put(turned(minOf(1f, i / 60f)), 100f, 100f).picture()))
        repeat(10) { tracker.update(Scene().picture()) }
        assertNear(130f, 110f, (1..40).firstNotNullOfOrNull { tracker.update(Scene().put(turned(1f), 130f, 110f).picture()) }, tolerance = 8f)
    }

    @Test
    fun `nothing else of the same colour is taken for a thing that is gone, in no size`() {
        for (seed in 30..35) for (size in listOf(34f, 40f, 56f)) {
            val tracker = thing()
            repeat(40) { tracker.update(Scene().put(subject, 100f, 100f).picture()) }
            repeat(150) { assertNull("taken for it: $seed in size $size", tracker.update(Scene().put(Texture(seed, hue = 0), 200f, 120f, size).picture())) }
        }
    }

    @Test
    fun `someone else in other clothes is not taken for the lost person`() {
        val tracker = started()
        repeat(8) { tracker.update(Scene().put(subject, 100f, 100f).picture(), listOf(face(100f, 100f))) }
        repeat(5) { tracker.update(Scene().picture()) }
        repeat(4) { assertNull(tracker.update(Scene().put(other, 220f, 120f).picture(), listOf(face(220f, 120f)))) }
    }

    @Test
    fun `colours are grouped by hue and greys by brightness`() {
        assertEquals(0, colorGroup(255, 10, 10).toInt())
        assertEquals(4, colorGroup(10, 255, 10).toInt())
        assertEquals(8, colorGroup(10, 10, 255).toInt())
        assertEquals(12, colorGroup(20, 20, 20).toInt())
        assertEquals(15, colorGroup(250, 250, 245).toInt())
    }

    private companion object {
        const val WIDTH = 320
        const val HEIGHT = 213
    }
}
