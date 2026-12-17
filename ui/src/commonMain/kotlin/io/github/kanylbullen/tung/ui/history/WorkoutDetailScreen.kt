package io.github.kanylbullen.tung.ui.history

import io.github.kanylbullen.tung.ui.common.byUnit
import org.jetbrains.compose.resources.stringResource
import io.github.kanylbullen.tung.ui.resources.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kanylbullen.tung.ui.common.exerciseDisplayName
import io.github.kanylbullen.tung.ui.common.Stat
import io.github.kanylbullen.tung.core.MAX_WORKOUT_DURATION_MILLIS
import io.github.kanylbullen.tung.ui.common.StatRow
import io.github.kanylbullen.tung.ui.common.WorkoutTimeDialog
import io.github.kanylbullen.tung.ui.common.rememberNow
import io.github.kanylbullen.tung.ui.common.durationText
import io.github.kanylbullen.tung.ui.common.localDate
import io.github.kanylbullen.tung.ui.common.localVolume
import io.github.kanylbullen.tung.ui.common.localWeight
import io.github.kanylbullen.tung.ui.routines.RoutineNameDialog
import io.github.kanylbullen.tung.ui.routines.RoutineSaveChoice
import io.github.kanylbullen.tung.ui.routines.UpdateRoutineDialog
import io.github.kanylbullen.tung.ui.routines.defaultRoutineName
import io.github.kanylbullen.tung.ui.theme.Tung
import io.github.kanylbullen.tung.ui.theme.TungCorner

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutDetailScreen(
    vm: WorkoutDetailViewModel,
    onBack: () -> Unit,
    onRoutineSaved: (name: String) -> Unit,
    onRoutineUpdated: (name: String, updated: Boolean) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    var savingRoutine by rememberSaveable { mutableStateOf(false) }
    var updatingRoutine by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var changingTime by rememberSaveable { mutableStateOf(false) }
    var timeProblem by remember { mutableStateOf<TimeChangeProblem?>(null) }

    Scaffold(
        containerColor = Tung.colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Tung.colors.background,
                    scrolledContainerColor = Tung.colors.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.action_back))
                    }
                },
                title = { state.report?.let { Text(localDate(it.workout.startedAt)) } },
                actions = {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(Res.string.action_more))
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = Tung.colors.raised,
                            shape = TungCorner,
                        ) {
                            when (val choice = state.routineSave) {
                                RoutineSaveChoice.New -> DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.routine_save_as)) },
                                    onClick = { menuOpen = false; savingRoutine = true },
                                )
                                is RoutineSaveChoice.Differs -> {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.routine_update, choice.routineName)) },
                                        onClick = { menuOpen = false; updatingRoutine = true },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(Res.string.routine_save_as_new)) },
                                        onClick = { menuOpen = false; savingRoutine = true },
                                    )
                                }
                                RoutineSaveChoice.Loading, is RoutineSaveChoice.Matches -> Unit
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.detail_change_time)) },
                                onClick = { menuOpen = false; changingTime = true },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.detail_delete)) },
                                onClick = { menuOpen = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        val report = state.report
        val health = report?.workout?.let { healthLine(it.avgHeartRate, it.maxHeartRate, it.activeCalories) }
        LazyColumn(contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            if (report != null && !deleting) {
                item(key = "stats") {
                    StatRow {
                        Stat(durationText(report.durationMillis), stringResource(Res.string.stat_duration), Modifier.weight(1f))
                        Stat(localVolume(report.totalVolumeKg), stringResource(byUnit(Res.string.stat_volume, Res.string.stat_volume_lb)), Modifier.weight(1f))
                    }
                }
                health?.let { line ->
                    item(key = "health") {
                        Text(
                            line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Tung.colors.muted,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                }
                report.exercises.forEach { exercise ->
                    item(key = "we-${exercise.workoutExerciseId}") {
                        Text(
                            exerciseDisplayName(exercise.nameKey, exercise.name),
                            style = MaterialTheme.typography.titleLarge,
                            color = Tung.colors.text,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp),
                        )
                    }
                    itemsIndexed(exercise.sets, key = { i, _ -> "s-${exercise.workoutExerciseId}-$i" }) { i, set ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
                            Text(
                                (i + 1).toString(),
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                color = Tung.colors.muted,
                                modifier = Modifier.width(32.dp),
                            )
                            Text(
                                stringResource(byUnit(Res.string.detail_set_line, Res.string.detail_set_line_lb), localWeight(set.weightKg), set.reps),
                                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                color = Tung.colors.text,
                            )
                        }
                    }
                }
            }
        }
    }

    val report = state.report
    if (savingRoutine && report != null) {
        RoutineNameDialog(
            title = stringResource(if (state.routineSave is RoutineSaveChoice.Differs) Res.string.routine_save_as_new else Res.string.routine_save_as),
            initialName = defaultRoutineName(report),
            confirmLabel = stringResource(Res.string.routine_save),
            onDismiss = { savingRoutine = false },
            onConfirm = { name ->
                savingRoutine = false
                vm.saveAsRoutine(name) { saved ->
                    if (saved) onRoutineSaved(name)
                }
            },
        )
    }
    val differs = state.routineSave as? RoutineSaveChoice.Differs
    if (updatingRoutine && differs != null) {
        UpdateRoutineDialog(
            routineName = differs.routineName,
            onDismiss = { updatingRoutine = false },
            onConfirm = {
                updatingRoutine = false
                vm.updateRoutine(differs.routineId) { updated -> onRoutineUpdated(differs.routineName, updated) }
            },
        )
    }

    if (changingTime && report != null) {
        val workout = report.workout
        WorkoutTimeDialog(
            title = stringResource(Res.string.detail_change_time),
            confirmLabel = stringResource(Res.string.detail_change_time_confirm),
            initialStart = workout.startedAt,
            // At most a day, so a workout that lasted longer can still have only its date changed.
            initialDurationMillis = report.durationMillis.coerceAtMost(MAX_WORKOUT_DURATION_MILLIS),
            now = rememberNow(),
            error = timeProblem?.let {
                stringResource(
                    when (it) {
                        TimeChangeProblem.FUTURE -> Res.string.time_error_future
                        TimeChangeProblem.TOO_LONG -> Res.string.time_error_too_long
                        TimeChangeProblem.OTHER -> Res.string.time_error_other
                    }
                )
            },
            onDismiss = { changingTime = false; timeProblem = null },
            onConfirm = { startedAt, duration ->
                vm.setTime(startedAt, duration ?: report.durationMillis) { problem ->
                    timeProblem = problem
                    if (problem == null) changingTime = false
                }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Tung.colors.raised,
            tonalElevation = 0.dp,
            title = { Text(stringResource(Res.string.detail_delete_title)) },
            text = { Text(stringResource(Res.string.detail_delete_body), color = Tung.colors.muted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    deleting = true
                    vm.delete(onBack)
                }) {
                    Text(stringResource(Res.string.detail_delete_confirm), color = Tung.colors.accentText)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(Res.string.action_cancel), color = Tung.colors.text)
                }
            },
        )
    }
}

/** "Heart rate 128 avg · 171 max · 342 kcal" from Health Connect's values on the workout; null when it has none. */
@Composable
private fun healthLine(avgHeartRate: Int?, maxHeartRate: Int?, activeCalories: Int?): String? {
    val heartRate = when {
        avgHeartRate != null && maxHeartRate != null -> stringResource(Res.string.detail_heart_rate, avgHeartRate, maxHeartRate)
        else -> (avgHeartRate ?: maxHeartRate)?.let { stringResource(Res.string.detail_heart_rate_one, it) }
    }
    val calories = activeCalories?.let { stringResource(Res.string.detail_calories, it) }
    return listOfNotNull(heartRate, calories).takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
