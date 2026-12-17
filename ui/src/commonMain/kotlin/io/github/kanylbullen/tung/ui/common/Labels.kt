package io.github.kanylbullen.tung.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.kanylbullen.tung.core.Muscle
import io.github.kanylbullen.tung.core.MuscleGroup
import io.github.kanylbullen.tung.core.Equipment
import io.github.kanylbullen.tung.core.daysAgo
import io.github.kanylbullen.tung.core.WeightUnit
import io.github.kanylbullen.tung.core.formatWeightIn
import io.github.kanylbullen.tung.core.kgToUnit
import io.github.kanylbullen.tung.core.progress.dateOf
import io.github.kanylbullen.tung.data.systemMillis
import io.github.kanylbullen.tung.ui.resources.*
import kotlinx.coroutines.delay
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// The labels the shared screens write. JVM class LabelsKt: app/'s Format.kt keeps the rest.

/** Current time, refreshed every [intervalMillis]. */
@Composable
fun rememberNow(intervalMillis: Long = 1_000L): Long {
    var now by remember { mutableLongStateOf(systemMillis()) }
    LaunchedEffect(intervalMillis) {
        while (true) {
            now = systemMillis()
            delay(intervalMillis)
        }
    }
    return now
}

/** A muscle's name in lower case, for use inside a sentence ("Pairs with triceps"). */
@Composable
fun muscleLabel(muscle: Muscle): String = stringResource(
    when (muscle) {
        Muscle.CHEST -> Res.string.muscle_name_chest
        Muscle.LATS -> Res.string.muscle_name_lats
        Muscle.UPPER_BACK -> Res.string.muscle_name_upper_back
        Muscle.LOWER_BACK -> Res.string.muscle_name_lower_back
        Muscle.TRAPS -> Res.string.muscle_name_traps
        Muscle.FRONT_DELTS -> Res.string.muscle_name_front_delts
        Muscle.SIDE_DELTS -> Res.string.muscle_name_side_delts
        Muscle.REAR_DELTS -> Res.string.muscle_name_rear_delts
        Muscle.BICEPS -> Res.string.muscle_name_biceps
        Muscle.TRICEPS -> Res.string.muscle_name_triceps
        Muscle.FOREARMS -> Res.string.muscle_name_forearms
        Muscle.QUADS -> Res.string.muscle_name_quads
        Muscle.HAMSTRINGS -> Res.string.muscle_name_hamstrings
        Muscle.GLUTES -> Res.string.muscle_name_glutes
        Muscle.CALVES -> Res.string.muscle_name_calves
        Muscle.ADDUCTORS -> Res.string.muscle_name_adductors
        Muscle.ABDUCTORS -> Res.string.muscle_name_abductors
        Muscle.ABS -> Res.string.muscle_name_abs
        Muscle.OBLIQUES -> Res.string.muscle_name_obliques
        Muscle.HIP_FLEXORS -> Res.string.muscle_name_hip_flexors
        Muscle.NECK -> Res.string.muscle_name_neck
    }
)

/** "Last: 3 days ago", "Last: yesterday", "Last: today", or "Never" for a routine never started. */
@Composable
fun lastUsedText(lastUsedAt: Long?, now: Long): String {
    if (lastUsedAt == null) return stringResource(Res.string.routine_never)
    val ago = when (val days = daysAgo(lastUsedAt, now, TimeZone.currentSystemDefault()).toInt()) {
        0 -> stringResource(Res.string.routine_today)
        1 -> stringResource(Res.string.routine_yesterday)
        else -> pluralStringResource(Res.plurals.routine_days_ago, days, days)
    }
    return stringResource(Res.string.routine_last, ago)
}

/** "50%" as the locale writes it, or "<1%" for a muscle with a sliver of the work (the summary's and Home's muscle lines). */
@Composable
fun percentText(percent: Int): String =
    if (percent > 0) localPercent(percent / 100.0) else stringResource(Res.string.summary_muscle_less_than, localPercent(0.01))

/** [fraction] as a whole percentage the way the locale writes it: "50%", "50 %" in Swedish. */
expect fun localPercent(fraction: Double): String

/**
 * "Monday 19 October" ("Måndag 19 oktober" in Swedish) — first letter
 * capitalised, the rest as the locale writes it — with the year added when it
 * is not this year ("Monday 6 March 2023"), which imported history often is.
 */
fun localDate(epochMillis: Long): String = dateText(epochMillis, "EEEE d MMMM", "EEEE d MMMM yyyy")

/**
 * "Thu 22 Oct" ("tors 22 okt" in Swedish), the year added when it is not this
 * year: [localDate] for a list row, where the long weekday left no room for
 * the rest of the line.
 */
fun shortLocalDate(epochMillis: Long): String = dateText(epochMillis, "EEE d MMM", "EEE d MMM yyyy")

