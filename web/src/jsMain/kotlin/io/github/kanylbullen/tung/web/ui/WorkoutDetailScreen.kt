package io.github.kanylbullen.tung.web.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.github.kanylbullen.tung.core.MAX_WORKOUT_DURATION_MILLIS
import io.github.kanylbullen.tung.core.command.Command
import io.github.kanylbullen.tung.core.command.CommandResult
import io.github.kanylbullen.tung.web.WebContainer
import io.github.kanylbullen.tung.web.history.DetailExercise
import io.github.kanylbullen.tung.web.history.exerciseDisplayName
import io.github.kanylbullen.tung.web.history.workoutDetail
import io.github.kanylbullen.tung.web.routines.RoutineSave
import io.github.kanylbullen.tung.web.routines.routineSave
import kotlin.js.Date
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.Li
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.Ul

/** `#/history/<id>`: the path of a finished workout's page. */
fun workoutDetailHash(id: String): String = "#/history/$id"

/**
 * A finished workout, the phone's workout detail: the date, duration, sets
 * and volume, Health Connect's heart rate and calories when synced, each
 * exercise's logged sets with its best set and estimated 1RM, Save as
 * routine (for a routine's workout, Update and Save as new routine when it
 * differs, nothing when it matches: issue #217), Change date and time, and
 * Delete. Every change is a command.
 */
@Composable
fun WorkoutDetailScreen(container: WebContainer, id: String) {
    val strings = container.strings
    val locale = container.locale
    val version = container.store.version.collectAsState().value
    val detail = remember(version, id) { workoutDetail(container.store, id) { exerciseDisplayName(it, container.catalogueNames, strings.tag) } }
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<String?>(null) }
    var updating by remember { mutableStateOf(false) }
    var updated by remember { mutableStateOf<String?>(null) }
    val save = remember(version, detail) { detail?.let { routineSave(container.store, it) } }
    var changingTime by remember { mutableStateOf(false) }
    var timeError by remember { mutableStateOf<String?>(null) }

    Div({ classes("screen") }) {
        Div({ classes("topbar", "topbar-start") }) {
            A(href = Route.HISTORY.hash, attrs = { classes("text-button"); attr("aria-label", strings.history) }) { Text("←") }
            H1({ classes("detail-title") }) {
                if (detail?.title != null) RoutineTitle(detail.title) else Text(strings.workoutUntitled)
            }
        }
        if (detail == null) {
            P({ classes("empty") }) { Text(strings.notFound) }
            return@Div
        }
        P({ classes("detail-date") }) { Text(longDate(detail.startedAt, locale)) }
        Div({ classes("stats") }) {
            Stat(durationText(detail.durationMillis, strings), strings.duration)
            Stat(detail.sets.toString(), strings.setsLabel)
            Stat(container.volume(detail.volumeKg), strings.volumeLabel(container.unitSymbol))
        }
        val vitals = listOfNotNull(
            detail.avgHeartRate?.let { strings.heartRate(it, detail.maxHeartRate) },
            detail.activeCalories?.let { strings.calories(it) },
        )
        if (vitals.isNotEmpty()) P({ classes("hint") }) { Text(vitals.joinToString(strings.separator)) }

        detail.exercises.forEachIndexed { index, exercise ->
            key(index) { DetailExerciseBlock(container, exercise, record = false) }
        }

        saved?.let { P({ classes("hint", "accent"); attr("role", "status") }) { Text(strings.savedAsRoutine(it)) } }
        updated?.let { P({ classes("hint", "accent"); attr("role", "status") }) { Text(it) } }
        when (save) {
            RoutineSave.New -> Button({ classes("secondary", "wide"); onClick { naming = true } }) { Text(strings.saveAsRoutine) }
            is RoutineSave.Differs -> {
                Button({ classes("secondary", "wide"); onClick { updating = true } }) { Text(strings.updateRoutine(save.routineName)) }
                Button({ classes("secondary", "wide"); onClick { naming = true } }) { Text(strings.saveAsNewRoutine) }
            }
            RoutineSave.Matches, null -> Unit
        }
        Button({ classes("secondary", "wide"); onClick { changingTime = true } }) { Text(strings.changeDateTime) }
        Button({ classes("text-button", "danger-text"); onClick { deleting = true } }) { Text(strings.deleteWorkout) }
    }

    if (detail != null && deleting) {
        Dialog(strings.deleteWorkoutTitle, strings.deleteWorkoutBody, strings.delete, strings.cancel, onCancel = { deleting = false }) {
            deleting = false
            scope.launch {
                container.commands.execute(Command.DeleteWorkout(detail.id))
                go(Route.HISTORY)
            }
        }
    }
    if (detail != null && changingTime) {
        WorkoutTimeDialog(
            container,
            title = strings.changeDateTime,
            confirm = strings.save,
            initialStart = detail.startedAt,
            // At most a day, so a workout that lasted longer can still have only its date changed.
            initialDurationMillis = detail.durationMillis.coerceAtMost(MAX_WORKOUT_DURATION_MILLIS),
            now = Date.now().toLong(),
            error = timeError,
            onCancel = { changingTime = false; timeError = null },
        ) { startedAt, duration ->
            scope.launch {
                val result = container.commands.execute(Command.SetWorkoutTime(detail.id, startedAt, startedAt + (duration ?: detail.durationMillis)))
                if (result is CommandResult.Done) {
                    changingTime = false
                    timeError = null
                } else {
                    timeError = strings.timeChangeRefused((result as? CommandResult.Rejected)?.reasons.orEmpty())
                }
            }
        }
    }
    if (detail != null && naming) {
        NameDialog(if (save is RoutineSave.Differs) strings.saveAsNewRoutine else strings.saveAsRoutine, strings.routineName, detail.title ?: "", strings.save, strings.cancel, onCancel = { naming = false }) { name ->
            naming = false
            scope.launch {
                if (container.commands.execute(Command.SaveRoutine(detail.id, name)) is CommandResult.Done) saved = name
            }
        }
    }
    if (save is RoutineSave.Differs && updating) {
        Dialog(strings.updateRoutineTitle(save.routineName), strings.updateRoutineBody, strings.update, strings.cancel, onCancel = { updating = false }) {
            updating = false
            scope.launch {
                if (container.commands.execute(Command.UpdateRoutineFromWorkout(id, save.routineId)) is CommandResult.Done) {
                    updated = strings.routineUpdated(save.routineName)
                } else {
                    updated = strings.routineUpdateFailed(save.routineName)
                }
            }
        }
    }
}

