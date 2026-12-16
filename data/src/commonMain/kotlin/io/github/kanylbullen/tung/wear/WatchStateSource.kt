package io.github.kanylbullen.tung.wear

import io.github.kanylbullen.tung.core.WeightUnit
import io.github.kanylbullen.tung.core.LoggedSet
import io.github.kanylbullen.tung.core.RestTimer
import io.github.kanylbullen.tung.core.SetIndex
import io.github.kanylbullen.tung.core.StickyAction
import io.github.kanylbullen.tung.core.currentSet
import io.github.kanylbullen.tung.core.stickyAction
import io.github.kanylbullen.tung.core.wear.WatchChoice
import io.github.kanylbullen.tung.core.wear.WatchExercise
import io.github.kanylbullen.tung.core.wear.WatchRoutine
import io.github.kanylbullen.tung.core.wear.WatchSet
import io.github.kanylbullen.tung.core.wear.WatchWorkoutState
import io.github.kanylbullen.tung.core.wear.toWatch
import io.github.kanylbullen.tung.data.Exercise
import io.github.kanylbullen.tung.data.ExerciseRepository
import io.github.kanylbullen.tung.data.RoutineRepository
import io.github.kanylbullen.tung.data.RoutineSummaryRow
import io.github.kanylbullen.tung.data.Workout
import io.github.kanylbullen.tung.data.WorkoutExerciseWithSets
import io.github.kanylbullen.tung.data.WorkoutRepository
import io.github.kanylbullen.tung.data.lastInputOf
import io.github.kanylbullen.tung.timer.RestTimerStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * The watch's choice of current set, kept in memory next to the database it
 * acts on: on the phone for a watch in companion mode, on the watch itself
 * when it runs standalone. The phone's own selection lives in the workout
 * screen's ViewModel and is not visible here.
 */
data class WearSelection(
    val workoutId: String? = null,
    val selectedSetId: String? = null,
    val touchedWorkoutExerciseId: String? = null,
)

class WearSelectionHolder {
    private val mutable = MutableStateFlow(WearSelection())
    val state: StateFlow<WearSelection> = mutable

    fun set(selection: WearSelection) {
        mutable.value = selection
    }

    fun clear() = set(WearSelection())
}

