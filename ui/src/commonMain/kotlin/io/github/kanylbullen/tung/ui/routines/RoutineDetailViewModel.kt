package io.github.kanylbullen.tung.ui.routines

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kanylbullen.tung.core.command.Command
import io.github.kanylbullen.tung.core.command.CommandHandler
import io.github.kanylbullen.tung.core.command.CommandIds
import io.github.kanylbullen.tung.core.command.id
import io.github.kanylbullen.tung.data.RoutineRepository
import io.github.kanylbullen.tung.data.WorkoutRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import io.github.kanylbullen.tung.core.muscles.MuscleBreakdown
import io.github.kanylbullen.tung.data.CatalogueMuscles
import io.github.kanylbullen.tung.data.routineMuscles
import kotlinx.coroutines.flow.flow

data class RoutineExerciseUi(
    val id: String,
    /** Fallback name; shown through `exerciseDisplayName(nameKey, name)`. */
    val name: String,
    val nameKey: String?,
    val targetSets: Int,
    val targetReps: Int?,
)

data class RoutineDetailUiState(
    val loading: Boolean = true,
    val missing: Boolean = false,
    val name: String = "",
    /** When it was last started, for "Last: 6 days ago"; null when never. */
    val lastUsedAt: Long? = null,
    val exercises: List<RoutineExerciseUi> = emptyList(),
    /** No workout is in progress (issue #81); Start also needs an exercise. */
    val canStart: Boolean = false,
    /** The muscles the routine works, by its exercises' target sets; null until read, empty for custom exercises only. */
    val muscles: MuscleBreakdown? = null,
)

class RoutineDetailViewModel(
    private val routineId: String,
    repo: RoutineRepository,
    workouts: WorkoutRepository,
    private val commands: CommandHandler,
    catalogueMuscles: CatalogueMuscles,
) : ViewModel() {

    val state: StateFlow<RoutineDetailUiState> = combine(
        repo.observeRoutine(routineId),
        repo.observeRoutineExercises(routineId),
        workouts.observeActiveWorkout(),
        flow { emit(catalogueMuscles.index()) },
    ) { routine, exercises, active, index ->
        if (routine == null) {
            RoutineDetailUiState(loading = false, missing = true)
        } else {
            RoutineDetailUiState(
                loading = false,
                name = routine.name,
                lastUsedAt = routine.lastUsedAt,
                canStart = active == null,
                muscles = routineMuscles(exercises.map { it.exercise.id to it.routineExercise.targetSets }, index),
                exercises = exercises.map { e ->
                    RoutineExerciseUi(
                        id = e.routineExercise.id,
                        name = e.exercise.name,
                        nameKey = e.exercise.nameKey,
                        targetSets = e.routineExercise.targetSets,
                        targetReps = e.routineExercise.targetReps,
                    )
                },
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RoutineDetailUiState())

    fun rename(name: String) {
        viewModelScope.launch { commands.execute(Command.RenameRoutine(routineId, name)) }
    }

    /** Starts a workout from this routine, as the row's Start does, and hands back its id (issue #81). */
    fun start(onReady: (String) -> Unit) {
        viewModelScope.launch { commands.execute(Command.StartRoutine(routineId)).id(CommandIds.WORKOUT_ID)?.let(onReady) }
    }

    fun delete(onDeleted: () -> Unit) {
        viewModelScope.launch {
            commands.execute(Command.DeleteRoutine(routineId))
            onDeleted()
        }
    }

    fun move(routineExerciseId: String, delta: Int) {
        viewModelScope.launch { commands.execute(Command.MoveRoutineExercise(routineExerciseId, delta)) }
    }

    fun changeSets(routineExerciseId: String, delta: Int) {
        viewModelScope.launch { commands.execute(Command.AdjustTargetSets(routineExerciseId, delta)) }
    }

    /** [reps] 1..999, or null to clear the target. */
    fun setTargetReps(routineExerciseId: String, reps: Int?) {
        viewModelScope.launch { commands.execute(Command.SetTargetReps(routineExerciseId, reps)) }
    }

    fun remove(routineExerciseId: String) {
        viewModelScope.launch { commands.execute(Command.RemoveRoutineExercise(routineExerciseId)) }
    }
}
