package io.github.kanylbullen.tung.ui.workout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.kanylbullen.tung.core.Equipment
import io.github.kanylbullen.tung.core.DEFAULT_REST_SECONDS
import io.github.kanylbullen.tung.core.LoggedSet
import io.github.kanylbullen.tung.core.RestTimer
import io.github.kanylbullen.tung.core.command.Command
import io.github.kanylbullen.tung.core.command.CommandHandler
import io.github.kanylbullen.tung.core.command.CommandIds
import io.github.kanylbullen.tung.core.command.CommandResult
import io.github.kanylbullen.tung.core.command.id
import io.github.kanylbullen.tung.core.nextCurrentAfterLogging
import io.github.kanylbullen.tung.core.restSecondsFor
import io.github.kanylbullen.tung.data.lastInputOf
import io.github.kanylbullen.tung.data.PastWorkoutSettings
import io.github.kanylbullen.tung.data.RoutineSummaryRow
import io.github.kanylbullen.tung.data.WorkoutExerciseWithSets
import io.github.kanylbullen.tung.data.WorkoutRepository
import io.github.kanylbullen.tung.data.systemMillis
import io.github.kanylbullen.tung.timer.RestTimerStore
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveWorkoutViewModel(
    private val workoutId: String,
    /** Reads only: the workout and its sets as Flows, and last session's sets. */
    private val repo: WorkoutRepository,
    /** Every change to the workout goes through a command. */
    private val commands: CommandHandler,
    private val restTimer: RestTimerStore,
    private val savedState: SavedStateHandle,
    private val clock: () -> Long = ::systemMillis,
    /** The workouts this device started from "Log past workout"; null where there is no such store. */
    private val pastWorkouts: PastWorkoutSettings? = null,
    /** The routines, most recently used first, offered while the workout is empty. */
    routines: Flow<List<RoutineSummaryRow>> = flowOf(emptyList()),
) : ViewModel() {

    /**
     * What an empty workout offers instead of adding exercises one by one: the
     * few most recently used routines that have an exercise. A tap is
     * [switchToRoutine].
     */
    val routineChoices: StateFlow<List<RoutineSummaryRow>> = routines
        .map { rows -> rows.filter { it.exerciseCount > 0 }.take(ROUTINE_CHOICES) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Whether this workout was started from "Log past workout" on this
     * device: past from its start, whatever its age (no rest timer, its date
     * instead of a clock, a duration on finish).
     */
    val loggedAfterTheFact: StateFlow<Boolean> = (pastWorkouts?.ids?.map { workoutId in it } ?: flowOf(false))
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        // Forgotten once the workout is over or gone, here or through a sync.
        if (pastWorkouts != null) {
            viewModelScope.launch {
                repo.observeWorkout(workoutId).collect { if (it == null || it.endedAt != null) pastWorkouts.forget(workoutId) }
            }
        }
    }

    /**
     * Last session's sets per exercise. History cannot change while a workout
     * is in progress, so each exercise is looked up once.
     */
    private val previousByExercise = mutableMapOf<String, List<LoggedSet>>()
    private val finishing = MutableStateFlow(false)

    /**
     * The rest countdown. Kept in [savedState] (process death with the screen
     * restored) and, through [restTimer], in DataStore and an alarm (process
     * death without it, and the alert in the background). Only timestamps are
     * stored; what is left is computed from the clock.
     */
    private val rest = MutableStateFlow(restoredRest()?.takeIf { it.isRunningAt(clock()) })
    private val lastTouched = MutableStateFlow(savedState.get<String>(KEY_TOUCHED))

    /** When this screen last wrote the rest to the store; see the collector of [RestTimerStore.observe]. */
    private val ownRestWrites = ArrayDeque<RestTimer?>()

    /** The set the user made current by tapping a header or a set number; kept like [lastTouched]. */
    private val selected = MutableStateFlow(savedState.get<String>(KEY_SELECTED))
    private val scroll = MutableStateFlow<ScrollRequest?>(null)
    private var scrollSeq = 0L
    private val firstTime = MutableStateFlow<FirstTimeRequest?>(null)
    private var firstTimeSeq = 0L

    /** The weight the first-time weight sheet wrote; the reps sheet's Done waits for it before copying the set. */
    private var firstTimeWeight: Job? = null
    private val defaultRest = restTimer.defaultSeconds
        .stateIn(viewModelScope, SharingStarted.Eagerly, DEFAULT_REST_SECONDS)

    /** Workout exercises seen so far; one that appears later was just added, and becomes the touched one. */
    private var knownExercises: Set<String>? = null

    private val exercisesWithPrevious: Flow<Pair<List<WorkoutExerciseWithSets>, Map<String, List<LoggedSet>>>> =
        repo.observeExercises(workoutId).onEach(::noteAddedExercise).mapLatest { list ->
            list.map { it.exercise.id }.distinct()
                .filterNot { it in previousByExercise }
                .forEach { id -> previousByExercise[id] = repo.previousSessionSets(id, workoutId) }
            list to previousByExercise.toMap()
        }

    private val workoutState: Flow<ActiveWorkoutUiState> = combine(
        repo.observeWorkout(workoutId),
        exercisesWithPrevious,
        finishing,
        defaultRest,
    ) { workout, (exercises, previous), isFinishing, defaultSeconds ->
        when {
            workout == null && isFinishing -> ActiveWorkoutUiState(loading = true)
            workout == null -> ActiveWorkoutUiState(loading = false, missing = true)
            else -> ActiveWorkoutUiState(
                loading = false,
                startedAt = workout.startedAt,
                lastInputAt = lastInputOf(workout, exercises),
                exercises = exercises.map { e ->
                    val last = previous[e.exercise.id].orEmpty()
                    ActiveExerciseUi(
                        workoutExerciseId = e.workoutExercise.id,
                        exerciseId = e.exercise.id,
                        name = e.exercise.name,
                        nameKey = e.exercise.nameKey,
                        sets = e.sortedSets.mapIndexed { index, s ->
                            ActiveSetUi(
                                id = s.id,
                                number = index + 1,
                                weightKg = s.weightKg,
                                reps = s.reps,
                                completed = s.completed,
                                previous = last.getOrNull(index),
                            )
                        },
                        restSeconds = restSecondsFor(e.exercise.restSeconds, defaultSeconds),
                        equipment = Equipment.fromKey(e.exercise.equipment),
                    )
                },
            )
        }
    }

    val state: StateFlow<ActiveWorkoutUiState> = combine(
        workoutState,
        rest,
        lastTouched,
        selected,
        combine(scroll, firstTime, ::Pair),
    ) { s, timer, touched, selection, (scrollRequest, firstTimeRequest) ->
        s.copy(
            rest = timer,
            lastTouchedExerciseId = touched,
            selectedSetId = selection,
            scrollRequest = scrollRequest,
            firstTimeRequest = firstTimeRequest,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ActiveWorkoutUiState())

    private val eventChannel = Channel<ActiveWorkoutEvent>(Channel.BUFFERED)
    val events: Flow<ActiveWorkoutEvent> = eventChannel.receiveAsFlow()

    init {
        viewModelScope.launch {
            // Every change after the first value goes to DataStore and the alarm, in order.
            rest.drop(1).collect {
                ownRestWrites.addLast(it)
                if (ownRestWrites.size > OWN_REST_WRITES_KEPT) ownRestWrites.removeFirst()
                restTimer.set(workoutId, it)
            }
        }
        viewModelScope.launch {
            // A rest changed elsewhere (a standalone watch's skip, +30 s or new rest, issue #215) reaches
            // the store, and so this screen. This screen's own writes echo back through the same store,
            // possibly after a newer value was set here, so a value this screen wrote is never taken over.
            restTimer.observe(workoutId).drop(1).collect { stored ->
                if (stored in ownRestWrites) return@collect
                val running = stored?.takeIf { it.isRunningAt(clock()) }
                if (running != rest.value) setRest(running)
            }
        }
        viewModelScope.launch {
            // No saved state (the app was started anew): fall back to what DataStore kept.
            if (rest.value == null) {
                restTimer.stored(workoutId)?.takeIf { it.isRunningAt(clock()) }?.let(::setRest)
            }
        }
        viewModelScope.launch {
            // Asked once, the first time a workout is on screen: both the ongoing notification
            // ("Workout in progress") and the rest timer's "Rest over" need it.
            if (restTimer.firstTimeAskingForNotifications()) eventChannel.send(ActiveWorkoutEvent.AskForNotifications)
        }
        viewModelScope.launch {
            // Finished on another device (a standalone watch, the web) and brought here by a sync
            // (issue #249): the screen leaves for the summary, as after Finish here, instead of showing
            // a workout that is over as if it ran. Gone once it was here (finished there with no logged
            // set, or discarded) leaves as an unsaved finish does. A workout never found keeps the
            // "no longer exists" text. Finish and Discard here set [finishing] first.
            val over = repo.observeWorkout(workoutId).dropWhile { it == null }.first { it == null || it.endedAt != null }
            if (finishing.value) return@launch
            finishing.value = true
            setRest(null)
            restTimer.set(workoutId, null)
            eventChannel.send(ActiveWorkoutEvent.Finished(workoutId, saved = over != null))
        }
    }

    /** True once ever, the first time a rest starts while exact alarms are not allowed (the screen checks that). */
    suspend fun firstTimeAskingForExactAlarms(): Boolean = restTimer.firstTimeAskingForExactAlarms()

    fun addSet(workoutExerciseId: String) {
        touch(workoutExerciseId)
        launch {
            commands.execute(Command.AddSet(workoutExerciseId)).id(CommandIds.SET_ID)
                ?.let { requestScroll(ScrollRequest(setId = it, mode = ScrollMode.IntoView, seq = 0)) }
        }
    }

    /**
     * The sticky button's "Add set", once every set is ticked: a copy of the
     * exercise's last set ([Command.AddSet], as + Set), which becomes the
     * current set (the exercise is the touched one, and the selection is
     * cleared) and is scrolled into view, so the next tap is Log set again.
     */
    fun addSetFromButton(workoutExerciseId: String) {
        select(workoutExerciseId, null)
        launch {
            commands.execute(Command.AddSet(workoutExerciseId)).id(CommandIds.SET_ID)
                ?.let { requestScroll(ScrollRequest(setId = it, mode = ScrollMode.IntoView, seq = 0)) }
        }
    }

    /** A tap on an exercise's header: its first un-ticked set becomes the current set. */
    fun selectExercise(workoutExerciseId: String) {
        val exercise = state.value.exercises.firstOrNull { it.workoutExerciseId == workoutExerciseId } ?: return
        val set = exercise.sets.firstOrNull { !it.completed } ?: return
        select(workoutExerciseId, set.id)
    }

    /** A tap on the number of an un-ticked set: that set becomes the current set. */
    fun selectSet(workoutExerciseId: String, setId: String) {
        val set = state.value.findSet(setId) ?: return
        if (set.completed) return
        select(workoutExerciseId, setId)
    }

    /** The screen has carried out [request]. */
    fun onScrollHandled(request: ScrollRequest) {
        scroll.compareAndSet(request, null)
    }

    /** The screen has opened the weight sheet for [request]. */
    fun onFirstTimeHandled(request: FirstTimeRequest) {
        firstTime.compareAndSet(request, null)
    }

    /** The first-time weight sheet's Done: the weight goes to the exercise's only set, and the reps sheet opens next. */
    fun setFirstTimeWeight(workoutExerciseId: String, setId: String, weightKg: Double) {
        touch(workoutExerciseId)
        firstTimeWeight = viewModelScope.launch { commands.execute(Command.SetWeight(setId, weightKg)) }
    }

    /**
     * The first-time reps sheet's Done: [reps] to set 1, then sets added so
     * the exercise has [sets] in all, each a copy of set 1 (one `AddSet` with
     * a count). Set 1 stays the current set: the exercise is the touched one
     * and nothing in it is ticked.
     */
    fun finishFirstTime(workoutExerciseId: String, setId: String, reps: Int, sets: Int) {
        touch(workoutExerciseId)
        val weight = firstTimeWeight
        firstTimeWeight = null
        viewModelScope.launch {
            weight?.join()
            commands.execute(Command.SetReps(setId, reps))
            if (sets > 1) commands.execute(Command.AddSet(workoutExerciseId, count = sets - 1))
        }
    }

    /**
     * The input sheet's Save or Done (#281): the weight and the reps it showed,
     * null for one it did not, in one coroutine so the two land in order. With
     * [applyToOpenSets] every un-ticked set of the exercise gets them too.
     */
    fun setValues(workoutExerciseId: String, setId: String, weightKg: Double?, reps: Int?, applyToOpenSets: Boolean) {
        touch(workoutExerciseId)
        launch {
            weightKg?.let { commands.execute(Command.SetWeight(setId, it, applyToOpenSets = applyToOpenSets)) }
            reps?.let { commands.execute(Command.SetReps(setId, it, applyToOpenSets = applyToOpenSets)) }
        }
    }

    /** The tick on the row. Ticking (not un-ticking) starts the rest timer too. */
    fun setCompleted(exercise: ActiveExerciseUi, setId: String, completed: Boolean) {
        if (completed) {
            advanceAfterLogging(state.value, setId)
        } else {
            touch(exercise.workoutExerciseId)
        }
        launch { commands.execute(Command.TickSet(setId, completed)) }
        if (completed) restAfterLogging(exercise)
    }

    /**
     * "Log set": ticks [set] ([Command.LogSet], on the set this screen shows
     * as current; it adds no set, issue #64) and, once the command is done,
     * moves the current set on and starts the rest timer ([log]). With that
     * the last open set, the button turns into Add set ([addSetFromButton]).
     */
    fun logSet(exercise: ActiveExerciseUi, set: ActiveSetUi) {
        val before = state.value
        launch { log(before, exercise, set) }
    }

    /**
     * A voice intent's values ([VoiceAction.Apply]): `SetWeight` and `SetReps`
     * on the set, then, when it asks for it, the same as [logSet]. One
     * coroutine, so the set is logged with the values just written; on
     * [viewModelScope], so it completes even if the screen leaves meanwhile.
     * False only when logging was asked for and the command refused it
     * ([log]), so the echo never says "logged" of a set that is not.
     */
    fun applyVoice(action: VoiceAction.Apply): Deferred<Boolean> {
        val before = state.value
        touch(action.exercise.workoutExerciseId)
        return viewModelScope.async {
            action.weightKg?.let { commands.execute(Command.SetWeight(action.set.id, it)) }
            action.reps?.let { commands.execute(Command.SetReps(action.set.id, it)) }
            action.after != AfterVoice.LOG || log(before, action.exercise, action.set)
        }
    }

    /**
     * The sheet's "Log set" (issue #200): writes [weightKg] or [reps] to [set]
     * (and to the exercise's other un-ticked sets with [applyToOpenSets]),
     * then logs [set] as [logSet] does. One coroutine, so the set is logged
     * with the value just written.
     */
    fun saveAndLog(
        exercise: ActiveExerciseUi,
        set: ActiveSetUi,
        weightKg: Double? = null,
        reps: Int? = null,
        applyToOpenSets: Boolean = false,
    ) {
        val before = state.value
        touch(exercise.workoutExerciseId)
        launch {
            weightKg?.let { commands.execute(Command.SetWeight(set.id, it, applyToOpenSets = applyToOpenSets)) }
            reps?.let { commands.execute(Command.SetReps(set.id, it, applyToOpenSets = applyToOpenSets)) }
            log(before, exercise, set)
        }
    }

    /** Voice's "next": [setId] becomes the current set, as a tap on its number would make it, and is scrolled into view. */
    fun selectFromVoice(workoutExerciseId: String, setId: String) {
        selectSet(workoutExerciseId, setId)
        requestScroll(ScrollRequest(setId = setId, mode = ScrollMode.IntoView, seq = 0))
    }

    /** Voice's "rest": [exercise]'s rest timer, as after a tick. */
    fun startRestFor(exercise: ActiveExerciseUi) = startRest(exercise)

    /**
     * `log_set` on [set]; only when it is done ([CommandResult.Done]) does
     * the current set move on ([advanceAfterLogging]) and [exercise]'s rest
     * start. The command refuses a set with 0 reps, or one that is gone. The
     * screen's own guard asks for the reps before it gets here, so a refusal
     * means the set changed under the screen (a sync's write, say): the
     * current set stays where it is, the state follows the database, and the
     * next tap asks for the reps as before. Returns whether the set was logged.
     */
    private suspend fun log(before: ActiveWorkoutUiState, exercise: ActiveExerciseUi, set: ActiveSetUi): Boolean {
        if (commands.execute(Command.LogSet(workoutId, set.id)) !is CommandResult.Done) return false
        advanceAfterLogging(before, set.id, scrollAlways = true)
        restAfterLogging(exercise)
        return true
    }

    fun skipRest() = setRest(rest.value?.skip())

    fun addRest() {
        rest.value?.let { setRest(it.plus(clock())) }
    }

    /** The countdown on screen reached zero: alert (unless the alarm already did) and clear it. */
    fun onRestOver(timer: RestTimer) {
        if (rest.value != timer) return
        restTimer.restOver(workoutId, timer.endsAtMillis)
        setRest(null)
    }

    /** The rest timer of an exercise, in seconds; 0 turns it off. */
    fun setRestSeconds(exerciseId: String, seconds: Int) = launch { commands.execute(Command.SetRest(exerciseId, seconds)) }

    fun deleteSet(setId: String) = launch { commands.execute(Command.RemoveSet(setId)) }

    fun removeExercise(workoutExerciseId: String) = launch { commands.execute(Command.RemoveExercise(workoutExerciseId)) }

    /** Finishes the workout, at [endedAt] for one logged after the fact, else now. */
    fun finish(endedAt: Long? = null) = launch {
        // Once one way out has begun (finish, discard, a switch to a routine), the others do nothing.
        if (finishing.value) return@launch
        finishing.value = true
        setRest(null)
        // Directly as well: the screen leaves right after, and the collector goes with it.
        restTimer.set(workoutId, null)
        // FinishWorkout returns the workout's id only when it was kept.
        val saved = commands.execute(Command.FinishWorkout(workoutId, endedAt)).id(CommandIds.WORKOUT_ID) != null
        pastWorkouts?.forget(workoutId)
        eventChannel.send(ActiveWorkoutEvent.Finished(workoutId, saved))
    }

    /**
     * The empty workout was started by mistake, a routine was meant: this one
     * goes (it holds nothing) and the routine starts in its place, so there is
     * never a second workout in progress. Only while the workout has no
     * exercise and is not one logged after the fact (a routine starts now).
     * A routine gone meanwhile leaves the screen as a discard does. Nothing
     * happens before the workout is read (an unread workout looks empty).
     */
    fun switchToRoutine(routineId: String) = launch {
        val now = state.value
        if (finishing.value || now.loading || now.missing || now.exercises.isNotEmpty() || loggedAfterTheFact.value) return@launch
        finishing.value = true
        if (commands.execute(Command.DeleteWorkout(workoutId)) !is CommandResult.Done) {
            finishing.value = false
            return@launch
        }
        // A rest started before its last exercise was removed must not outlive the workout.
        setRest(null)
        restTimer.set(workoutId, null)
        pastWorkouts?.forget(workoutId)
        val started = commands.execute(Command.StartRoutine(routineId)).id(CommandIds.WORKOUT_ID)
        eventChannel.send(if (started != null) ActiveWorkoutEvent.SwitchedToRoutine(started) else ActiveWorkoutEvent.Discarded(workoutId))
    }

    /**
     * Discards the workout (issue #81): deleted with its exercises and sets, a
     * tombstone each, nothing saved; the rest timer and its alarm are cleared
     * as on finish. The ongoing notification follows the database and goes.
     */
    fun discard() = launch {
        if (finishing.value) return@launch
        finishing.value = true
        setRest(null)
        restTimer.set(workoutId, null)
        commands.execute(Command.DeleteWorkout(workoutId))
        pastWorkouts?.forget(workoutId)
        eventChannel.send(ActiveWorkoutEvent.Discarded(workoutId))
    }

    /**
     * The rest after a logged set, except in a workout started from "Log past
     * workout": nobody rests between sets typed in later. A live workout that
     * merely ran past four hours keeps its rest timer.
     */
    private fun restAfterLogging(exercise: ActiveExerciseUi) {
        if (!loggedAfterTheFact.value) startRest(exercise)
    }

    private fun startRest(exercise: ActiveExerciseUi) {
        val timer = RestTimer.start(clock(), exercise.restSeconds)
        setRest(timer)
    }

    private fun setRest(timer: RestTimer?) {
        rest.value = timer
        savedState[KEY_ENDS_AT] = timer?.endsAtMillis
        savedState[KEY_DURATION] = timer?.durationMillis
    }

    private fun restoredRest(): RestTimer? {
        val endsAt = savedState.get<Long>(KEY_ENDS_AT) ?: return null
        return RestTimer(endsAt, savedState.get<Long>(KEY_DURATION) ?: 0L)
    }

    private fun touch(workoutExerciseId: String) {
        lastTouched.value = workoutExerciseId
        savedState[KEY_TOUCHED] = workoutExerciseId
    }

    private fun select(workoutExerciseId: String, setId: String?) {
        touch(workoutExerciseId)
        selected.value = setId
        savedState[KEY_SELECTED] = setId
    }

    /**
     * Moves the current set on after the set [loggedId] was ticked, by the
     * rule in [nextCurrentAfterLogging], working on [before] (the state as it
     * was when the set was ticked) with the set ticked. The move clears a
     * manual selection: the next set is always the first open one of its
     * exercise, which is what the touched exercise gives. With no open set
     * left the logged exercise stays touched, so the button's Add set goes to
     * it. When the current set lands in another exercise, or [scrollAlways],
     * it is scrolled to the middle of the screen (#202).
     */
    private fun advanceAfterLogging(before: ActiveWorkoutUiState, loggedId: String, scrollAlways: Boolean = false) {
        val logged = before.indexOfSet(loggedId) ?: return
        val completed = before.completedMatrix().mapIndexed { e, sets ->
            if (e != logged.exercise) sets else sets.mapIndexed { i, done -> done || i == logged.set }
        }
        val next = nextCurrentAfterLogging(completed, logged)
        val exercise = before.exercises[next?.exercise ?: logged.exercise]
        select(exercise.workoutExerciseId, null)
        if (next == null) return
        val nextSetId = exercise.sets.getOrNull(next.set)?.id ?: return
        if (scrollAlways || next.exercise != logged.exercise) {
            requestScroll(ScrollRequest(setId = nextSetId, mode = ScrollMode.Centre, seq = 0))
        }
    }

    private fun requestScroll(request: ScrollRequest) {
        scroll.value = request.copy(seq = ++scrollSeq)
    }

    private fun noteAddedExercise(list: List<WorkoutExerciseWithSets>) {
        val ids = list.map { it.workoutExercise.id }
        val known = knownExercises
        knownExercises = ids.toSet()
        if (known != null) {
            val appeared = ids.filter { it !in known }
            appeared.lastOrNull()?.let { added ->
                // Just added, so it is what the user means to do next: it becomes current, over a manual choice.
                select(added, null)
                requestScroll(ScrollRequest(workoutExerciseId = added, mode = ScrollMode.ToTop, seq = 0))
            }
            // One exercise added with no history (a single set of 0 × 0): ask for its numbers at once.
            appeared.singleOrNull()?.let { added ->
                val sets = list.first { it.workoutExercise.id == added }.sortedSets
                val only = sets.singleOrNull()
                if (only != null && !only.completed && only.weightKg == 0.0 && only.reps == 0) {
                    firstTime.value = FirstTimeRequest(added, only.id, ++firstTimeSeq)
                }
            }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private companion object {
        /** How many routines an empty workout offers. */
        const val ROUTINE_CHOICES = 5

        /** After this screen wrote the rest, the store's changes in this time are its own echo, not another device's. */
        const val OWN_REST_WRITES_KEPT = 8
        const val KEY_ENDS_AT = "rest_ends_at"
        const val KEY_DURATION = "rest_duration"
        const val KEY_TOUCHED = "last_touched_exercise"
        const val KEY_SELECTED = "selected_set"
    }
}
