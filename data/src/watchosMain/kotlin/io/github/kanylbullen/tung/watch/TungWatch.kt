@file:OptIn(kotlin.time.ExperimentalTime::class)

package io.github.kanylbullen.tung.watch

import io.github.kanylbullen.tung.core.StartedBy
import io.github.kanylbullen.tung.core.command.Command
import io.github.kanylbullen.tung.core.command.CommandIds
import io.github.kanylbullen.tung.core.command.ExerciseRef
import io.github.kanylbullen.tung.core.command.id
import kotlinx.coroutines.flow.first
import io.github.kanylbullen.tung.core.newId
import io.github.kanylbullen.tung.core.sync.ServerUrlCheck
import io.github.kanylbullen.tung.core.sync.checkWatchServerInput
import io.github.kanylbullen.tung.core.wear.WatchCommand
import io.github.kanylbullen.tung.core.wear.WatchWorkoutState
import io.github.kanylbullen.tung.data.IosContainer
import io.github.kanylbullen.tung.sync.LinkClaimResult
import io.github.kanylbullen.tung.sync.LinkFailure
import io.github.kanylbullen.tung.wear.LocalWatchCommands
import io.github.kanylbullen.tung.wear.WatchStateSource
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import platform.Foundation.NSBundle
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile
import kotlin.time.Clock

/**
 * The Apple Watch app's one object, what its SwiftUI screens call: the
 * watch's own database and sync (the iPhone's [IosContainer], with workouts
 * started by `watch`), the state a Wear watch shows in standalone mode
 * ([WatchStateSource]) and its taps ([LocalWatchCommands]), so the rules are
 * the Wear watch's and the phone's. Callbacks run on the main thread.
 *
 * The watch runs on its own: it is linked to an account with a code from the
 * phone's Settings → Devices, like a standalone Wear watch, and meets the
 * phone through the server. There is no WatchConnectivity companion mode yet.
 *
 * @param restOverTitle the "Rest over" notification's title in the app's language.
 * @param restOverText its text.
 */
class TungWatch(restOverTitle: String, restOverText: String) {
    private val container = IosContainer(
        readCatalogue = ::bundledCatalogue,
        restOverTitle = { restOverTitle },
        restOverText = { restOverText },
        startedBy = StartedBy.WATCH,
    )
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val source = WatchStateSource(
        exerciseName = { e -> e.nameKey?.let(container::catalogueName) ?: e.name },
        workouts = container.workoutRepository,
        routines = container.routineRepository,
        restTimer = container.restTimer,
        restChanges = container.settingsChanges,
        exerciseRepository = container.exerciseRepository,
    )
    private val commands = LocalWatchCommands(
        container.commands, container.workoutRepository, container.restTimer, source.selection,
    )

    /** The server the link code is claimed at when the user types none. */
    val defaultServerUrl: String = DEFAULT_SERVER_URL

    /** Calls [onState] with every new state of the watch's log, the first at once. */
    fun observe(onState: (WatchWorkoutState) -> Unit): Cancellable =
        Cancellable(main.launch { source.states().collect { onState(it) } })

    /** Calls [onAccount] whenever the account changes, the first at once. */
    fun observeAccount(onAccount: (WatchAccount) -> Unit): Cancellable =
        Cancellable(
            main.launch {
                container.syncAccount.state
                    .map { WatchAccount(it.signedIn == true, it.serverUrl, it.email, it.syncing) }
                    .distinctUntilChanged()
                    .collect { onAccount(it) }
            },
        )

    fun logSet(setId: String, done: (Boolean) -> Unit) = run(done) { WatchCommand.LogSet(setId, id(), now()) }
    fun addSet(workoutExerciseId: String, done: (Boolean) -> Unit) = run(done) { WatchCommand.AddSet(workoutExerciseId, id(), now()) }
    fun addExercise(exerciseId: String, done: (Boolean) -> Unit) = run(done) { WatchCommand.AddExercise(exerciseId, id(), now()) }
    fun setWeight(setId: String, kg: Double, done: (Boolean) -> Unit) = run(done) { WatchCommand.SetWeight(setId, kg, id(), now()) }
    fun setReps(setId: String, reps: Int, done: (Boolean) -> Unit) = run(done) { WatchCommand.SetReps(setId, reps, id(), now()) }
    fun selectSet(setId: String, done: (Boolean) -> Unit) = run(done) { WatchCommand.SelectSet(setId, id(), now()) }
    fun startWorkout(done: (Boolean) -> Unit) = run(done) { WatchCommand.StartWorkout(id(), now()) }
    fun startRoutine(routineId: String, done: (Boolean) -> Unit) = run(done) { WatchCommand.StartRoutine(routineId, id(), now()) }
    fun finishWorkout(done: (Boolean) -> Unit) = run(done) { WatchCommand.FinishWorkout(id(), now()) }
    fun skipRest(done: (Boolean) -> Unit) = run(done) { WatchCommand.SkipRest(id(), now()) }
    fun addRest30(done: (Boolean) -> Unit) = run(done) { WatchCommand.AddRest30(id(), now()) }