/** "1 h 12 min" or "42 min". */
@Composable
fun durationText(millis: Long): String {
    val totalMinutes = (millis.coerceAtLeast(0L) / 60_000L).toInt()
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        stringResource(Res.string.duration_hours_minutes, hours, minutes)
    } else {
        stringResource(Res.string.duration_minutes, minutes)
    }
}

/**
 * The unit every screen shows and takes weights in (Settings → Training),
 * provided by `TungNavRoot` from `WeightUnitSettings`. Display only: the
 * screens hand kilograms to the commands whatever it is.
 */
val LocalWeightUnit = compositionLocalOf { WeightUnit.KG }

/** [kg] in [unit] as the locale writes a weight: "82,5" in Swedish. */
fun localWeight(kg: Double, unit: WeightUnit): String = formatWeightIn(kg, unit, decimalSeparator())

/** [kg] in the screens' unit ([LocalWeightUnit]) as the locale writes a weight. */
@Composable
fun localWeight(kg: Double): String = localWeight(kg, LocalWeightUnit.current)

/** A volume of [kg] in [unit], whole, with the locale's grouping: 12 450. */
fun localVolume(kg: Double, unit: WeightUnit): String = localWholeNumber(kgToUnit(kg, unit))

/** A volume of [kg] in the screens' unit ([LocalWeightUnit]). */
@Composable
fun localVolume(kg: Double): String = localVolume(kg, LocalWeightUnit.current)

/** [kg] when the screens show kilograms, [lb] when pounds: the strings that name the unit come in pairs. */
@Composable
fun byUnit(kg: StringResource, lb: StringResource): StringResource =
    if (LocalWeightUnit.current == WeightUnit.LB) lb else kg

/** [byUnit] for plurals. */
@Composable
fun byUnit(kg: PluralStringResource, lb: PluralStringResource): PluralStringResource =
    if (LocalWeightUnit.current == WeightUnit.LB) lb else kg

/** "kg" or "lb": the unit's symbol, after a number. */
@Composable
fun weightUnitSymbol(): String = stringResource(byUnit(Res.string.workout_unit_kg, Res.string.workout_unit_lb))

/** "Monday" for the day [epochMillis] falls on in the device's zone, capitalised. */
fun localWeekday(epochMillis: Long): String =
    weekdayName(dateOf(epochMillis, TimeZone.currentSystemDefault()).dayOfWeek.isoDayNumber, WeekdayStyle.FULL)

/** A running clock: "4:07" or "1:12:30". */
fun clockText(millis: Long): String {
    val totalSeconds = millis.coerceAtLeast(0L) / 1000L
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    fun two(n: Long) = n.toString().padStart(2, '0')
    return if (h > 0) "$h:${two(m)}:${two(s)}" else "$m:${two(s)}"
}

@Composable
fun muscleGroupLabel(group: MuscleGroup): String = stringResource(
    when (group) {
        MuscleGroup.CHEST -> Res.string.muscle_chest
        MuscleGroup.BACK -> Res.string.muscle_back
        MuscleGroup.SHOULDERS -> Res.string.muscle_shoulders
        MuscleGroup.BICEPS -> Res.string.muscle_biceps
        MuscleGroup.TRICEPS -> Res.string.muscle_triceps
        MuscleGroup.LEGS -> Res.string.muscle_legs
        MuscleGroup.GLUTES -> Res.string.muscle_glutes
        MuscleGroup.CORE -> Res.string.muscle_core
        MuscleGroup.FULLBODY -> Res.string.muscle_fullbody
    }
)

@Composable
fun equipmentLabel(equipment: Equipment): String = stringResource(
    when (equipment) {
        Equipment.BARBELL -> Res.string.equipment_barbell
        Equipment.EZ_BAR -> Res.string.equipment_ez_bar
        Equipment.DUMBBELL -> Res.string.equipment_dumbbell
        Equipment.KETTLEBELL -> Res.string.equipment_kettlebell
        Equipment.MACHINE -> Res.string.equipment_machine
        Equipment.CABLE -> Res.string.equipment_cable
        Equipment.BAND -> Res.string.equipment_band
        Equipment.BODYWEIGHT -> Res.string.equipment_bodyweight
        Equipment.MEDICINE_BALL -> Res.string.equipment_medicine_ball
        Equipment.EXERCISE_BALL -> Res.string.equipment_exercise_ball
        Equipment.OTHER -> Res.string.equipment_other
    }
)

/** "6 March 2023": a date with its year, for ranges such as an import's. */
fun localDateWithYear(epochMillis: Long): String = dateText(epochMillis, "d MMMM yyyy", "d MMMM yyyy")

/**
 * The host of [url] ("ntfy.sh" of `https://ntfy.sh/up…`, `[::1]` for an IPv6
 * literal), or null when it has none: what a screen shows of an address
 * whose path may be a secret.
 */
fun urlHost(url: String): String? {
    val authority = url.substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfterLast('@')
    val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
    return host.takeIf { it.isNotEmpty() && it != "]" }
}
