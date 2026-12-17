package io.github.kanylbullen.tung.flows

import io.github.kanylbullen.tung.ui.resources.*
import android.app.AlarmManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performTextReplacement
import io.github.kanylbullen.tung.R
import io.github.kanylbullen.tung.data.RoutineRepository
import io.github.kanylbullen.tung.data.WorkoutRepository
import io.github.kanylbullen.tung.timer.RestTimerReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.onFirst
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager

private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

class LogSetFlowTest : FlowTest() {

    private val benchPress get() = str(R.string.ex_bench_press)
    private val countdown get() = hasContentDescription(str(Res.string.rest_title))
    private val alarms: ShadowAlarmManager get() = shadowOf(app.getSystemService(AlarmManager::class.java))

    /** The rest's alarms only: the ongoing notification also sets one, for when the workout would pause (issue #261). */
    private fun restAlarms() = alarms.scheduledAlarms.filter {
        shadowOf(it.operation).savedIntent.component?.className == RestTimerReceiver::class.java.name
    }

    private fun logSet(weight: String, reps: String) = str(Res.string.workout_log_set, benchPress, weight, reps)
    private fun addSet(weight: String, reps: String) = str(Res.string.workout_sticky_add_set, benchPress, weight, reps)

    /** Seconds the countdown in the top bar says are left, read from its state description ("1:28 left"). */
    private fun restSecondsLeft(): Int {
        waitFor(countdown)
        val state = compose.onNode(countdown).fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        val clock = checkNotNull(state).removeSuffix(str(Res.string.rest_remaining, "").trim()).trim()
        val (m, s) = clock.split(':').map { it.toInt() }
        return m * 60 + s
    }

    /** The one rest alarm, as AlarmManager holds it: milliseconds from now until it goes off. */
    private fun alarmInMillis(): Long {
        val scheduled = restAlarms()
        assertEquals("one rest alarm", 1, scheduled.size)
        assertEquals(
            RestTimerReceiver::class.java.name,
            shadowOf(scheduled.single().operation).savedIntent.component?.className,
        )
        return scheduled.single().triggerAtMs - System.currentTimeMillis()
    }

    private fun activeSets(where: String): Int = count(
        "SELECT COUNT(*) FROM set_entry s JOIN workout_exercise we ON s.workoutExerciseId = we.id " +
            "JOIN workout w ON we.workoutId = w.id WHERE w.endedAt IS NULL AND $where",
    )

    /**
     * Someone who benched 80 × 8 last time adds Bench press (one set, as last
     * session) and taps "Log set · 80 × 8" at the bottom: set 1 is ticked, no
     * set is added (issue #64), a 1:30 rest counts down in the top bar with an
     * alarm set for when it ends, and the button now reads "Add set · Bench
     * press · 80 × 8". Tapping it adds set 2 at 80 × 8 as the current set, and
     * the button is "Log set" again.
     */
    @Test
    fun logSetTicksTheCurrentSetAndTheButtonOffersAddSet() {
        seedFinishedWorkout(System.currentTimeMillis() - 2 * DAY, bench(), weightKg = 80.0, reps = 8)
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        waitForText(logSet("80", "8"))
        compose.onNode(countdown).assertDoesNotExist()
        screenshot("1-log-set-button")

        clickText(logSet("80", "8"))
        waitForDescription(str(Res.string.workout_mark_undone, 1))
        // Issue #216: the last set is ticked, so it asks what next; the rest keeps running behind it.
        waitForText(str(Res.string.workout_all_logged_title))
        screenshot("1b-what-next")
        dismissAllLogged()
        waitFor(countdown)
        assertTrue(restSecondsLeft() in 85..90)
        // Issue #201: during the rest the button counts it down, so a second tap cannot log again.
        waitFor(restButton())
        compose.onNode(hasText(logSet("80", "8"))).assertDoesNotExist()
        compose.onNode(hasContentDescription(str(Res.string.workout_mark_done, 2))).assertDoesNotExist()
        screenshot("2-logged-add-set")

        assertEquals(1, activeSets("s.completed = 1 AND s.weightKg = 80.0 AND s.reps = 8 AND s.position = 0"))
        assertEquals(1, activeSets("1"))
        assertTrue(alarmInMillis() in 85_000L..90_000L)

        // Its first tap ends the rest and does nothing else; then it offers Add set.
        endRestFromButton()
        waitGone(countdown)
        assertEquals(1, activeSets("1"))
        assertEquals(1, activeSets("s.completed = 1"))
        clickText(addSet("80", "8"))
        waitForDescription(str(Res.string.workout_mark_done, 2))
        waitForText(logSet("80", "8"))
        assertShown(hasContentDescription(str(Res.string.workout_mark_done, 2)))
        compose.onNode(hasText(addSet("80", "8"))).assertDoesNotExist()
        screenshot("3-added-set-is-current")
        assertEquals(1, activeSets("s.completed = 0 AND s.weightKg = 80.0 AND s.reps = 8 AND s.position = 1"))
        assertEquals(2, activeSets("1"))

        // The next tap logs the added set, and the button offers Add set again.
        clickText(logSet("80", "8"))
        waitForDescription(str(Res.string.workout_mark_undone, 2))
        dismissAllLogged()
        endRestFromButton()
        waitForText(addSet("80", "8"))
        assertEquals(2, activeSets("s.completed = 1"))
        assertEquals(2, activeSets("1"))
    }

