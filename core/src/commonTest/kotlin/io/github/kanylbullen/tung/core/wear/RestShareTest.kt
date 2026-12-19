package io.github.kanylbullen.tung.core.wear

import io.github.kanylbullen.tung.core.RestTimer
import kotlin.test.Test
import kotlin.test.assertEquals

class RestShareTest {
    private val now = 100_000L
    private val running = RestTimer(endsAtMillis = 150_000L, durationMillis = 90_000L)
    private val later = RestTimer(endsAtMillis = 180_000L, durationMillis = 120_000L)
    private val ended = RestTimer(endsAtMillis = 90_000L, durationMillis = 90_000L)

    @Test
    fun aRunningRestOnThePhoneIsTakenOver() {
        assertEquals(RestChange.Set(running), followPhoneRest(running.toWatch(), null, null, now))
        assertEquals(RestChange.Set(later), followPhoneRest(later.toWatch(), running.toWatch(), running, now))
    }

    @Test
    fun theSameRestChangesNothing() {
        assertEquals(RestChange.Keep, followPhoneRest(running.toWatch(), running.toWatch(), running, now))
    }

    @Test
    fun aStateRepublishedUnchangedDoesNotUndoALocalChange() {
        assertEquals(RestChange.Keep, followPhoneRest(running.toWatch(), running.toWatch(), later, now))
    }

    @Test
    fun aRestThatHasEndedIsNotStarted() {
        assertEquals(RestChange.Keep, followPhoneRest(ended.toWatch(), null, null, now))
    }

    @Test
    fun aSkipOnThePhoneClearsTheRestItHad() {
        assertEquals(RestChange.Clear, followPhoneRest(null, running.toWatch(), running, now))
    }

    @Test
    fun aSkipDoesNotClearAnotherRestOrAnEndedOne() {
        assertEquals(RestChange.Keep, followPhoneRest(null, running.toWatch(), later, now))
        assertEquals(RestChange.Keep, followPhoneRest(null, running.toWatch(), null, now))
        assertEquals(RestChange.Keep, followPhoneRest(null, ended.toWatch(), ended, now))
    }

    @Test
    fun aPhoneThatNeverHadARestClearsNothing() {
        assertEquals(RestChange.Keep, followPhoneRest(null, null, running, now))
    }

    @Test
    fun aNewRestOnTheWatchIsSent() {
        assertEquals(RestChange.Set(running), restToSend(running, null, now))
        assertEquals(RestChange.Set(later), restToSend(later, running.toWatch(), now))
    }

    @Test
    fun aRestThePhoneAlreadyHasIsNotSent() {
        assertEquals(RestChange.Keep, restToSend(running, running.toWatch(), now))
    }

    @Test
    fun aSkipOnTheWatchClearsThePhonesRunningRest() {
        assertEquals(RestChange.Clear, restToSend(null, running.toWatch(), now))
        assertEquals(RestChange.Keep, restToSend(null, null, now))
        assertEquals(RestChange.Keep, restToSend(null, ended.toWatch(), now))
    }

    @Test
    fun anOlderPhoneStateIsRecognisedWhateverTheWorkout() {
        assertEquals(false, isOlderPhoneState(null, 5L))
        assertEquals(true, isOlderPhoneState(20L, 10L))
        assertEquals(false, isOlderPhoneState(20L, 20L))
        assertEquals(false, isOlderPhoneState(20L, 30L))
        assertEquals(true, isNewerPhoneState(null, 5L))
        assertEquals(false, isNewerPhoneState(20L, 20L))
        assertEquals(true, isNewerPhoneState(20L, 21L))
    }
}
