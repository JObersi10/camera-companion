package app.jobersi10.cameracompanion.core

import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhotoSeriesTest {
    private val gimbal = FakeGimbal()
    private val aps35 = FieldOfView.of(35f, isFullFrame = false, isUpright = false)

    @Test
    fun `field of view matches lens tables`() {
        assertEquals(37.1f, aps35.width, 0.2f)
        assertEquals(25.1f, aps35.height, 0.2f)
        assertEquals(54.4f, FieldOfView.of(35f, isFullFrame = true, isUpright = false).width, 0.2f)
        assertEquals(aps35.width, FieldOfView.of(35f, isFullFrame = false, isUpright = true).height, 0f)
    }

    @Test
    fun `where the camera points is the middle of a panorama, and more overlap takes more photos`() {
        val few = panorama(GimbalAngles(20f, 0f), aps35, width = 90f, rows = 1, overlap = 0.2f).places.filterNotNull().map { it.pan }
        val many = panorama(GimbalAngles(20f, 0f), aps35, width = 90f, rows = 1, overlap = 0.6f).places.filterNotNull().map { it.pan }
        assertTrue(many.size > few.size)
        for (pans in listOf(few, many)) assertEquals(20f, (pans.first() + pans.last()) / 2, 0.01f)
        assertTrue(many.zipWithNext().all { (a, b) -> b - a <= aps35.width * 0.4f + 0.01f })
    }

    @Test
    fun `panorama covers its width with enough overlap and turns back every second row`() {
        val places = panorama(GimbalAngles(0f, 0f), aps35, width = 180f, rows = 2).places.map { it!! }
        val row = places.take(places.size / 2)
        assertEquals(180f, row.last().pan - row.first().pan + aps35.width, 0.1f)
        assertTrue(row.zipWithNext().all { (a, b) -> b.pan - a.pan <= aps35.width * 0.7f + 0.01f })
        assertEquals(row.map { it.pan }.reversed(), places.drop(row.size).map { it.pan })
        assertTrue(row.first().tilt > places.last().tilt)
    }

    @Test
    fun `full circle has no double photo and stays within the numbers the gimbal knows`() {
        val pans = panorama(GimbalAngles(90f, 0f), aps35, 360f, 1).places.map { it!!.pan }
        assertEquals(pans.size, pans.distinct().size)
        assertTrue(pans.all { it in -180f..180f })
        val gaps = pans.sorted().let { it + (it.first() + 360) }.zipWithNext { a, b -> b - a }
        assertTrue(gaps.all { abs(it - gaps.first()) < 0.1f })
    }

    @Test
    fun `time lapse keeps its pace however long a photo takes`() = runTest {
        val times = mutableListOf<Long>()
        val end = runner { times += currentTime; kotlinx.coroutines.delay(700); CaptureResult.Captured }.run(timeLapse(4, 2_000)) { }
        assertEquals(SeriesEnd.Done, end)
        assertEquals(listOf(0L, 2_000L, 4_000L, 6_000L), times)
        assertTrue(gimbal.places.isEmpty())
    }

    @Test
    fun `gimbal arrives before each photo and takes the short way`() = runTest {
        val seen = mutableListOf<GimbalAngles?>()
        gimbal.report.value = GimbalReport(GimbalAngles(0f, 0f))
        val plan = timeLapse(3, 10_000, GimbalAngles(170f, 0f), GimbalAngles(-170f, 10f))
        runner { seen += gimbal.report.value.angles; CaptureResult.Captured }.run(plan) { }
        assertEquals(listOf(170f, -180f, -170f), seen.map { it!!.pan })
        assertEquals(listOf(0f, 5f, 10f), seen.map { it!!.tilt })
    }

    @Test
    fun `stops when the gimbal does not move, the card is missing or the camera keeps refusing`() = runTest {
        gimbal.report.value = GimbalReport(GimbalAngles(0f, 0f))
        gimbal.isBlocked = true
        val plan = panorama(GimbalAngles(0f, 0f), aps35, 90f, 1)
        assertEquals(SeriesEnd.GimbalStuck, runner { error("No photo should be taken") }.run(plan) { })
        assertEquals(SeriesEnd.NoCard, runner { CaptureResult.NotSaved }.run(timeLapse(5, 0)) { })
        assertEquals(SeriesEnd.MovieMode, runner { CaptureResult.MovieMode }.run(timeLapse(5, 0)) { })
        var last: SeriesProgress? = null
        val answers = listOf(CaptureResult.Captured, CaptureResult.Rejected, CaptureResult.Captured) + List(9) { CaptureResult.Rejected }
        var index = 0
        assertEquals(SeriesEnd.CameraRefuses, runner { answers[index++] }.run(timeLapse(12, 0)) { last = it })
        assertEquals(SeriesProgress(taken = 2, missed = 3, total = 12), last)
    }

    private fun TestScope.runner(capture: suspend () -> CaptureResult) = SeriesRunner(gimbal, { currentTime }, capture)

    private class FakeGimbal : Gimbal {
        override val state = MutableStateFlow(GimbalState.Ready)
        override val report = MutableStateFlow(GimbalReport())
        override val found = MutableStateFlow(emptyList<GimbalDevice>())
        val places = mutableListOf<GimbalAngles>()
        var isBlocked = false
        override fun goTo(angles: GimbalAngles, seconds: Float) {
            places += angles
            if (!isBlocked) report.value = GimbalReport(angles)
        }
        override fun search() = Unit
        override fun connect(device: GimbalDevice) = Unit
        override suspend fun waitFor(device: GimbalDevice) = Unit
        override fun disconnect() = Unit
        override fun move(pan: Float, tilt: Float) = Unit
        override fun center() = Unit
        override fun setPushMode(isOn: Boolean) = Unit
        override fun calibrate() = Unit
        override fun setAsleep(isAsleep: Boolean) = Unit
    }
}
