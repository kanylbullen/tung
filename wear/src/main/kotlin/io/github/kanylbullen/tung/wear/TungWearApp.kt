package io.github.kanylbullen.tung.wear

import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.coroutineScope
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.work.Configuration
import io.github.kanylbullen.tung.core.StartedBy
import io.github.kanylbullen.tung.data.TungContainer
import io.github.kanylbullen.tung.data.TungHost
import io.github.kanylbullen.tung.sync.runForegroundSync
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The watch app. It builds the same [TungContainer] as the phone: its own
 * Room database, repositories, CommandHandler and sync client, used in
 * standalone mode ([WatchMode]). In companion mode the container sits idle
 * apart from the settings, and the phone's database is the one that counts.
 */
class TungWearApp : Application(), Configuration.Provider, TungHost {
    override val container: TungContainer by lazy {
        // A sync that carried this watch's changes up tells the phone to sync now (#249), at most
        // every half minute while a workout is in progress (#258).
        val nudger = DataLayerPhoneNudger(this)
        val pacer = NudgePacer(now = SystemClock::elapsedRealtime)
        TungContainer(
            this,
            startedBy = StartedBy.WATCH,
            onSyncPushed = {
                val inProgress = container.workoutRepository.observeActiveWorkout().first() != null
                nudgePhonePaced(pacer, inProgress, nudger)
            },
        )
    }

    /** Standalone mode's backend, one per process: the screens and the Ongoing Activity share its current-set selection. */
    val localBackend: LocalWatchBackend by lazy { LocalWatchBackend(container, this) }

    /** The Ongoing Activity of the workout in progress, in both modes ([WatchOngoingActivity]). */
    internal val ongoing: WatchOngoingActivity by lazy {
        WatchOngoingActivity(this, container, local = { localBackend }, phone = { PhoneLink(this) })
    }

    /** The phone's rest, followed whenever its state changes ([PhoneStateHandler]) so both devices buzz (issue #215). */
    val phoneRest: PhoneRestFollower by lazy {
        PhoneRestFollower(
            localWorkoutId = { container.workoutRepository.observeActiveWorkout().first()?.id },
            localRest = container.restTimer::stored,
            setRest = container.restTimer::set,
        )
    }

    private var startedActivities = 0

    override val isInForeground: Boolean get() = startedActivities > 0

    override val notificationIcon: Int get() = R.drawable.ic_dumbbell

    /** The watch's Ongoing Activity, not the container's notifier, which the watch never starts. */
    override suspend fun refreshOngoingWorkout() = ongoing.refresh()

    /** The watch has one screen stack; opening it shows the workout in progress. */
    override fun openWorkoutIntent(workoutId: String): Intent = Intent(this, MainActivity::class.java)

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { startedActivities++ }
            override fun onActivityStopped(activity: Activity) { startedActivities-- }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        // Here, not in an activity: the process may be started by the Data Layer listener
        // (PhoneStateListenerService) with no screen at all, and the chip must follow then too (#247).
        ongoing.start()
        // The phone's triggers: periodic work while signed in, and a sync whenever the app comes to the
        // foreground. A watch gets no push, so while it is on screen it also syncs now and then, to see
        // what the phone logs meanwhile (issue #199; nextForegroundSyncDelay): directly, not through
        // WorkManager, so a watch offline on screen does not queue a sync every round. Signed out
        // (companion mode) each is a no-op.
        container.syncAccount.restoreSchedule()
        val process = ProcessLifecycleOwner.get()
        process.lifecycleScope.launch {
            process.repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.syncAccount.requestSync()
                runForegroundSync(container.syncAccount, container.workoutRepository, syncWhenIdle = true) { e ->
                    Log.w(TAG, "Foreground sync failed", e)
                }
            }
        }
        // The phone's default rest, from its Data Layer state, while the app is on screen (#228).
        process.lifecycleScope.launch {
            process.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    coroutineScope {
                        val states = PhoneLink(this@TungWearApp).states().shareIn(this, SharingStarted.WhileSubscribed(), replay = 1)
                        launch { followPhoneDefaultRest(states, container.restTimer::setDefaultSeconds) }
                        // The weight unit too, the same way.
                        launch { followPhoneWeightUnit(states, container.weightUnitSettings::set) }
                        // The phone's rest in the watch's own workout, and the watch's own rest to the phone (#215).
                        launch { states.collect { phoneRest.follow(it) } }
                        launch { shareOwnRest(this@TungWearApp) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Could not follow the phone's default rest", e)
                }
            }
        }
    }

    /** WorkManager is initialised on demand (the default initializer is removed in the manifest). */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()
}

private const val TAG = "TungWearApp"

/** A standalone watch sends changes of its own rest to the phone ([shareRestWithPhone]); a watch in companion mode has none. */
@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun shareOwnRest(app: TungWearApp) {
    val container = app.container
    val link = PhoneLink(app)
    val own = container.workoutRepository.observeActiveWorkout().flatMapLatest { workout ->
        if (workout == null) {
            flowOf(null)
        } else {
            container.restTimer.observe(workout.id).map { workout.id to it }
        }
    }
    shareRestWithPhone(
        localRest = own.filter { container.syncAccount.isSignedIn() },
        phoneRest = app.phoneRest::phoneRest,
        send = link::send,
        onSendFailed = { Log.w(TAG, "The phone did not get the watch's rest (not reachable)") },
    )
}
