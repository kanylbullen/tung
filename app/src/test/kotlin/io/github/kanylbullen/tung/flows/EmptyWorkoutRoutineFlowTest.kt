package io.github.kanylbullen.tung.flows

import io.github.kanylbullen.tung.ui.resources.*
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.kanylbullen.tung.R
import io.github.kanylbullen.tung.data.RoutineRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A workout almost always starts from a routine, so with routines Home's way
 * to an empty one is the quiet "Start an empty workout" under them, and the
 * empty workout still offers the routines: one replaces it, so there is never
 * a second workout in progress.
 */
class EmptyWorkoutRoutineFlowTest : FlowTest() {

    @Test
    fun anEmptyWorkoutCanStillBecomeARoutine() {
        val source = seedFinishedWorkout(System.currentTimeMillis() - 3 * DAY, bench(), 60.0, 8)
        val routineId = checkNotNull(runBlocking { RoutineRepository(db).saveFromWorkout(source, "Push day") })

        waitForText("Push day")
        // With a routine, the big button is gone and the empty start sits under the routines.
        compose.onNode(hasText(str(Res.string.home_start_workout))).assertDoesNotExist()
        startWorkoutFromHome()
        screenshot("1-empty-workout")

        val start = hasContentDescription(str(Res.string.routine_start_description, "Push day"))
        waitForText(str(Res.string.workout_empty_routines))
        compose.onNode(start).performScrollTo().performClick()
        waitForText(str(R.string.ex_bench_press))
        screenshot("2-routine-workout")

        assertEquals(1, count("SELECT COUNT(*) FROM workout WHERE endedAt IS NULL"))
        assertEquals(1, count("SELECT COUNT(*) FROM workout WHERE endedAt IS NULL AND routineId = '$routineId'"))
        // Back goes to Home, not to the empty workout that is gone.
        clickDescription(str(Res.string.action_back))
        waitForText(str(Res.string.home_resume_workout))
    }

    private companion object {
        const val DAY = 24 * 60 * 60_000L
    }
}