    /** Issue #201: two quick taps on Log set log one set and add none. */
    @Test
    fun aDoubleTapLogsOneSet() {
        seedFinishedWorkout(System.currentTimeMillis() - 2 * DAY, bench(), weightKg = 80.0, reps = 8)
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        clickText(str(Res.string.workout_add_set))
        waitForDescription(str(Res.string.workout_mark_done, 2))
        waitForText(logSet("80", "8"))

        compose.onNode(hasText(logSet("80", "8"))).performClick()
        compose.onAllNodes(restButton().or(hasText(logSet("80", "8")))).onFirst().performClick()
        waitUntil { activeSets("s.completed = 1") == 1 }
        compose.waitForIdle()
        // One set, whichever the second tap met: the rest button (it ends the rest) or, before the
        // screen caught up, the stale Log set of the set just ticked, which the command does not tick twice.
        assertEquals(1, activeSets("s.completed = 1"))
        assertEquals(2, activeSets("1"))
    }

    /**
     * Someone logs a set, the rest starts, the activity is recreated and the
     * countdown is still there; tapping it shows Skip and +30 s, and Skip ends
     * the rest and cancels its alarm.
     */
    @Test
    fun skipEndsTheRest() {
        seedFinishedWorkout(System.currentTimeMillis() - 2 * DAY, bench(), weightKg = 80.0, reps = 8)
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        clickText(logSet("80", "8"))
        waitFor(countdown)

        compose.activityRule.scenario.recreate()
        waitFor(countdown)
        assertTrue(restSecondsLeft() in 80..90)

        compose.onNode(countdown).performClick()
        waitForText(str(Res.string.rest_skip))
        // +30 s first: the countdown and the alarm both move half a minute.
        clickDescription(str(Res.string.rest_add_description))
        waitUntil(5_000) { restSecondsLeft() > 90 }
        // The alarm follows the countdown once the previous rest's DataStore write is done.
        waitUntil(5_000) { runCatching { alarmInMillis() in 110_000L..120_000L }.getOrDefault(false) }
        screenshot("1-rest-controls")

        clickText(str(Res.string.rest_skip))
        waitGone(countdown)
        compose.onNode(hasText(str(Res.string.rest_skip))).assertDoesNotExist()
        waitUntil(15_000) { restAlarms().isEmpty() }
        screenshot("2-skipped")
    }

