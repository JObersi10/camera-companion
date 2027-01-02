package app.jobersi10.cameracompanion.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MovementTest {
    private fun point(second: Int, pan: Float, tilt: Float = 0f) = MovementPoint(second * 1000L, GimbalAngles(pan, tilt))
    private val sweep = Movement("1", "Sweep", listOf(point(0, 0f), point(1, 4f, 1f), point(2, 14f, 3f), point(3, 26f, 3f), point(4, 32f, 2f), point(5, 32f, 2f), point(6, 20f, 0f), point(7, 10f, -3f), point(8, 8f, -3f)))

    /** It tilts almost twice as fast as it pans, needs a moment to get going, and tells once a second where it was a little earlier. */
    private class LazyGimbal(private val full: Float, private val inertia: Float, private val reportDelay: Int) : Gimbal {
        override val state = MutableStateFlow(GimbalState.Ready)
        override val report = MutableStateFlow(GimbalReport(GimbalAngles(-10f, 5f)))
        override val found = MutableStateFlow(emptyList<GimbalDevice>())
        var pan = -10f; var tilt = 5f
        private var speed = 0f to 0f
        private var asked = 0f to 0f
        private val past = ArrayDeque<GimbalAngles>()
        var fastest = 0f

        fun step(tick: Int) {
            speed = speed.first + (asked.first * full - speed.first) * inertia to speed.second + (asked.second * full * 1.9f - speed.second) * inertia
            pan += speed.first * 0.02f; tilt += speed.second * 0.02f
            past.addLast(GimbalAngles(turnBetween(0f, pan), tilt))
            if (past.size > reportDelay + 1) past.removeFirst()
            if (tick % 50 == 0) report.value = GimbalReport(past.first())
        }

        override fun move(pan: Float, tilt: Float) { asked = pan to tilt; fastest = max(fastest, max(abs(pan), abs(tilt))) }
        override fun goTo(angles: GimbalAngles, seconds: Float) { pan = angles.pan; tilt = angles.tilt; asked = 0f to 0f }
        override fun search() = Unit
        override fun connect(device: GimbalDevice) = Unit
        override suspend fun waitFor(device: GimbalDevice) = Unit
        override fun disconnect() = Unit
        override fun center() = Unit
        override fun setPushMode(isOn: Boolean) = Unit
        override fun calibrate() = Unit
        override fun setAsleep(isAsleep: Boolean) = Unit
    }

    @Test
    fun `the way runs through every point, smoothly, and never beyond`() {
        sweep.points.forEach { assertEquals(it.angles.pan, sweep.at(it.atMillis.toFloat()).pan, 0.01f) }
        val way = (0..8000 step 20).map { sweep.at(it.toFloat()).pan }
        assertTrue(way.all { it in -0.001f..32.001f })
        assertTrue("no jumps", way.zipWithNext { a, b -> abs(b - a) }.max() < 0.4f)
        assertEquals(sweep.at(3000f), sweep.backwards().at(5000f))
        assertEquals(sweep, sweep.backwards().backwards())
    }

    @Test
    fun `a gimbal that is slow and late still draws the recorded way, and ends where it ended`() = runTest {
        for ((full, inertia, late) in listOf(Triple(52f, 0.5f, 0), Triple(44f, 0.1f, 15), Triple(57f, 0.15f, 20))) {
            val gimbal = LazyGimbal(full, inertia, late)
            val world = launch { var tick = 0; while (true) { gimbal.step(tick++); delay(20) } }
            var farthest = 0f
            val began = currentTime + 1_400
            val playing = async { gimbal.play(sweep, 8f) { currentTime } }
            val watching = launch {
                delay(1_400)
                while (currentTime - began < 8_000) { farthest = max(farthest, abs(gimbal.pan - sweep.at((currentTime - began).toFloat()).pan)); delay(20) }
            }
            assertNull(playing.await())
            watching.cancel()
            delay(500)
            assertTrue("$full $inertia $late strayed $farthest", farthest < 5.5f)
            assertEquals("$full $inertia $late", 8f, gimbal.pan, 1f)
            assertEquals(-3f, gimbal.tilt, 1f)
            world.cancel()
        }
    }

    @Test
    fun `it is never played faster than the gimbal can turn`() {
        val fast = Movement("2", "Fast", listOf(point(0, 0f), point(1, 20f), point(2, 72f)))
        assertEquals(4f, fast.leastSeconds, 0.01f)
        assertEquals(1f, Movement("3", "Slow", listOf(point(0, 0f), point(2, 2f))).leastSeconds, 0.01f)
    }

    @Test
    fun `one direction is centred in a single quick turn, and stays within what is safe`() = runTest {
        val turns = mutableListOf<Pair<GimbalAngles, Float>>()
        val lazy = LazyGimbal(52f, 0.5f, 0)
        val gimbal = object : Gimbal by lazy {
            override fun goTo(angles: GimbalAngles, seconds: Float) { turns += angles to seconds }
        }
        fun from(pan: Float) { turns.clear(); lazy.report.value = GimbalReport(GimbalAngles(pan, 20f, 5f)) }
        from(90f)
        val began = currentTime
        gimbal.hurry { it.copy(pan = 0f) }
        assertEquals(listOf(GimbalAngles(0f, 20f, 5f) to 1.5f), turns)
        assertTrue("took ${currentTime - began} ms", currentTime - began < 2_000)
        from(-180f)
        gimbal.hurry { it.copy(pan = 0f) }
        assertEquals("a long way takes longer", 3f, turns.single().second, 0.01f)
        from(180f)
        val turning = launch { gimbal.hurry { it.copy(pan = 0f) } }
        delay(1_000)
        turning.cancel()
        delay(1)
        assertEquals("stops where it is", 180f, turns.last().first.pan, 0.01f)
    }

    @Test
    fun `playing stops the gimbal when it is cancelled, and says when it was lost`() = runTest {
        val gimbal = LazyGimbal(32f, 0.5f, 0)
        val world = launch { var tick = 0; while (true) { gimbal.step(tick++); delay(20) } }
        val playing = launch { gimbal.play(sweep, 8f) { currentTime } }
        delay(3_500)
        playing.cancel()
        delay(500)
        val here = gimbal.pan
        delay(1_000)
        assertEquals(here, gimbal.pan, 0.1f)
        val lost = async { gimbal.play(sweep, 8f) { currentTime } }
        delay(3_000)
        gimbal.state.value = GimbalState.Lost
        assertEquals(StepProblem.NoGimbal, lost.await())
        world.cancel()
    }

    @Test
    fun `a recording leaves out the rest at both ends, keeps pauses, and goes on beyond half a turn`() {
        val recorder = MovementRecorder()
        val way = listOf(150f, 150.2f, 150.1f, 160f, 175f, -170f, -170f, -170f, -160f, -160.1f, -160f)
        way.forEachIndexed { second, pan -> repeat(10) { recorder.add(GimbalAngles(pan, 0f), second * 1000L + it * 100) } }
        val points = recorder.finish()!!
        assertEquals(listOf(150.1f, 160f, 175f, 190f, 190f, 190f, 200f), points.map { it.angles.pan }.map { Math.round(it * 10) / 10f })
        assertEquals((0..6).map { it * 1000L }, points.map { it.atMillis })
        val still = MovementRecorder()
        repeat(50) { still.add(GimbalAngles(10f + (it % 2) * 0.2f, 0f), it * 200L) }
        assertNull(still.finish())
        assertNull(MovementRecorder().finish())
    }

    @Test
    fun `the gimbal goes where the phone turned to, and does not swing about it`() = runTest {
        for ((full, inertia, late) in listOf(Triple(52f, 0.5f, 0), Triple(46f, 0.2f, 10), Triple(58f, 0.2f, 15))) {
            val gimbal = LazyGimbal(full, inertia, late).apply { pan = 0f; tilt = 0f }
            val phone = PhoneAim(strength = 1f)
            val chaser = AngleChaser()
            val way = mutableListOf<Float>()
            val height = mutableListOf<Float>()
            repeat(400) { tick ->
                gimbal.step(tick)
                // The phone turns by 40 degrees within a second, and is held still from then on.
                val look = ((tick - 50).coerceIn(0, 50) * 0.8f).let { GimbalAngles(it, it / 2) }
                val here = gimbal.report.value.angles!!
                if (tick % 2 == 0) chaser.speed(here, phone.follow(look, here, tick * 20L), phone.pace, tick * 20L).let { (pan, tilt) -> gimbal.move(pan, tilt) }
                way += gimbal.pan
                height += gimbal.tilt
            }
            assertTrue("$full $inertia $late went to ${way.max()}", way.max() < 47f)
            assertTrue("$full $inertia $late swings between ${way.takeLast(150).min()} and ${way.takeLast(150).max()}", way.takeLast(150).all { abs(it - 40f) < 4f })
            assertTrue("$full $inertia $late rose to ${height.max()}", height.max() < 25f)
            assertTrue("$full $inertia $late swings between ${height.takeLast(150).min()} and ${height.takeLast(150).max()}", height.takeLast(150).all { abs(it - 20f) < 3f })
        }
    }

    /** Android's matrix for a phone held upright, turned right by [pan] and looking up by [tilt], and rolled as if held sideways. */
    private fun held(pan: Double, tilt: Double, roll: Double): FloatArray {
        val p = Math.toRadians(pan); val t = Math.toRadians(tilt); val r = Math.toRadians(roll)
        val look = doubleArrayOf(sin(p) * cos(t), cos(p) * cos(t), sin(t))
        val right = doubleArrayOf(cos(p), -sin(p), 0.0)
        val up = doubleArrayOf(-sin(p) * sin(t), -cos(p) * sin(t), cos(t))
        val x = DoubleArray(3) { right[it] * cos(r) + up[it] * sin(r) }
        val y = DoubleArray(3) { up[it] * cos(r) - right[it] * sin(r) }
        return FloatArray(9) { val row = it / 3; when (it % 3) { 0 -> x[row]; 1 -> y[row]; else -> -look[row] }.toFloat() }
    }

    @Test
    fun `the phone aims where its back looks, however it is held`() {
        for (roll in listOf(0.0, 90.0, -90.0, 37.0)) {
            val aim = aimOf(held(30.0, -20.0, roll))!!
            assertEquals(30f, aim.pan, 0.01f)
            assertEquals(-20f, aim.tilt, 0.01f)
            // Leaning further to the right counts up, whichever way it was held.
            assertEquals(12f, turnBetween(aim.roll, aimOf(held(30.0, -20.0, roll - 12))!!.roll), 0.01f)
        }
        assertNull(aimOf(held(0.0, -88.0, 0.0)))
    }

    @Test
    fun `the picture leans with the phone, but not because of an unsteady hand`() {
        val aim = PhoneAim(strength = 1f, leans = true)
        val here = GimbalAngles(0f, 0f)
        fun lean(degrees: Float, from: Long): Float = (0..60).map { aim.follow(GimbalAngles(0f, 0f, degrees), here, from + it * 20) }.last().roll
        lean(0f, 0)
        assertEquals(0f, lean(4f, 2_000), 0.01f)
        assertEquals(15f, lean(20f, 4_000), 0.1f)
        assertEquals("not beyond what the gimbal can do", 28f, lean(80f, 6_000), 0.1f)
        assertEquals(-15f, lean(-20f, 8_000), 0.1f)
        val upright = PhoneAim(strength = 1f)
        upright.follow(GimbalAngles(0f, 0f, 0f), here, 0)
        assertEquals(0f, (1..60).map { upright.follow(GimbalAngles(0f, 0f, 30f), here, it * 20L) }.last().roll, 0.01f)
    }

    @Test
    fun `the gimbal copies how far the phone turns, and stays when the phone is held anew`() {
        val aim = PhoneAim(strength = 0.5f)
        val here = GimbalAngles(20f, 0f)
        assertEquals(here, aim.follow(GimbalAngles(170f, 10f), here, 0))
        repeat(60) { aim.follow(GimbalAngles(turnBetween(0f, 170f + it.coerceAtMost(40)), 10f), here, 20L + it * 20) }
        assertEquals(40f, aim.follow(GimbalAngles(-150f, 10f), here, 2_000).pan, 0.1f)
        aim.letGo()
        assertEquals(40f, aim.follow(GimbalAngles(0f, 50f), GimbalAngles(40f, 0f), 3_000).pan, 0.01f)
        assertEquals(0f, aim.pace.pan, 0.01f)
    }

    @Test
    fun `a phone that goes up and back down brings the gimbal back to where it was, also when it is held flat`() {
        // Its back looks at the floor, as when somebody reads the screen, and passes straight down on the way.
        for (start in listOf(-30.0, -60.0, -85.0)) for (roll in listOf(0.0, 90.0)) {
            val phone = HeldPhone()
            val aim = PhoneAim(strength = 1f, leans = true)
            val here = GimbalAngles(0f, 0f)
            var now = 0L
            fun hold(tilt: Double): GimbalAngles = (0..50).map {
                now += 20
                aim.follow(phone.aim(held(30.0, start + tilt, roll), topX = if (roll == 90.0) 1f else 0f, topY = if (roll == 90.0) 0f else 1f), here, now)
            }.last()
            hold(0.0)
            for (tilt in 0..40) hold(tilt.toDouble())
            assertEquals("$start $roll", 40f, hold(40.0).tilt, 0.5f)
            // Down beyond where it began, further than the gimbal goes, and back again.
            for (tilt in 40 downTo -60) hold(tilt.toDouble())
            for (tilt in -60..0) hold(tilt.toDouble())
            val end = hold(0.0)
            assertEquals("$start $roll", 0f, end.tilt, 0.5f)
            assertEquals("$start $roll", 0f, end.pan, 0.5f)
            assertEquals("$start $roll", 0f, end.roll, 0.5f)
        }
    }

    @Test
    fun `further than the gimbal goes and back is still the same place`() {
        val aim = PhoneAim(strength = 1f)
        val here = GimbalAngles(0f, 0f)
        aim.follow(GimbalAngles(0f, 0f), here, 0)
        val way = (1..200).map { aim.follow(GimbalAngles(0f, if (it < 100) minOf(70f, it * 1f) else maxOf(0f, 70f - (it - 100))), here, it * 20L).tilt }
        assertEquals(45f, way.max(), 0.5f)
        assertEquals(0f, way.last(), 0.5f)
    }

    @Test
    fun `neither a shaking hand nor the news from the gimbal once a second make it jerk`() = runTest {
        val gimbal = LazyGimbal(46f, 0.2f, 10).apply { pan = 0f; tilt = 0f }
        val phone = PhoneAim(strength = 1f)
        val chaser = AngleChaser()
        val speeds = mutableListOf<Float>()
        repeat(400) { tick ->
            gimbal.step(tick)
            // Evenly by 15 degrees a second, with the shaking of a hand, eight times a second by a quarter of a degree.
            val look = GimbalAngles(tick * 0.3f + 0.25f * sin(tick * 0.02 * 8 * 2 * PI).toFloat(), 0f)
            val here = gimbal.report.value.angles!!
            if (tick % 2 == 0) chaser.speed(here, phone.follow(look, here, tick * 20L), phone.pace, tick * 20L).let { (pan, tilt) -> gimbal.move(pan, tilt); speeds += pan * 53f }
        }
        val most = speeds.drop(50).zipWithNext { a, b -> abs(b - a) }.max()
        assertTrue("jumps by $most degrees a second", most < 4f)
    }

    @Test
    fun `once the phone is still, the gimbal is too, also after a quick turn`() = runTest {
        for ((degrees, ticks) in listOf(8f to 15, 60f to 30)) {
            val gimbal = LazyGimbal(53f, 0.2f, 10).apply { pan = 0f; tilt = 0f }
            val phone = PhoneAim(strength = 1f)
            val chaser = AngleChaser()
            val height = mutableListOf<Float>()
            repeat(300) { tick ->
                gimbal.step(tick)
                val look = GimbalAngles(0f, minOf(40f, (tick - 60).coerceIn(0, ticks) * degrees / ticks))
                val here = gimbal.report.value.angles!!
                if (tick % 2 == 0) chaser.speed(here, phone.follow(look, here, tick * 20L), phone.pace, tick * 20L).let { (pan, tilt) -> gimbal.move(pan, tilt) }
                height += gimbal.tilt
            }
            val end = minOf(40f, degrees)
            val since = 60 + ticks
            val still = height.indexOfLast { abs(it - end) > 1.5f } + 1
            assertTrue("$degrees arrives ${(still - since) * 20} ms later", still - since < 25)
            assertTrue("$degrees goes to ${height.max()}", height.max() < end + 1.5f)
        }
    }
}
