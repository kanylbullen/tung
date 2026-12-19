package io.github.kanylbullen.tung.core.wear

import io.github.kanylbullen.tung.core.RestTimer

/**
 * What a rest shared between the phone and a standalone watch asks of the
 * receiving device (issue #215). Each device keeps its own rest and its own
 * alarm, so both buzz at the end; only the two numbers travel, and these
 * rules (pure, the same everywhere) say when a received rest changes the
 * local one.
 */
sealed interface RestChange {
    /** Make this the local rest. */
    data class Set(val timer: RestTimer) : RestChange

    /** End the local rest, as a skip does. */
    data object Clear : RestChange

    /** The local rest already is what was shared. */
    data object Keep : RestChange
}

/**
 * The watch follows the phone's rest: [phone] is what the phone's state says
 * now, [previousPhone] what it said before, [local] the watch's own stored
 * rest of the same workout. A running rest that differs, and that the phone's state did not already have, is taken over (also
 * the first time the state is seen, when the watch opens mid-rest). A rest
 * that goes from running to none is a skip on the phone and clears the local
 * rest, but only when that still is the one the phone had; a state that never
 * had a rest, or one that ended, changes nothing.
 */
fun followPhoneRest(phone: WatchRest?, previousPhone: WatchRest?, local: RestTimer?, nowMillis: Long): RestChange {
    val timer = phone?.toRestTimer()
    if (timer != null) {
        // Only a change in the phone's own state counts: a state republished unchanged (a set logged
        // there) must not undo a skip or +30 s the watch made and has not yet got through.
        return if (timer.isRunningAt(nowMillis) && timer != local && phone != previousPhone) RestChange.Set(timer) else RestChange.Keep
    }
    val before = previousPhone?.toRestTimer() ?: return RestChange.Keep
    return if (local != null && local == before && before.isRunningAt(nowMillis)) RestChange.Clear else RestChange.Keep
}

/**
 * The watch's own rest changed to [local] (null: cleared or skipped); what to
 * tell the phone, whose last known rest is [phone]: [RestChange.Set] with the
 * new rest when it is running and differs, [RestChange.Clear] when the rest
 * is gone and the phone still has a running one, else [RestChange.Keep]
 * (nothing to send).
 */
fun restToSend(local: RestTimer?, phone: WatchRest?, nowMillis: Long): RestChange {
    val known = phone?.toRestTimer()?.takeIf { it.isRunningAt(nowMillis) }
    return when {
        local != null && local.isRunningAt(nowMillis) -> if (local == known) RestChange.Keep else RestChange.Set(local)
        known != null -> RestChange.Clear
        else -> RestChange.Keep
    }
}

/**
 * Whether a phone state published at [incoming] is older than the newest one seen,
 * [newest] (null: none yet). Both are the phone's own clock, whichever workout the
 * states are for, so a late older snapshot never replaces a newer one. The watch's
 * follower drops such a state; an equal one passes (see [isNewerPhoneState]).
 */
fun isOlderPhoneState(newest: Long?, incoming: Long): Boolean = newest != null && incoming < newest

/**
 * Whether a phone state published at [incoming] is strictly newer than the newest
 * one already delivered, [newest] (null: none yet): what the Data Layer reader
 * forwards, so the same state is never delivered twice.
 */
fun isNewerPhoneState(newest: Long?, incoming: Long): Boolean = newest == null || incoming > newest