    /**
     * A routine asks for three sets of bench press. Logging three times ticks
     * the three sets and adds no fourth. With every set ticked the button
     * offers Add set rather than Finish (which stays in the top bar).
     */
    @Test
    fun aRoutineExerciseIsNotPaddedPastItsTargetSets() {
        val source = seedWorkout(System.currentTimeMillis() - 3 * DAY, bench(), listOf(80.0 to 8, 80.0 to 8, 80.0 to 8))
        runBlocking {
            val routines = RoutineRepository(db)
            checkNotNull(routines.start(checkNotNull(routines.saveFromWorkout(source, "Push day"))))
        }
        clickText(str(Res.string.home_resume_workout))
        waitForDescription(str(Res.string.workout_mark_done, 3))
        screenshot("1-routine-workout")

        for (n in 1..3) {
            clickText(logSet("80", "8"))
            waitForDescription(str(Res.string.workout_mark_undone, n))
            if (n == 3) dismissAllLogged()
            endRestFromButton()
        }
        waitForText(addSet("80", "8"))
        compose.onNode(hasText(logSet("80", "8"))).assertDoesNotExist()
        compose.onNode(hasContentDescription(str(Res.string.workout_mark_done, 4))).assertDoesNotExist()
        assertShown(hasText(str(Res.string.workout_finish)))
        screenshot("2-three-logged")

        assertEquals(3, activeSets("s.completed = 1"))
        assertEquals(3, activeSets("1"))
    }

    /**
     * Someone sets the rest for bench press to 1:00 from its menu. It is stored
     * on the exercise, it is still there after the activity is recreated, and
     * the next "Log set" starts a one-minute rest.
     */
    @Test
    fun theRestOfAnExerciseIsKeptAndUsed() {
        seedFinishedWorkout(System.currentTimeMillis() - 2 * DAY, bench(), weightKg = 80.0, reps = 8)
        startWorkoutFromHome()
        addExercise("bench", benchPress)

        clickDescription(str(Res.string.workout_exercise_menu, benchPress))
        clickText(str(Res.string.workout_rest_timer))
        waitForText(str(Res.string.rest_between_sets, benchPress))
        waitForText("1:30")
        screenshot("1-rest-sheet")
        clickDescription(str(Res.string.rest_shorter))
        waitForText("1:00")
        clickText(str(Res.string.input_done))
        waitGone(hasContentDescription(str(Res.string.rest_shorter)))

        waitUntil(5_000) { count("SELECT COUNT(*) FROM exercise WHERE id = '${bench()}' AND restSeconds = 60") == 1 }
        assertEquals(1, count("SELECT COUNT(*) FROM exercise WHERE id = '${bench()}' AND updatedAt > 0"))

        compose.activityRule.scenario.recreate()
        clickText(logSet("80", "8"))
        waitFor(countdown)
        assertTrue(restSecondsLeft() in 55..60)
        assertTrue(alarmInMillis() in 55_000L..60_000L)
        screenshot("2-one-minute-rest")

        // The sheet opens on the stored value next time.
        clickDescription(str(Res.string.workout_exercise_menu, benchPress))
        clickText(str(Res.string.workout_rest_timer))
        waitForText(str(Res.string.rest_between_sets, benchPress))
        assertShown(hasText("1:00"))
    }

    /**
     * A first set with no reps yet: "Log set" asks for the reps instead of
     * logging a set that would be thrown away, and starts no rest.
     */
    @Test
    fun logSetWithoutRepsAsksForThem() {
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        clickText(logSet("0", str(Res.string.workout_reps_empty)))
        waitForDescription(str(Res.string.input_field_reps))
        screenshot("1-reps-sheet")
        compose.onNode(countdown).assertDoesNotExist()
        assertEquals(0, activeSets("s.completed = 1"))
        assertTrue(restAlarms().isEmpty())
    }

