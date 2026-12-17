package io.github.kanylbullen.tung.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import io.github.kanylbullen.tung.core.WeightUnit
import io.github.kanylbullen.tung.core.formatWeight
import io.github.kanylbullen.tung.core.formatWeightIn
import java.text.DecimalFormatSymbols
import kotlin.math.ceil

/** The unit the watch shows weights in: the phone's (`WatchWorkoutState.unit`), provided by `WatchApp`. */
val LocalWeightUnit = compositionLocalOf { WeightUnit.KG }

/** [kg] in the watch's unit: 82.5 → "82,5" in Swedish, "82.5" in English; in pounds 102.058283 → "225". */
@Composable
fun localWeight(kg: Double): String = formatWeightIn(kg, LocalWeightUnit.current, DecimalFormatSymbols.getInstance().decimalSeparator)

/** A weight already in the watch's unit (the adjust screen's value and steps), as the locale writes it. */
fun localNumber(value: Double): String = formatWeight(value, DecimalFormatSymbols.getInstance().decimalSeparator)

/** A rest countdown: 83 500 ms → "1:24" (rounded up, so it reads 0:00 only at the end). */
fun countdown(millis: Long): String {
    val seconds = ceil(millis / 1000.0).toLong().coerceAtLeast(0L)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}