/**
 * The [WatchWorkoutState] of this device's database, as a Flow: the workout in
 * progress, its exercises and sets (names in this device's language, "Last
 * time" from this device's history), the stored rest timer, the routines and
 * [selection]'s current set. The phone publishes it to a watch in companion
 * mode (`app/.../wear/WearStatePublisher`); a standalone watch shows its own.
 *
 * @param restChanges emits whenever the stored rest timer may have changed
 *   (the settings DataStore's data); the timer itself is read through [restTimer].
 * @param serverUrl the server this device is signed in to, carried in the state.
 * @param exerciseName an exercise's name in this device's language (Android's
 *   resources, the iPhone's and the Apple Watch's catalogue).
 * @param exerciseRepository where [WatchWorkoutState.addable] comes from; null offers none.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class WatchStateSource(
    private val exerciseName: (Exercise) -> String,
    private val workouts: WorkoutRepository,
    private val routines: RoutineRepository,
    private val restTimer: RestTimerStore,
    private val restChanges: Flow<Any?>,
    val selection: WearSelectionHolder = WearSelectionHolder(),
    private val serverUrl: Flow<String?> = flowOf(null),
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val exerciseRepository: ExerciseRepository? = null,
    /** The unit this device shows weights in, published as [WatchWorkoutState.weightUnit]. */
    private val weightUnit: Flow<WeightUnit> = flowOf(WeightUnit.KG),
) {
    /** Last session's sets per (workout, exercise). They cannot change while that workout is in progress. */
    private val lastTimeCache = HashMap<Pair<String, String>, List<LoggedSet>>()
    private val lastTimeLock = Mutex()

    /**
     * Exercises worth adding, most recently trained first, for the workout in
     * progress only (one entry, so nothing piles up). An empty answer is not
     * kept: a freshly linked watch gets its history from the first sync, after
     * the workout may have started.
     */
    @Volatile
    private var addableCache: Pair<String, List<WatchChoice>>? = null

    fun states(): Flow<WatchWorkoutState> =
        combine(
            activeParts(),
            routines.observeRoutines(),
            selection.state,
            serverUrl,
            combine(restTimer.defaultSeconds, weightUnit, ::Pair),
        ) { parts, routineRows, sel, url, (defaultRest, unit) ->
            build(parts, routineRows, sel).copy(
                serverUrl = url,
                defaultRestSeconds = defaultRest,
                weightUnit = unit.key.takeUnless { unit == WeightUnit.KG },
            )
        }

    private fun activeParts(): Flow<ActiveParts?> =
        workouts.observeActiveWorkout().flatMapLatest { workout ->
            if (workout == null) {
                flowOf(null)
            } else {
                combine(
                    workouts.observeExercises(workout.id),
                    restChanges.map { restTimer.stored(workout.id) },
                    routineTargets(routines, workout.routineId),
                ) { exercises, rest, targets ->
                    ActiveParts(workout, exercises.sortedBy { it.workoutExercise.position }, rest, targets)
                }
            }
        }

    private suspend fun build(
        parts: ActiveParts?,
        routineRows: List<RoutineSummaryRow>,
        sel: WearSelection,
    ): WatchWorkoutState {
        val now = clock()
        val watchRoutines = routineRows.map { WatchRoutine(it.id, it.name, it.exerciseCount) }
        if (parts == null) return WatchWorkoutState(routines = watchRoutines, updatedAt = now)

        val workoutId = parts.workout.id
        val exercises = parts.exercises.map { e ->
            WatchExercise(
                workoutExerciseId = e.workoutExercise.id,
                name = exerciseName(e.exercise),
                sets = e.sortedSets.map { WatchSet(it.id, it.position, it.weightKg, it.reps, it.completed) },
                lastTime = lastTime(workoutId, e.exercise.id).map { it.toWatch() },
                targetSets = parts.targets[e.exercise.id],
                equipment = e.exercise.equipment,
            )
        }
        val mine = sel.takeIf { it.workoutId == workoutId }
        val current = currentSetId(exercises, mine)
        return WatchWorkoutState(
            workoutId = workoutId,
            startedAt = parts.workout.startedAt,
            exercises = exercises,
            currentSetId = current,
            addSetWorkoutExerciseId = if (current == null) {
                addSetWorkoutExerciseId(exercises, mine, lastTouchedByTime(parts.exercises))
            } else {
                null
            },
            rest = parts.rest?.takeIf { it.isRunningAt(now) }?.toWatch(),
            routines = watchRoutines,
            updatedAt = now,
            startedBy = parts.workout.startedBy,
            addable = addable(workoutId, parts.exercises.map { it.exercise.id }.toSet()),
            lastInputAt = lastInputOf(parts.workout, parts.exercises),
        )
    }

    /** Up to [ADDABLE_LIMIT] exercises from recent workouts that this one does not have yet. */
    private suspend fun addable(workoutId: String, inWorkout: Set<String>): List<WatchChoice> {
        val repository = exerciseRepository ?: return emptyList()
        val candidates = addableCache?.takeIf { it.first == workoutId }?.second ?: run {
            val byId = repository.observeExercises().first().associateBy { it.id }
            workouts.recentHistory(ADDABLE_HISTORY).flatMap { it.exerciseIdsInOrder }.distinct()
                .mapNotNull { id -> byId[id]?.let { WatchChoice(id, exerciseName(it)) } }
                .also { found -> addableCache = if (found.isEmpty()) null else workoutId to found }
        }
        return candidates.filter { it.exerciseId !in inWorkout }.take(ADDABLE_LIMIT)
    }

    private suspend fun lastTime(workoutId: String, exerciseId: String): List<LoggedSet> {
        val key = workoutId to exerciseId
        lastTimeLock.withLock { lastTimeCache[key] }?.let { return it }
        val sets = workouts.previousSessionSets(exerciseId, workoutId)
        // An empty answer is not kept, as with [addableCache]: a freshly linked
        // watch gets its history from a sync that may land mid-workout.
        if (sets.isNotEmpty()) lastTimeLock.withLock { lastTimeCache[key] = sets }
        return sets
    }

    private data class ActiveParts(
        val workout: Workout,
        val exercises: List<WorkoutExerciseWithSets>,
        val rest: RestTimer?,
        val targets: Map<String, Int>,
    )

    companion object {
        private const val ADDABLE_HISTORY = 30
        private const val ADDABLE_LIMIT = 8

        /**
         * The current set by the phone's rule ([currentSet]), with the watch's
         * selection and touched exercise in place of the screen's.
         */
        fun currentSetId(exercises: List<WatchExercise>, sel: WearSelection?): String? {
            val completed = exercises.map { e -> e.sets.map { it.completed } }
            val selected = sel?.selectedSetId?.let { id ->
                exercises.withIndex().firstNotNullOfOrNull { (ei, e) ->
                    e.sets.indexOfFirst { it.setId == id }.takeIf { it >= 0 }?.let { SetIndex(ei, it) }
                }
            }
            val touched = sel?.touchedWorkoutExerciseId?.let { id ->
                exercises.indexOfFirst { it.workoutExerciseId == id }.takeIf { it >= 0 }
            }
            val index = currentSet(completed, selected, touched) ?: return null
            return exercises[index.exercise].sets[index.set].setId
        }

        /**
         * With every set ticked, the exercise the log button's "Add set" adds
         * to ([stickyAction]): the watch's touched exercise, else [fallback]
         * (an index into [exercises]), else the last one. Null while a set is
         * open or with no exercises.
         */
        fun addSetWorkoutExerciseId(exercises: List<WatchExercise>, sel: WearSelection?, fallback: Int? = null): String? {
            val touched = sel?.touchedWorkoutExerciseId?.let { id ->
                exercises.indexOfFirst { it.workoutExerciseId == id }.takeIf { it >= 0 }
            } ?: fallback
            val action = stickyAction(exercises.map { e -> e.sets.map { it.completed } }, lastTouchedExercise = touched)
            return (action as? StickyAction.AddSet)?.let { exercises[it.exercise].workoutExerciseId }
        }
    }
}

/**
 * The exercise whose sets changed last (the newest `updatedAt` of its sets),
 * as an index into [exercises]: the best guess at "the exercise just logged"
 * for a reader that cannot see a screen's touched exercise (the ongoing
 * notification, a watch whose own selection is empty). Null with no sets.
 */
internal fun lastTouchedByTime(exercises: List<WorkoutExerciseWithSets>): Int? =
    exercises.withIndex()
        .mapNotNull { (i, e) -> e.sets.maxOfOrNull { it.updatedAt }?.let { i to it } }
        .maxByOrNull { it.second }
        ?.first

/** Each exercise's target sets in [routineId] (the largest, should it be listed twice); none without a routine. */
internal fun routineTargets(routines: RoutineRepository, routineId: String?): Flow<Map<String, Int>> =
    if (routineId == null) {
        flowOf(emptyMap())
    } else {
        routines.observeRoutineExercises(routineId).map { rows ->
            rows.groupBy { it.routineExercise.exerciseId }.mapValues { (_, same) -> same.maxOf { it.routineExercise.targetSets } }
        }
    }