/**
 * One exercise of a finished workout: its name, sets, volume and estimated
 * 1RM, the best set in large numbers, "New record" when [record], and every
 * logged set.
 */
@Composable
fun DetailExerciseBlock(container: WebContainer, exercise: DetailExercise, record: Boolean) {
    val strings = container.strings
    val locale = container.locale
    Div({ classes("detail-exercise") }) {
        Div({ classes("detail-head") }) {
            Div {
                H2 { Text(exercise.name) }
                P({ classes("details", "numbers") }) {
                    Text(strings.bestSetLine(exercise.sets.size, container.volume(exercise.volumeKg), exercise.e1rmKg?.let { container.volume(it) }, container.unitSymbol))
                }
                if (record) P({ classes("details", "accent") }) { Text(strings.newRecord) }
            }
            exercise.best?.let { best ->
                Div({ classes("best", "numbers") }) { Text(container.weight(best.weightKg) + " × " + best.reps) }
            }
        }
        Ul({ classes("detail-sets", "numbers") }) {
            exercise.sets.forEachIndexed { n, set ->
                Li {
                    Span({ classes("muted") }) { Text("${n + 1}") }
                    Span { Text(container.weight(set.weightKg) + " " + container.unitSymbol + " × " + set.reps) }
                }
            }
        }
    }
}

/** A labelled big number, as the phone's `Stat`. */
@Composable
fun Stat(value: String, label: String) {
    Div({ classes("stat") }) {
        Div({ classes("stat-value", "numbers") }) { Text(value) }
        Div({ classes("stat-label") }) { Text(label) }
    }
}

/** A dialog with one text field, for a name: Save is enabled once it is not blank. */
@Composable
fun NameDialog(title: String, label: String, initial: String, confirm: String, cancel: String, onCancel: () -> Unit, onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    Div({ classes("sheet-backdrop"); onClick { onCancel() } })
    Div({ classes("dialog"); attr("role", "dialog"); attr("aria-modal", "true"); attr("aria-label", title) }) {
        H2 { Text(title) }
        Label(attrs = { classes("field", "dialog-field") }) {
            Span { Text(label) }
            Input(InputType.Text) {
                value(name)
                attr("autofocus", "")
                attr("maxlength", "200")
                onInput { name = it.value }
            }
        }
        Div({ classes("dialog-actions") }) {
            Button({ classes("secondary"); onClick { onCancel() } }) { Text(cancel) }
            Button({
                classes("accent-button")
                if (name.isBlank()) disabled()
                onClick { onConfirm(name.trim()) }
            }) { Text(confirm) }
        }
    }
}
