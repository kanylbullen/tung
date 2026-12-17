package io.github.kanylbullen.tung.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WeightUnitTest {

    @Test
    fun keysRoundTripAndAnUnknownOneIsKilograms() {
        WeightUnit.entries.forEach { assertEquals(it, WeightUnit.fromKey(it.key)) }
        assertEquals(WeightUnit.KG, WeightUnit.fromKey(null))
        assertEquals(WeightUnit.KG, WeightUnit.fromKey("stone"))
    }

    @Test
    fun kilogramsAreUntouched() {
        assertEquals(82.5, kgToUnit(82.5, WeightUnit.KG))
        assertEquals(82.5, unitToKg(82.5, WeightUnit.KG))
        assertEquals("82,5", formatWeightIn(82.5, WeightUnit.KG))
    }

    @Test
    fun poundsConvertWithTheExactFactor() {
        assertEquals(102.058283, unitToKg(225.0, WeightUnit.LB))
        assertEquals("220,46", formatWeightIn(100.0, WeightUnit.LB))
        assertEquals("220.46", formatWeightIn(100.0, WeightUnit.LB, '.'))
        assertEquals("0", formatWeightIn(0.0, WeightUnit.LB))
    }

    @Test
    fun aWeightTypedInPoundsReadsBackAsTyped() {
        var lb = 0.0
        while (lb <= 1100.0) {
            val text = formatWeight(lb)
            val kg = parseWeightToKg(text, WeightUnit.LB)!!
            assertEquals(text, formatWeightIn(kg, WeightUnit.LB), "$lb lb")
            lb += 1.25
        }
    }

    @Test
    fun anUnchangedSheetKeepsTheStoredKilograms() {
        assertEquals(82.5, parseWeightToKg("181,88", WeightUnit.LB, currentKg = 82.5))
        assertEquals(82.5, parseWeightToKg("82,5", WeightUnit.KG, currentKg = 82.5))
        assertEquals(unitToKg(185.0, WeightUnit.LB), parseWeightToKg("185", WeightUnit.LB, currentKg = 82.5))
        assertNull(parseWeightToKg("abc", WeightUnit.LB, currentKg = 82.5))
    }

    @Test
    fun theLimitIsTheSameWeightInEitherUnit() {
        assertEquals(2202.42, maxWeightIn(WeightUnit.LB))
        assertEquals(2202.4, parseWeight("2202,4", WeightUnit.LB))
        assertNull(parseWeight("2202,43", WeightUnit.LB))
        // The heaviest stored weight opens a sheet that takes it back unchanged.
        assertEquals("2202,42", formatWeightIn(MAX_WEIGHT_KG, WeightUnit.LB))
        assertEquals(MAX_WEIGHT_KG, parseWeightToKg("2202,42", WeightUnit.LB, currentKg = MAX_WEIGHT_KG))
        assertEquals(true, parseWeightToKg("2202,42", WeightUnit.LB)!! <= MAX_WEIGHT_KG)
        assertNull(parseWeight("1000", WeightUnit.KG))
        assertEquals(1000.0, parseWeight("1000", WeightUnit.LB))
        val kg = parseWeightToKg("2202,4", WeightUnit.LB)!!
        assertEquals(true, kg <= MAX_WEIGHT_KG)
    }

    @Test
    fun poundsStepInTwoAndAHalfThenFive() {
        val scale = weightRulerFor(Equipment.BARBELL, WeightUnit.LB)
        assertEquals(LB_WEIGHT_RULER, scale)
        assertEquals(47.5, stepWeight(45.0, 1, scale, WeightUnit.LB))
        assertEquals(55.0, stepWeight(50.0, 1, scale, WeightUnit.LB))
        assertEquals(47.5, stepWeight(50.0, -1, scale, WeightUnit.LB))
        assertEquals(135.0, stepWeight(132.0, 1, scale, WeightUnit.LB))
        assertEquals(2.5, scale.stepAt(45.0))
        assertEquals(5.0, scale.stepAt(50.0))
        assertEquals(2.5, scale.stepBelow(50.0))
        assertEquals(1100.0, scale.max)
        assertEquals(2202.42, stepWeight(2200.0, 1, scale, WeightUnit.LB))
        assertEquals(230.0, scale.jumpTarget(226.0, toward = 225.0))
    }

    @Test
    fun aDumbbellInPoundsStepsByOneBelowTwenty() {
        val scale = weightRulerFor(Equipment.DUMBBELL, WeightUnit.LB)
        assertEquals(LB_DUMBBELL_WEIGHT_RULER, scale)
        assertEquals(13.0, stepWeight(12.0, 1, scale, WeightUnit.LB))
        assertEquals(22.5, stepWeight(20.0, 1, scale, WeightUnit.LB))
        assertEquals(19.0, stepWeight(20.0, -1, scale, WeightUnit.LB))
        assertEquals(DUMBBELL_WEIGHT_RULER, weightRulerFor(Equipment.DUMBBELL, WeightUnit.KG))
    }
}