    /**
     * The sheet of an un-ticked set has "Save" and "Log set" (issue #200):
     * "Log set" is off while the reps are 0, writes the reps and logs the set
     * with a rest; the sheet of a ticked set has only "Done".
     */
    @Test
    fun theSheetCanLogTheSet() {
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        clickText(logSet("0", str(Res.string.workout_reps_empty)))
        waitForDescription(str(Res.string.input_field_reps))
        val logButton = compose.onNode(hasText(str(Res.string.input_log_set)))
        logButton.assertIsNotEnabled()
        compose.onNode(hasText(str(Res.string.input_save))).assertIsEnabled()
        compose.onNode(hasText(str(Res.string.input_done))).assertDoesNotExist()

        compose.onNode(hasContentDescription(str(Res.string.input_field_reps))).performTextReplacement("8")
        logButton.assertIsEnabled()
        screenshot("1-save-and-log")
        logButton.performClick()
        waitGone(hasContentDescription(str(Res.string.input_field_reps)))
        waitUntil { activeSets("s.completed = 1 AND s.reps = 8") == 1 }
        assertShown(countdown)

        // A ticked set's sheet only writes: "Done", no "Log set".
        clickDescription(str(Res.string.workout_edit_reps, "8"))
        waitForDescription(str(Res.string.input_field_reps))
        compose.onNode(hasText(str(Res.string.input_done))).assertIsEnabled()
        compose.onNode(hasText(str(Res.string.input_log_set))).assertDoesNotExist()
        screenshot("2-ticked-set")
        // End the rest before the test ends: its notification would otherwise fire during a later test.
        dismissSheet(str(Res.string.input_field_reps))
        endRestFromButton()
    }

    /**
     * "Log set" from the weight sheet (issue #200): with no reps yet it writes
     * the weight and asks for the reps, logging nothing; with reps it writes
     * the weight and logs the set with a rest.
     */
    @Test
    fun theWeightSheetLogsOrAsksForReps() {
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        val weightField = hasContentDescription(str(Res.string.input_field_weight))
        val repsField = hasContentDescription(str(Res.string.input_field_reps))
        val logButton = compose.onNode(hasText(str(Res.string.input_log_set)))

        clickDescription(str(Res.string.workout_edit_weight, "0"))
        waitFor(weightField)
        compose.onNode(weightField).performTextReplacement("60")
        logButton.assertIsEnabled()
        logButton.performClick()
        // Issue #281: it turns to the reps tab of the same sheet, which writes nothing yet.
        waitFor(repsField)
        compose.onNode(weightField).assertDoesNotExist()
        assertEquals(1, activeSets("s.completed = 0 AND s.weightKg = 0.0 AND s.reps = 0"))
        compose.onNode(countdown).assertDoesNotExist()
        logButton.assertIsNotEnabled()
        screenshot("1-asks-for-reps")

        compose.onNode(repsField).performTextReplacement("5")
        compose.onNode(hasText(str(Res.string.input_save))).performClick()
        waitGone(repsField)
        waitUntil { activeSets("s.completed = 0 AND s.weightKg = 60.0 AND s.reps = 5") == 1 }

        clickDescription(str(Res.string.workout_edit_weight, "60"))
        waitFor(weightField)
        compose.onNode(weightField).performTextReplacement("62,5")
        logButton.performClick()
        waitGone(weightField)
        waitUntil { activeSets("s.completed = 1 AND s.weightKg = 62.5 AND s.reps = 5") == 1 }
        assertShown(countdown)
        screenshot("2-logged-from-weight")
        endRestFromButton()
    }

