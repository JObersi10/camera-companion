package app.jobersi10.cameracompanion.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShortcutTest {
    private val log = mutableListOf<String>()
    private val turn = StepAction.Turn(GimbalAngles(30f, 0f), 5f)
    private val pull = StepAction.Focus(1, 2f)

    private fun TestScope.runner(problem: (StepAction) -> StepProblem? = { null }) = ShortcutRunner({ currentTime }) { action ->
        val name = action::class.simpleName
        log += "$currentTime $name"
        try {
            delay(
                when (action) {
                    is StepAction.Turn -> (action.seconds * 1000).toLong()
                    is StepAction.Focus -> (action.seconds * 1000).toLong()
                    is StepAction.Wait -> (action.seconds * 1000).toLong()
                    else -> 100
                },
            )
        } catch (cancelled: CancellationException) {
            log += "$currentTime $name stopped"
            throw cancelled
        }
        problem(action)
    }

    private fun shortcut(vararg steps: ShortcutStep, times: Int = 1) = Shortcut("1", "Test", steps.toList(), times)

    @Test
    fun `steps wait for each other, unless they belong together`() = runTest {
        val shortcut = shortcut(
            ShortcutStep(StepAction.Record(true)), ShortcutStep(turn), ShortcutStep(pull, isTogether = true, afterSeconds = 1.5f), ShortcutStep(StepAction.Record(false)),
        )
        assertEquals(listOf(listOf(0), listOf(1, 2), listOf(3)), shortcut.groups)
        assertNull(runner().run(shortcut))
        assertEquals(listOf("0 Record", "100 Turn", "1600 Focus", "5100 Record"), log)
    }

    @Test
    fun `one motor does one thing at a time, also within a group`() = runTest {
        runner().run(shortcut(ShortcutStep(turn), ShortcutStep(turn, isTogether = true), ShortcutStep(pull, isTogether = true)))
        assertEquals(listOf("0 Turn", "0 Focus", "5000 Turn"), log)
    }

    @Test
    fun `a step that fails ends everything, and is named`() = runTest {
        val shortcut = shortcut(ShortcutStep(turn), ShortcutStep(pull, isTogether = true), ShortcutStep(StepAction.Photo))
        assertEquals(StepFailure(1, StepProblem.NoFocusPoint), runner { if (it == pull) StepProblem.NoFocusPoint else null }.run(shortcut))
        assertEquals(listOf("0 Turn", "0 Focus", "2000 Turn stopped"), log)
    }

    @Test
    fun `it is repeated as often as asked, and nothing can be together with nothing`() = runTest {
        val rounds = mutableListOf<Pair<Int, List<Int>>>()
        runner().run(shortcut(ShortcutStep(StepAction.Photo, isTogether = true), ShortcutStep(StepAction.Wait(1f)), times = 2)) { round, steps -> rounds += round to steps }
        assertEquals(listOf("0 Photo", "100 Wait", "1100 Photo", "1200 Wait"), log)
        assertEquals(listOf(0 to listOf(0), 0 to listOf(1), 1 to listOf(0), 1 to listOf(1)), rounds)
        assertNull(runner().run(shortcut()))
    }

    @Test
    fun `the steps before a repeat happen again, also in one another`() = runTest {
        // Two photos, then turn. All of that three times.
        val shortcut = shortcut(
            ShortcutStep(StepAction.Photo), ShortcutStep(StepAction.Repeat(1, 2)), ShortcutStep(turn), ShortcutStep(StepAction.Repeat(3, 3), isTogether = true), ShortcutStep(StepAction.Beep, isTogether = true),
        )
        assertEquals(listOf(listOf(0), listOf(1), listOf(2), listOf(3), listOf(4)), shortcut.groups)
        assertNull(runner().run(shortcut))
        val order = log.map { it.substringAfter(' ') }
        assertEquals(List(3) { listOf("Photo", "Photo", "Turn") }.flatten() + "Beep", order)
    }

    @Test
    fun `a repeat that reaches too far back begins at the top, and one without anything before it does nothing`() = runTest {
        assertNull(runner().run(shortcut(ShortcutStep(StepAction.Repeat(4, 3)), ShortcutStep(StepAction.Photo), ShortcutStep(StepAction.Repeat(9, 2)))))
        assertEquals(2, log.size)
    }

    @Test
    fun `without an end it goes on until it is stopped`() = runTest {
        val job = launch { ShortcutRunner({ currentTime }) { log += "x"; null }.run(shortcut(ShortcutStep(StepAction.Beep), times = Shortcut.ENDLESS)) }
        delay(1_050)
        job.cancel()
        assertEquals(6, log.size)
    }
}
