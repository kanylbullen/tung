package io.github.kanylbullen.tung.core.progress

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** One of the seven days: the finished workouts that started on it and what they logged. */
data class WeekDay(val date: LocalDate, val workouts: Int, val sets: Int, val volumeKg: Double)

/**
 * Home's week: the seven days ending with [today] (a rolling week, so a
 * Monday never shows an empty week after a busy one), every day present (an
 * empty one as zeros), its totals, and whether it is the best of the last
 * [OVERVIEW_WEEKS] such seven-day spans by volume ([bestOfRecentWeeks]:
 * strictly more than every earlier span, and at least one of them had a
 * workout, so an empty span is never best, a tie is not news, and the first
 * week ever has nothing to beat). [lastWeek] is the seven days before
 * ([WeekBucket.weekStart] their first day), for "the 7 days before 2 430 kg"
 * under a span with nothing in it.
 */
data class ThisWeek(
    val start: LocalDate,
    val days: List<WeekDay>,
    val workouts: Int,
    val sets: Int,
    val volumeKg: Double,
    val bestOfRecentWeeks: Boolean,
    val lastWeek: WeekBucket,
)

/** [ThisWeek] up to [today] from every counted set ([ProgressSet.isLogged]) of finished workouts; dates in [zone]. */
fun thisWeek(sets: List<ProgressSet>, today: LocalDate, zone: TimeZone): ThisWeek {
    val start = today.minus(6, DateTimeUnit.DAY)
    val logged = sets.filter { it.isLogged }.map { it to dateOf(it.startedAt, zone) }
    val inWeek = logged.filter { (_, date) -> date >= start && date <= today }
    val byDay = inWeek.groupBy({ it.second }, { it.first })
    val days = (0..6).map { offset ->
        val date = start.plus(offset, DateTimeUnit.DAY)
        val rows = byDay[date].orEmpty()
        WeekDay(date, rows.mapTo(HashSet()) { it.workoutId }.size, rows.size, rows.sumOf { it.set.volume })
    }
    val week = inWeek.map { it.first }
    val volume = week.sumOf { it.set.volume }
    // The earlier spans, oldest first: span n starts 7n days before this one.
    val earlier = (OVERVIEW_WEEKS - 1 downTo 1).map { back ->
        val from = start.minus(7 * back, DateTimeUnit.DAY)
        val to = from.plus(6, DateTimeUnit.DAY)
        val rows = logged.filter { (_, date) -> date >= from && date <= to }.map { it.first }
        WeekBucket(from, rows.mapTo(HashSet()) { it.workoutId }.size, rows.sumOf { it.set.volume })
    }
    return ThisWeek(
        start = start,
        days = days,
        workouts = week.mapTo(HashSet()) { it.workoutId }.size,
        sets = week.size,
        volumeKg = volume,
        bestOfRecentWeeks = volume > 0.0 && earlier.any { it.volumeKg > 0.0 } && earlier.all { it.volumeKg < volume },
        lastWeek = earlier.last(),
    )
}
