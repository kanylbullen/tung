package io.github.kanylbullen.tung.core.sync

import kotlin.test.Test
import kotlin.test.assertTrue

class SyncValidationTest {

    @Test
    fun validRowsPassAndInvalidOnesAreNamed() {
        val good = SyncChanges(
            workouts = listOf(
                SyncWorkout(
                    "00000000-0000-0000-0000-000000000001",
                    startedAt = 1,
                    endedAt = 2,
                    note = "ok",
                    updatedAt = 3,
                ),
            ),
        )
        assertTrue(validateSyncRows(0, good, emptySet()).isEmpty())

        val bad = SyncChanges(
            sets = listOf(SyncSet("not-a-uuid", "we", 0, 1_000.0, 8, true, 1)),
        )
        val problems = validateSyncRows(0, bad, emptySet())
        assertTrue(problems.any { it.contains("id must be a lower-case UUID") }, problems.toString())
        assertTrue(problems.any { it.contains("weight") }, problems.toString())
    }
}