    /**
     * Issue #281: the sheet's tabs switch between weight and reps without
     * leaving it. A switch writes nothing, the other tab keeps what was typed,
     * Save writes both, and dismissing writes neither.
     */
    @Test
    fun theSheetSwitchesBetweenWeightAndReps() {
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        val weightField = hasContentDescription(str(Res.string.input_field_weight))
        val repsField = hasContentDescription(str(Res.string.input_field_reps))
        val weightTab = hasText(str(Res.string.input_weight_title)) and hasRole(Role.Tab)
        val repsTab = hasText(str(Res.string.input_reps_title)) and hasRole(Role.Tab)

        clickDescription(str(Res.string.workout_edit_weight, "0"))
        waitFor(weightField)
        compose.onNode(weightTab).assertIsSelected()
        compose.onNode(weightField).performTextReplacement("70")
        compose.onNode(repsTab).performClick()
        waitFor(repsField)
        compose.onNode(repsTab).assertIsSelected()
        compose.onNode(weightField).assertDoesNotExist()
        assertEquals(1, activeSets("s.weightKg = 0.0 AND s.reps = 0"))
        compose.onNode(repsField).performTextReplacement("6")
        screenshot("1-reps-tab")

        // Back to the weight: what was typed there is still there.
        compose.onNode(weightTab).performClick()
        waitFor(weightField)
        compose.onNode(weightField).assertTextEquals("70")
        // An invalid value cannot be left.
        compose.onNode(weightField).performTextReplacement("")
        compose.onNode(repsTab).assertIsNotEnabled()
        compose.onNode(weightField).performTextReplacement("70")

        compose.onNode(hasText(str(Res.string.input_save))).performClick()
        waitGone(weightField)
        waitUntil { activeSets("s.completed = 0 AND s.weightKg = 70.0 AND s.reps = 6") == 1 }

        // Opened from the reps, switched, changed and dismissed: nothing is written.
        clickDescription(str(Res.string.workout_edit_reps, "6"))
        waitFor(repsField)
        compose.onNode(repsTab).assertIsSelected()
        compose.onNode(repsField).performTextReplacement("9")
        compose.onNode(weightTab).performClick()
        waitFor(weightField)
        compose.onNode(weightField).performTextReplacement("90")
        dismissSheet(str(Res.string.input_field_weight))
        waitUntil { activeSets("s.weightKg = 70.0 AND s.reps = 6") == 1 }
    }

    /**
     * The set the button shows lost its reps after the screen last read it (a
     * sync's write landing before the tap; here written behind Room's back, so
     * the screen still says 80 × 8). `log_set` refuses it, and the refusal
     * changes nothing: no tick, no rest, no alarm, and the set stays current,
     * now shown without reps, so the next tap asks for them as before.
     */
    @Test
    fun aRefusedLogSetStartsNoRestAndKeepsTheCurrentSet() {
        seedFinishedWorkout(System.currentTimeMillis() - 2 * DAY, bench(), weightKg = 80.0, reps = 8)
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        waitForText(logSet("80", "8"))
        // Room's invalidation tracker looks only after a Room transaction, so the screen keeps showing 80 × 8.
        db.openHelper.writableDatabase.execSQL("UPDATE set_entry SET reps = 0 WHERE completed = 0")
        clickText(logSet("80", "8"))
        // The command's own transaction brought the change to the screen: the same set, without reps, still current.
        waitForText(logSet("80", str(Res.string.workout_reps_empty)))
        screenshot("1-refused")
        compose.onNode(countdown).assertDoesNotExist()
        assertEquals(0, activeSets("s.completed = 1"))
        assertTrue(restAlarms().isEmpty())
        compose.onNode(hasText(addSet("80", "8"))).assertDoesNotExist()
    }

    private fun seedWorkout(startedAt: Long, exerciseId: String, sets: List<Pair<Double, Int>>): String = runBlocking {
        var now = startedAt
        val repo = WorkoutRepository(db, clock = { now })
        val workoutId = repo.startOrResumeWorkout()
        val workoutExerciseId = repo.addExercise(workoutId, exerciseId, sets = 1)
        repeat(sets.size - 1) { repo.addSet(workoutExerciseId) }
        val ids = db.openHelper.readableDatabase
            .query("SELECT id FROM set_entry WHERE workoutExerciseId = ? ORDER BY position", arrayOf(workoutExerciseId))
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        ids.zip(sets).forEach { (id, set) ->
            repo.updateWeight(id, set.first)
            repo.updateReps(id, set.second)
            repo.setCompleted(id, true)
        }
        now = startedAt + 45 * 60_000L
        check(repo.finishWorkout(workoutId)) { "seeded workout was discarded" }
        workoutId
    }

    private companion object {
        const val DAY = 24 * 60 * 60_000L
    }
}