    /**
     * Links the watch with a six-digit code from the phone's Settings → Devices,
     * at [server] (a bare host means https), and calls [done] with null on
     * success or what went wrong.
     */
    fun link(server: String, code: String, done: (LinkError?) -> Unit) {
        val url = (checkWatchServerInput(server.ifBlank { DEFAULT_SERVER_URL }) as? ServerUrlCheck.Valid)?.url
        if (url == null) {
            done(LinkError.BAD_SERVER)
            return
        }
        main.launch {
            val result = container.syncAccount.signInWithCode(url, code)
            done(
                when (result) {
                    is LinkClaimResult.Success -> null
                    is LinkClaimResult.Failed -> when (result.failure) {
                        LinkFailure.INVALID_CODE -> LinkError.INVALID_CODE
                        LinkFailure.NETWORK -> LinkError.NETWORK
                        LinkFailure.RATE_LIMITED -> LinkError.RATE_LIMITED
                        LinkFailure.UNSYNCED_OTHER_ACCOUNT -> LinkError.UNSYNCED_OTHER_ACCOUNT
                        else -> LinkError.SERVER
                    }
                },
            )
        }
    }

    fun signOut() {
        main.launch { container.syncAccount.signOut() }
    }

    fun syncNow() = container.syncAccount.requestSync()

    /** The app came to the front: keep the periodic sync while signed in, and sync now. */
    fun onForeground() {
        container.syncAccount.restoreSchedule()
        container.syncAccount.requestSync()
    }

    /**
     * For screenshots and trying the app in the simulator (the Swift side calls
     * it only in a debug build, given `-demo workout` or `-demo rest`): a
     * routine "Demo" with bench press and squat, 3 × 8, started, with 60 kg on
     * the current set, and with [logOne] that set logged, so a rest runs.
     * Does nothing while a workout is in progress.
     */
    fun seedDemo(logOne: Boolean, done: () -> Unit) {
        main.launch {
            if (container.workoutRepository.observeActiveWorkout().first() == null) {
                val handler = container.commands
                val routineId = handler.execute(Command.CreateRoutine("Demo")).id(CommandIds.ROUTINE_ID)
                if (routineId != null) {
                    for (key in listOf("bench_press", "back_squat")) {
                        handler.execute(Command.AddRoutineExercise(routineId, ExerciseRef.ByKey(key), targetReps = 8))
                    }
                    commands.apply(WatchCommand.StartRoutine(routineId, id(), now()))
                    val state = source.states().first { it.currentSetId != null }
                    val setId = state.currentSetId
                    if (setId != null) {
                        commands.apply(WatchCommand.SetWeight(setId, 60.0, id(), now()))
                        commands.apply(WatchCommand.SetReps(setId, 8, id(), now()))
                        if (logOne) commands.apply(WatchCommand.LogSet(setId, id(), now()))
                    }
                }
            }
            done()
        }
    }

    private fun run(done: (Boolean) -> Unit, command: () -> WatchCommand) {
        main.launch { done(commands.apply(command())) }
    }

    private fun id(): String = newId()
    private fun now(): Long = Clock.System.now().toEpochMilliseconds()

    companion object {
        /** The phone's `BuildConfig.DEFAULT_SERVER_URL`. */
        const val DEFAULT_SERVER_URL = "https://tung.xuper.fun"
    }
}

/** What the watch shows of its account. */
data class WatchAccount(val signedIn: Boolean, val serverUrl: String?, val email: String?, val syncing: Boolean)

enum class LinkError { BAD_SERVER, INVALID_CODE, NETWORK, RATE_LIMITED, UNSYNCED_OTHER_ACCOUNT, SERVER }

/** Stops a callback from [TungWatch.observe] or [TungWatch.observeAccount]. */
class Cancellable internal constructor(private val job: Job) {
    fun cancel() = job.cancel()
}

/**
 * A catalogue file from the watch app's bundle: `core.json` and `extended.json`,
 * which the Xcode project copies from `catalog/` to the bundle's top level.
 */
@OptIn(ExperimentalForeignApi::class)
private suspend fun bundledCatalogue(path: String): String {
    val name = path.substringAfterLast('/').substringBeforeLast('.')
    val file = NSBundle.mainBundle.pathForResource(name, "json")
        ?: error("catalog/$path is not in the app bundle")
    return NSString.stringWithContentsOfFile(file, NSUTF8StringEncoding, null) ?: error("catalog/$path could not be read")
}
