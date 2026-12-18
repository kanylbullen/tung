package io.github.kanylbullen.tung.wear

import io.github.kanylbullen.tung.core.RestTimer
import io.github.kanylbullen.tung.core.wear.WatchCommand
import io.github.kanylbullen.tung.core.wear.WatchRest
import io.github.kanylbullen.tung.core.wear.WatchWorkoutState
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestShareTest {
    private val now = 100_000L
    private val rest = WatchRest(endsAtMillis = 150_000L, durationMillis = 90_000L)

    private fun state(workoutId: String?, rest: WatchRest?, updatedAt: Long = 0L) = WatchWorkoutState(workoutId = workoutId, rest = rest, updatedAt = updatedAt)

    private class Local(var workoutId: String?, var rest: RestTimer? = null) {
        val sets = mutableListOf<Pair<String, RestTimer?>>()
        fun follower() = PhoneRestFollower(
            localWorkoutId = { workoutId },
            localRest = { rest },
            setRest = { id, timer -> sets += id to timer; rest = timer },
            clock = { 100_000L },
        )
    }

    @Test
    fun theWatchTakesOverThePhonesRestForItsOwnWorkout() = runBlocking {
        val local = Local("w1")
        local.follower().follow(state("w1", rest))
        assertEquals(listOf("w1" to rest.toRestTimer()), local.sets)
    }

    @Test
    fun aRestForAnotherWorkoutIsIgnoredUntilTheWorkoutArrives() = runBlocking {
        val local = Local(workoutId = null)
        val follower = local.follower()
        follower.follow(state("w1", rest))
        assertEquals(emptyList<Pair<String, RestTimer?>>(), local.sets)
        local.workoutId = "w1"
        follower.followAgain()
        assertEquals(listOf("w1" to rest.toRestTimer()), local.sets)
    }

    @Test
    fun aQueuedSyncDoesNotUndoTheWatchsOwnRest() = runBlocking {
        val local = Local("w1")
        val follower = local.follower()
        follower.follow(state("w1", rest))
        local.sets.clear()
        local.rest = RestTimer(rest.endsAtMillis + 30_000L, rest.durationMillis)
        follower.followAgain()
        assertEquals(0, local.sets.size)
    }

    @Test
    fun anOlderStateNeverOverwritesANewerOne() = runBlocking {
        val local = Local("w1")
        val follower = local.follower()
        follower.follow(state("w1", null, updatedAt = 20L))
        follower.follow(state("w1", rest, updatedAt = 10L))
        assertEquals(0, local.sets.size)
        assertNull(follower.phoneRest("w1"))
    }

    @Test
    fun anOlderStateForAnotherWorkoutIsDroppedToo() = runBlocking {
        val local = Local("w2")
        val follower = local.follower()
        follower.follow(state("w1", null, updatedAt = 20L))
        follower.follow(state("w2", rest, updatedAt = 10L))
        assertEquals(0, local.sets.size)
        assertNull(follower.phoneRest("w2"))
    }

    @Test
    fun aFailedSendIsReported() = runBlocking {
        val failed = mutableListOf<WatchCommand>()
        shareRestWithPhone(
            localRest = flowOf("w1" to null, "w1" to rest.toRestTimer()),
            phoneRest = { null },
            send = { false },
            clock = { now },
            onSendFailed = { failed += it },
        )
        assertEquals(1, failed.size)
    }

    @Test
    fun aSkipOnThePhoneClearsTheWatchsRest() = runBlocking {
        val local = Local("w1")
        val follower = local.follower()
        follower.follow(state("w1", rest))
        follower.follow(state("w1", null))
        assertEquals(listOf("w1" to rest.toRestTimer(), "w1" to null), local.sets)
    }

    @Test
    fun theSameStateTwiceChangesNothingTheSecondTime() = runBlocking {
        val local = Local("w1")
        val follower = local.follower()
        follower.follow(state("w1", rest))
        follower.follow(state("w1", rest))
        assertEquals(1, local.sets.size)
    }

    @Test
    fun aRestTheWatchStartsIsSentOnceEvenWhenStoredTwice() = runBlocking {
        val sent = mutableListOf<WatchCommand>()
        shareRestWithPhone(
            localRest = flowOf("w1" to null, "w1" to rest.toRestTimer(), "w1" to rest.toRestTimer()),
            phoneRest = { null },
            send = { sent += it; true },
            clock = { now },
        )
        val command = sent.single() as WatchCommand.SetRest
        assertEquals("w1", command.workoutId)
        assertEquals(rest, command.rest)
    }

    @Test
    fun aWorkoutThatArrivesNeverClearsThePhonesRunningRest() = runBlocking {
        val sent = mutableListOf<WatchCommand>()
        shareRestWithPhone(
            localRest = flowOf<Pair<String, RestTimer?>?>(null, "w2" to null),
            phoneRest = { rest },
            send = { sent += it; true },
            clock = { now },
        )
        assertEquals(0, sent.size)
    }

    @Test
    fun aRestThePhoneAlreadyHasIsNotSentBack() = runBlocking {
        val sent = mutableListOf<WatchCommand>()
        shareRestWithPhone(
            localRest = flowOf("w1" to null, "w1" to rest.toRestTimer()),
            phoneRest = { rest },
            send = { sent += it; true },
            clock = { now },
        )
        assertEquals(emptyList<WatchCommand>(), sent)
    }

    @Test
    fun aSkipOnTheWatchClearsThePhonesRest() = runBlocking {
        val sent = mutableListOf<WatchCommand>()
        shareRestWithPhone(
            localRest = flowOf("w1" to rest.toRestTimer(), "w1" to null),
            phoneRest = { rest },
            send = { sent += it; true },
            clock = { now },
        )
        val command = sent.single() as WatchCommand.SetRest
        assertNull(command.rest)
    }
}
