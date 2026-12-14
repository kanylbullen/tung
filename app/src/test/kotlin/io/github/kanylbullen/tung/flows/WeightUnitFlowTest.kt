package io.github.kanylbullen.tung.flows

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.kanylbullen.tung.R
import io.github.kanylbullen.tung.core.WeightUnit
import io.github.kanylbullen.tung.core.unitToKg
import io.github.kanylbullen.tung.ui.resources.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pounds (Settings → Training): only a display choice. The sheet, the row and
 * the Log set button speak pounds, and the database keeps kilograms.
 */
class WeightUnitFlowTest : FlowTest() {

    private val benchPress get() = str(R.string.ex_bench_press)

    private fun savedWeight(): Double =
        db.openHelper.readableDatabase.query("SELECT weightKg FROM set_entry").use { c ->
            check(c.count == 1) { "expected one set, found ${c.count}" }
            c.moveToFirst()
            c.getDouble(0)
        }

    private fun storedUnit(): WeightUnit = runBlocking { app.container.weightUnitSettings.current() }

    @Test
    fun trainingChoosesPoundsAndTheSummarySaysSo() {
        openSettingsGroup(Res.string.settings_group_training)
        waitForText(str(Res.string.settings_units_lb))
        compose.onNode(hasText(str(Res.string.settings_units_lb))).performScrollTo().performClick()
        waitUntilStored(WeightUnit.LB) { app.container.weightUnitSettings.current() }
        screenshot("1-pounds")

        clickDescription(str(Res.string.action_back))
        waitForText(str(Res.string.settings_summary_training_lb, "1:30"))

        clickText(str(Res.string.settings_group_training))
        waitForText(str(Res.string.settings_units_kg))
        compose.onNode(hasText(str(Res.string.settings_units_kg))).performScrollTo().performClick()
        waitUntilStored(WeightUnit.KG) { app.container.weightUnitSettings.current() }
        assertEquals(WeightUnit.KG, storedUnit())
    }

    @Test
    fun aSetTypedInPoundsIsStoredInKilograms() {
        runBlocking { app.container.weightUnitSettings.set(WeightUnit.LB) }
        startWorkoutFromHome()
        // The first-time sheet opens in pounds too.
        addExerciseFirstTime("bench", benchPress)
        waitForDescription(str(Res.string.input_field_weight_lb))
        dismissSheet(str(Res.string.input_field_weight_lb))

        enterInSheet(
            str(Res.string.workout_edit_weight_lb, "0"),
            str(Res.string.input_field_weight_lb),
            "225",
            str(Res.string.workout_edit_weight_lb, "225"),
        )
        assertEquals(unitToKg(225.0, WeightUnit.LB), savedWeight(), 0.0)
        enterInSheet(str(Res.string.workout_edit_reps, str(Res.string.workout_reps_empty)), str(Res.string.input_field_reps), "5", str(Res.string.workout_edit_reps, "5"))

        val logSet = str(Res.string.workout_log_set, benchPress, "225", "5")
        clickText(logSet)
        waitForDescription(str(Res.string.workout_mark_undone, 1))
        screenshot("1-logged-in-pounds")

        // The sheet steps in pounds: 5 lb from 50 up, and the step says so.
        clickDescription(str(Res.string.workout_edit_weight_lb, "225"))
        waitForDescription(str(Res.string.input_field_weight_lb))
        val plus = compose.onNode(hasContentDescription(plural(Res.plurals.input_plus_weight_lb, 5, "5")))
        plus.assert(hasText(str(Res.string.input_step_weight_lb, "5")))
        plus.performClick()
        compose.onNode(hasContentDescription(str(Res.string.input_field_weight_lb))).assert(hasText("230"))
        screenshot("2-sheet-in-pounds")
        compose.onNode(sheetConfirm).performClick()
        waitForDescription(str(Res.string.workout_edit_weight_lb, "230"))
        assertEquals(unitToKg(230.0, WeightUnit.LB), savedWeight(), 0.0)

        // Back to kilograms: the same set, read in kilos.
        runBlocking { app.container.weightUnitSettings.set(WeightUnit.KG) }
        waitForDescription(str(Res.string.workout_edit_weight, "104.33"))
        screenshot("3-same-set-in-kilos")
    }

    /** Confirming the sheet unchanged keeps a kilo weight exactly, whatever its pounds read as. */
    @Test
    fun anUnchangedSheetKeepsTheKilos() {
        startWorkoutFromHome()
        addExercise("bench", benchPress)
        enterInSheet(str(Res.string.workout_edit_weight, "0"), str(Res.string.input_field_weight), "82,5", str(Res.string.workout_edit_weight, "82.5"))
        assertEquals(82.5, savedWeight(), 0.0)

        runBlocking { app.container.weightUnitSettings.set(WeightUnit.LB) }
        waitForDescription(str(Res.string.workout_edit_weight_lb, "181.88"))
        clickDescription(str(Res.string.workout_edit_weight_lb, "181.88"))
        waitForDescription(str(Res.string.input_field_weight_lb))
        compose.onNode(sheetConfirm).performClick()
        waitGone(hasContentDescription(str(Res.string.input_field_weight_lb)))
        assertEquals(82.5, savedWeight(), 0.0)
    }
}
