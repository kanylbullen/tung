package io.github.kanylbullen.tung.wear

import io.github.kanylbullen.tung.core.RestTimer
import io.github.kanylbullen.tung.core.wear.RestChange
import io.github.kanylbullen.tung.core.wear.WatchCommand
import io.github.kanylbullen.tung.core.wear.WatchRest
import io.github.kanylbullen.tung.core.wear.WatchWorkoutState
import io.github.kanylbullen.tung.core.wear.followPhoneRest
import io.github.kanylbullen.tung.core.wear.isOlderPhoneState
import io.github.kanylbullen.tung.core.wear.restToSend
import io.github.kanylbullen.tung.core.wear.toWatch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * A standalone watch and its phone share one rest (issue #215): each keeps its
 * own stored rest and alarm, so both buzz when it ends, and a new rest, a +30 s
 * or a skip on either reaches the other through the Data Layer. The owner is
 * whoever changed it last; the receiving device ignores a rest for a workout it
 * does not have in progress. The rules are core's [followPhoneRest] and
 * [restToSend].
 *
 * This is the phone → watch half: the watch follows the rest in the phone's state.
 * It runs from [PhoneStateHandler], so also with the watch app closed.
 */
class PhoneRestFollower(
    private val localWorkoutId: suspend () -> String?,
    private val localRest: suspend (workoutId: String) -> RestTimer?,
    private val setRest: suspend (workoutId: String, timer: RestTimer?) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()
    private var latest: WatchWorkoutState? = null

    /** The phone's [state] arrived (null: its DataItem is gone). */
    suspend fun follow(state: WatchWorkoutState?) = lock.withLock {
        // A snapshot older than the one already seen (the two paths into this class can deliver out of order)
        // must not write over a newer rest.
        if (state != null && isOlderPhoneState(latest?.updatedAt, state.updatedAt)) return@withLock
        val before = latest?.takeIf { it.workoutId == state?.workoutId }?.rest
        latest = state
        apply(state, before)
    }

    /** The watch's workout may have just arrived by a sync: take over the phone's rest for it, as the state said it. */
    suspend fun followAgain() = lock.withLock {
        val state = latest
        // A rest the watch already has is kept (a local skip or +30 s the phone has not echoed yet); only a
        // workout with no rest of its own takes the phone's as new.
        val before = state?.workoutId?.takeIf { localRest(it) != null }?.let { state.rest }
        apply(state, before)
    }

    /** The phone's last known rest, for [shareRestWithPhone]. */
    suspend fun phoneRest(workoutId: String): WatchRest? = lock.withLock { latest?.takeIf { it.workoutId == workoutId }?.rest }

    private suspend fun apply(state: WatchWorkoutState?, before: WatchRest?) {
        val id = state?.workoutId ?: return
        if (id != localWorkoutId()) return
        when (val change = followPhoneRest(state.rest, before, localRest(id), clock())) {
            is RestChange.Set -> setRest(id, change.timer)
            RestChange.Clear -> setRest(id, null)
            RestChange.Keep -> Unit
        }
    }
}

/**
 * The watch → phone half: every change of the watch's own stored rest of its
 * workout in progress ([localRest]: the workout's id with its rest) goes to
 * the phone as a [WatchCommand.SetRest], unless the phone already has that
 * rest, which is what keeps a rest taken over from the phone from echoing back.
 * The first value seen for a workout never clears the phone's rest (a workout that arrives by a
 * sync has none yet), but a running rest that differs from the phone's is sent.
 */
suspend fun shareRestWithPhone(
    localRest: Flow<Pair<String, RestTimer?>?>,
    phoneRest: suspend (workoutId: String) -> WatchRest?,
    send: suspend (WatchCommand) -> Boolean,
    clock: () -> Long = System::currentTimeMillis,
    onSendFailed: (WatchCommand) -> Unit = {},
) {
    var seen: String? = null
    localRest.distinctUntilChanged().collect { current ->
        if (current == null) {
            seen = null
            return@collect
        }
        val (workoutId, timer) = current
        val first = seen != workoutId
        seen = workoutId
        val rest = when (val change = restToSend(timer, phoneRest(workoutId), clock())) {
            is RestChange.Set -> change.timer.toWatch()
            // The first value of a workout is not a change, so it never clears the phone's rest; a rest the
            // watch changed while the app was stopped still reaches the phone when it starts.
            RestChange.Clear -> if (first) return@collect else null
            RestChange.Keep -> return@collect
        }
        val command = WatchCommand.SetRest(workoutId, rest, UUID.randomUUID().toString(), clock())
        if (!send(command)) onSendFailed(command)
    }
}
