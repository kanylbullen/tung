package io.github.kanylbullen.tung.core

import kotlin.math.ceil
import kotlin.math.roundToLong

/**
 * The unit weights are shown and typed in. **Only a display choice:** every
 * weight is stored, synced, sent to the server and passed in commands in
 * kilograms, whatever the unit. Each device keeps its own (not synced).
 */
enum class WeightUnit(val key: String) {
    KG("kg"),
    LB("lb");

    companion object {
        /** An unset or unknown key is kilograms. */
        fun fromKey(key: String?): WeightUnit = entries.firstOrNull { it.key == key } ?: KG
    }
}

/** The international pound, exactly. */
const val KG_PER_LB = 0.45359237

/**
 * The heaviest weight that can be typed in [unit]: [MAX_WEIGHT_KG] in it,
 * rounded up to a hundredth (2 202.42 lb), so the heaviest stored weight
 * (999 kg, shown as "2202,42" lb) still opens a sheet that accepts it.
 * [parseWeightToKg] clamps the kilos to [MAX_WEIGHT_KG].
 */
fun maxWeightIn(unit: WeightUnit): Double = when (unit) {
    WeightUnit.KG -> MAX_WEIGHT_KG
    WeightUnit.LB -> ceil(MAX_WEIGHT_KG / KG_PER_LB * 100) / 100
}

/** [kg] in [unit], unrounded; [formatWeightIn] rounds it for show. */
fun kgToUnit(kg: Double, unit: WeightUnit): Double = when (unit) {
    WeightUnit.KG -> kg
    WeightUnit.LB -> kg / KG_PER_LB
}

/**
 * A weight in [unit] as kilograms to store. Pounds are kept to a millionth of
 * a kilo rather than the hundredth a typed kilo weight gets, so a weight typed
 * in pounds reads back exactly as typed (225 lb is 102.058283 kg, and back
 * 225), never 225.01.
 */
fun unitToKg(value: Double, unit: WeightUnit): Double = when (unit) {
    WeightUnit.KG -> value
    WeightUnit.LB -> (value * KG_PER_LB * 1_000_000).roundToLong() / 1_000_000.0
}

/** [kg] in [unit], rounded to hundredths as it is shown: the value a sheet or the watch's adjust screen starts from. */
fun weightInUnit(kg: Double, unit: WeightUnit): Double = roundToHundredths(kgToUnit(kg, unit))

/** [kg] written in [unit], to hundredths as [formatWeight] writes: 100 kg is "220,46" lb. */
fun formatWeightIn(kg: Double, unit: WeightUnit, decimalSeparator: Char = ','): String =
    formatWeight(kgToUnit(kg, unit), decimalSeparator)

/**
 * The kilograms to store for [text], a weight typed in [unit] ([parseWeight]),
 * or null when it does not parse. When [currentKg] already reads as [text] in
 * this unit, it is kept as it is: confirming a sheet without a change never
 * rewrites 82.5 kg as the 82.4993 kg its "181,88" lb would give.
 */
fun parseWeightToKg(text: String, unit: WeightUnit, currentKg: Double? = null): Double? {
    val value = parseWeight(text, unit) ?: return null
    if (currentKg != null && parseWeight(formatWeightIn(currentKg, unit), unit) == value) return currentKg
    return unitToKg(value, unit).coerceIn(0.0, MAX_WEIGHT_KG)
}
