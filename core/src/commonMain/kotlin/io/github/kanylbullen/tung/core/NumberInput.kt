package io.github.kanylbullen.tung.core

import kotlin.math.abs
import kotlin.math.roundToLong

const val MAX_WEIGHT_KG = 999.0
const val MAX_REPS = 999

/**
 * Parses a weight typed by a person in [unit]: both "82,5" and "82.5" mean
 * 82.5. Blank, negative, non-numeric and absurdly large input (over
 * [maxWeightIn] the unit) give null. The value stays in [unit]: [unitToKg]
 * or [parseWeightToKg] makes the kilograms to store.
 */
fun parseWeight(input: String, unit: WeightUnit = WeightUnit.KG): Double? {
    val text = input.trim().replace(',', '.')
    if (text.isEmpty()) return null
    val value = text.toDoubleOrNull() ?: return null
    if (value.isNaN() || value.isInfinite() || value < 0.0 || value > maxWeightIn(unit)) return null
    return roundToHundredths(value)
}

/** Whole, non-negative reps. "8.5" is not a rep count. */
fun parseReps(input: String): Int? {
    val text = input.trim()
    if (text.isEmpty()) return null
    val value = text.toIntOrNull() ?: return null
    return value.takeIf { it in 0..MAX_REPS }
}

/**
 * [steps] presses of −/+ on a weight in [unit], along [scale]'s grid. The
 * default, [WEIGHT_RULER]: 1 kg below 30 kg, 2.5 kg from 30 up (29 → 30 →
 * 32.5 and back); a dumbbell's ([weightRulerFor]) has 0.5 kg below 20 kg
 * first; in pounds [LB_WEIGHT_RULER]. An off-grid value goes to the next
 * point on the grid. Never below zero or above [maxWeightIn] the unit.
 */
fun stepWeight(current: Double, steps: Int, scale: RulerScale = WEIGHT_RULER, unit: WeightUnit = WeightUnit.KG): Double {
    var value = current
    repeat(abs(steps)) { value = if (steps > 0) scale.stepUp(value) else scale.stepDown(value) }
    return roundToHundredths(value.coerceIn(0.0, maxWeightIn(unit)))
}

fun stepReps(current: Int, steps: Int): Int = (current + steps).coerceIn(0, MAX_REPS)

/** 80.0 → "80", 82.5 → "82,5" (with a Swedish separator), 1.25 → "1,25". */
fun formatWeight(kg: Double, decimalSeparator: Char = ','): String {
    val hundredths = (kg * 100).roundToLong()
    val whole = hundredths / 100
    val fraction = hundredths % 100
    return when {
        fraction == 0L -> whole.toString()
        fraction % 10 == 0L -> "$whole$decimalSeparator${fraction / 10}"
        else -> "$whole$decimalSeparator${fraction.toString().padStart(2, '0')}"
    }
}

internal fun roundToHundredths(value: Double): Double = (value * 100).roundToLong() / 100.0
