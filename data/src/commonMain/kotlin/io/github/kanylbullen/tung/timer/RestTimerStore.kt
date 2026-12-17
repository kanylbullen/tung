package io.github.kanylbullen.tung.timer

import io.github.kanylbullen.tung.core.RestTimer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Where the active workout keeps its rest timer between processes, and what
 * happens when a rest ends: the workout screen's view of the platform's timer.
 * The phone's and a standalone watch's is `RestTimerController` (DataStore and
 * an alarm); the countdown itself is core's [RestTimer].
 */
interface RestTimerStore {
    /** The rest for exercises without their own setting. */
    val defaultSeconds: Flow<Int>

    /** Stores the default rest (Settings' Training), clamped to 0 (off) .. `MAX_REST_SECONDS`. */
    suspend fun setDefaultSeconds(seconds: Int)

    /** The timer stored for [workoutId], or null if none is (or it belongs to another workout). */
    suspend fun stored(workoutId: String): RestTimer?

    /**
     * The timer stored for [workoutId] as it changes, starting with now; null while none is. Another
     * device's rest (a watch's, issue #215) arrives here, so the workout screen can follow it.
     */
    fun observe(workoutId: String): Flow<RestTimer?> = emptyFlow()

    /** Makes [timer] the rest timer of [workoutId], or clears it for null, with the alarm that ends it. */
    suspend fun set(workoutId: String, timer: RestTimer?)

    /** True the first time it is called, so the notification permission is asked for once. */
    suspend fun firstTimeAskingForNotifications(): Boolean

    /**
     * True the first time it is called, so the workout asks once to allow exact
     * alarms when a rest starts without them (issue #215); never where the
     * platform has no such setting.
     */
    suspend fun firstTimeAskingForExactAlarms(): Boolean = false

    /** The rest is over while the workout is on screen: the same alert as the alarm's. */
    fun restOver(workoutId: String, endsAtMillis: Long)
}
