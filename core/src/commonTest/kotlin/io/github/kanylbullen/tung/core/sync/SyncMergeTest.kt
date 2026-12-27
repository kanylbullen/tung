package io.github.kanylbullen.tung.core.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SyncMergeTest {

    private fun workout(
        updatedAt: Long,
        note: String? = null,
        startedBy: String? = null,
        avgHeartRate: Int? = null,
        maxHeartRate: Int? = null,
        activeCalories: Int? = null,
        healthConnectId: String? = null,
        importSource: String? = null,
        importBatchId: String? = null,
        deletedAt: Long? = null,
    ) = SyncWorkout(
        id = "w",
        startedAt = 1,
        endedAt = null,
        note = note,
        routineId = null,
        programDayId = null,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        startedBy = startedBy,
        avgHeartRate = avgHeartRate,
        maxHeartRate = maxHeartRate,
        activeCalories = activeCalories,
        healthConnectId = healthConnectId,
        importSource = importSource,
        importBatchId = importBatchId,
    )

    private fun assertAllKept(row: SyncWorkout) {
        assertEquals("phone", row.startedBy)
        assertEquals(120, row.avgHeartRate)
        assertEquals(160, row.maxHeartRate)
        assertEquals(300, row.activeCalories)
        assertEquals("hc-1", row.healthConnectId)
        assertEquals("jefit", row.importSource)
        assertEquals("batch-1", row.importBatchId)
    }

    @Test
    fun twoDevicesKeepEveryKeepWhenNullField() {
        // Device A has all seven values; device B syncs a newer edit with nulls for them.
        val onDeviceA = workout(
            10, note = "old", startedBy = "phone", avgHeartRate = 120, maxHeartRate = 160,
            activeCalories = 300, healthConnectId = "hc-1", importSource = "jefit", importBatchId = "batch-1",
        )
        val fromDeviceB = workout(20, note = "edited on B")

        // A applies B's newer row: the local values survive and A writes the correction dirty at 21.
        val correction = keepWhenNullCorrection(fromDeviceB, onDeviceA)
        assertNotNull(correction)
        assertEquals(21, correction.updatedAt)
        assertAllKept(correction)

        // B and a fresh device receive the correction and keep the values too.
        val onDeviceB = correction.fillKeepWhenNull(null)
        val onFreshDevice = correction
        assertAllKept(onDeviceB)
        assertAllKept(onFreshDevice)
        assertEquals("edited on B", onDeviceB.note)

        // Before encrypting a newer local edit, the client fills nulls from its local row.
        val outgoing = workout(30, note = "again").fillKeepWhenNull(onDeviceA)
        assertAllKept(outgoing)
    }

    @Test
    fun aNullWithoutLocalValueNeedsNoCorrection() {
        assertNull(keepWhenNullCorrection(workout(20), workout(10)))
        assertNull(keepWhenNullCorrection(workout(20, deletedAt = 20), workout(10, startedBy = "phone")))
    }

    @Test
    fun twoDevicesResolveConcurrentActiveProgramsTheSameWay() {
        val a = SyncProgram("a", "Upper/lower", "fixed", true, 1_000)
        val b = SyncProgram("b", "Full body", "rotating", true, 1_000)

        // Same rows on both devices -> the lowest id wins the tie and both compute b inactive at 1001.
        val correctionsA = activeProgramCorrections(listOf(a, b))
        val correctionsB = activeProgramCorrections(listOf(b, a))
        assertEquals(correctionsA, correctionsB)
        assertEquals(listOf("b"), correctionsA.map { it.id })
        assertEquals(false, correctionsA.single().isActive)
        assertEquals(1_001, correctionsA.single().updatedAt)

        val after = listOf(a, b).map { row -> correctionsA.firstOrNull { it.id == row.id } ?: row }
        assertEquals(listOf("a"), after.filter { it.deletedAt == null && it.isActive == true }.map { it.id })

        // A newer activation wins over an older one regardless of id.
        val c = SyncProgram("a", "Old plan", "fixed", true, 1_000)
        val d = SyncProgram("z", "New plan", "fixed", true, 2_000)
        val corrections = activeProgramCorrections(listOf(c, d))
        assertEquals(listOf("a"), corrections.map { it.id })
        assertEquals(1_001, corrections.single().updatedAt)
    }
}
