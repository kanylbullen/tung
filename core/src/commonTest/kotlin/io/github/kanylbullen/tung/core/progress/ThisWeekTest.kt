@file:OptIn(kotlin.time.ExperimentalTime::class)

package io.github.kanylbullen.tung.core.progress

import io.github.kanylbullen.tung.core.LoggedSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant

class ThisWeekTest {

    private val zone: TimeZone = TimeZone.of("Europe/Stockholm")

    /** Thursday 29 October 2026; its seven days run from Friday the 23rd. */
    private val today: LocalDate = LocalDate(2026, 10, 29)

    private fun at(date: LocalDate, hour: Int = 18): Long = date.atTime(hour, 0).toInstant(zone).toEpochMilliseconds()

    private fun LocalDate.plusDays(days: Int): LocalDate = plus(days, DateTimeUnit.DAY)

    private fun set(workout: String, startedAt: Long, kg: Double, reps: Int, position: Int = 0, exercise: String = "bench", completed: Boolean = true) =
        ProgressSet(exercise, workout, "$workout-$exercise", startedAt, 0, position, LoggedSet(kg, reps), completed)

    @Test
    fun `the seven days end today and every one is there with its workouts and sets and volume`() {
        val first = LocalDate(2026, 10, 23)
        val sets = listOf(
            set("w1", at(first), 80.0, 8),
            set("w1", at(first), 80.0, 8, position = 1),
            set("w2", at(first, hour = 7), 60.0, 10, exercise = "squat"),
            set("w3", at(first.plusDays(2)), 100.0, 5),
        )
        val week = thisWeek(sets, today, zone)
        assertEquals(first, week.start)
        assertEquals((0..6).map { first.plusDays(it) }, week.days.map { it.date })
        assertEquals(today, week.days.last().date)
        assertEquals(DayOfWeek.FRIDAY, week.days.first().date.dayOfWeek)
        assertEquals(WeekDay(first, workouts = 2, sets = 3, volumeKg = 1880.0), week.days[0])
        assertEquals(WeekDay(first.plusDays(1), 0, 0, 0.0), week.days[1])
        assertEquals(WeekDay(first.plusDays(2), 1, 1, 500.0), week.days[2])
        assertEquals(3, week.workouts)
        assertEquals(4, week.sets)
        assertEquals(2380.0, week.volumeKg, 0.0)
    }

    @Test
    fun `a Monday still shows the workouts of the days before it`() {
        val monday = LocalDate(2026, 11, 2)
        val week = thisWeek(listOf(set("sat", at(LocalDate(2026, 10, 31)), 100.0, 10)), monday, zone)
        assertEquals(1, week.workouts)
        assertEquals(1000.0, week.volumeKg, 0.0)
        assertEquals(monday, week.days.last().date)
    }

    @Test
    fun `sets outside the seven days and sets that are not logged do not count`() {
        val dayBefore = LocalDate(2026, 10, 22)
        val tomorrow = today.plusDays(1)
        val sets = listOf(
            set("old", at(dayBefore, hour = 23), 80.0, 8),
            set("next", at(tomorrow, hour = 0), 80.0, 8),
            set("open", at(today), 80.0, 8, completed = false),
            set("zero", at(today), 80.0, 0),
            set("ok", at(today), 50.0, 10),
        )
        val week = thisWeek(sets, today, zone)
        assertEquals(1, week.workouts)
        assertEquals(1, week.sets)
        assertEquals(500.0, week.volumeKg, 0.0)
        assertEquals(500.0, week.days[6].volumeKg, 0.0)
    }

    @Test
    fun `the date is read in the zone and not in UTC`() {
        // 23:30 Thursday in Stockholm is 22:30 UTC, still Thursday; 00:30 Friday in Stockholm is 23:30 UTC Thursday.
        val first = LocalDate(2026, 10, 23)
        val lateBefore = first.minus(1, DateTimeUnit.DAY).atTime(23, 30).toInstant(zone).toEpochMilliseconds()
        val earlyFirst = first.atTime(0, 30).toInstant(zone).toEpochMilliseconds()
        val week = thisWeek(listOf(set("a", lateBefore, 10.0, 1), set("b", earlyFirst, 20.0, 1)), today, zone)
        assertEquals(1, week.workouts)
        assertEquals(20.0, week.days[0].volumeKg, 0.0)
    }

    @Test
    fun `best of the recent weeks means strictly more volume than each of the eleven spans before`() {
        val before = LocalDate(2026, 10, 20)
        val sets = listOf(
            set("prev", at(before), 100.0, 10),
            set("now", at(today), 100.0, 10),
        )
        assertFalse(thisWeek(sets, today, zone).bestOfRecentWeeks, "a tie is not best")
        assertEquals(WeekBucket(LocalDate(2026, 10, 16), 1, 1000.0), thisWeek(sets, today, zone).lastWeek)
        assertTrue(thisWeek(sets + set("now", at(today), 1.0, 1, position = 1), today, zone).bestOfRecentWeeks)
        assertFalse(thisWeek(emptyList(), today, zone).bestOfRecentWeeks, "an empty span is never best")
        assertFalse(thisWeek(listOf(set("now", at(today), 100.0, 10)), today, zone).bestOfRecentWeeks, "the first week ever has nothing to beat")
        // A span older than the twelve does not count against this one; a trained span inside them is what is beaten.
        val longAgo = today.minus(20, DateTimeUnit.WEEK)
        val spanned = listOf(set("ancient", at(longAgo), 500.0, 10), set("prev", at(before), 1.0, 1), set("now", at(today), 2.0, 1))
        assertTrue(thisWeek(spanned, today, zone).bestOfRecentWeeks)
        // The eleventh span back still counts.
        val oldest = LocalDate(2026, 10, 23).minus(77, DateTimeUnit.DAY)
        assertFalse(thisWeek(listOf(set("old", at(oldest), 500.0, 10), set("now", at(today), 2.0, 1)), today, zone).bestOfRecentWeeks)
    }

    @Test
    fun `an empty history is seven days of zeros`() {
        val week = thisWeek(emptyList(), today, zone)
        assertEquals(0, week.workouts)
        assertEquals(0, week.sets)
        assertEquals(0.0, week.volumeKg, 0.0)
        assertTrue(week.days.all { it.workouts == 0 && it.sets == 0 && it.volumeKg == 0.0 })
        assertEquals(WeekBucket(LocalDate(2026, 10, 16), 0, 0.0), week.lastWeek)
    }
}
