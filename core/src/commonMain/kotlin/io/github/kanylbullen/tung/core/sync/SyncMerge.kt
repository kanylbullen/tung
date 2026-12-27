package io.github.kanylbullen.tung.core.sync

/**
 * The server's `keepWhenNull` rule moves to clients for encrypted accounts
 * (docs/e2ee-plan.md): a newer row whose `started_by`, Health Connect or
 * import field is null keeps the local value, and when a client supplied one
 * it writes the row dirty at `updated_at + 1` so the corrected ciphertext
 * reaches the server and every device converges on the same row.
 */
fun SyncWorkout.fillKeepWhenNull(local: SyncWorkout?): SyncWorkout {
    if (local == null) return this
    return copy(
        startedBy = startedBy ?: local.startedBy,
        avgHeartRate = avgHeartRate ?: local.avgHeartRate,
        maxHeartRate = maxHeartRate ?: local.maxHeartRate,
        activeCalories = activeCalories ?: local.activeCalories,
        healthConnectId = healthConnectId ?: local.healthConnectId,
        importSource = importSource ?: local.importSource,
        importBatchId = importBatchId ?: local.importBatchId,
    )
}

/**
 * The row to write dirty after [incoming] won over [local], or null when it
 * supplied no missing field. A tombstone carries no content and needs no
 * correction. The caller keeps the returned row dirty in its store.
 */
fun keepWhenNullCorrection(incoming: SyncWorkout, local: SyncWorkout?): SyncWorkout? {
    if (local == null || incoming.deletedAt != null) return null
    val missing = incoming.startedBy == null && local.startedBy != null ||
        incoming.avgHeartRate == null && local.avgHeartRate != null ||
        incoming.maxHeartRate == null && local.maxHeartRate != null ||
        incoming.activeCalories == null && local.activeCalories != null ||
        incoming.healthConnectId == null && local.healthConnectId != null ||
        incoming.importSource == null && local.importSource != null ||
        incoming.importBatchId == null && local.importBatchId != null
    if (!missing) return null
    return incoming.fillKeepWhenNull(local).copy(updatedAt = incoming.updatedAt + 1, enc = null)
}

/**
 * At most one live active program, computed identically on every device
 * after a response is applied: the newest `updated_at` wins, a tie goes to
 * the lowest id, and the others are returned as dirty corrections with
 * `is_active = false` and `updated_at + 1`.
 */
fun activeProgramCorrections(programs: List<SyncProgram>): List<SyncProgram> {
    val active = programs.filter { it.deletedAt == null && it.isActive == true }
    if (active.size <= 1) return emptyList()
    val winner = active.sortedWith(compareByDescending<SyncProgram> { it.updatedAt }.thenBy { it.id }).first()
    return active.filter { it.id != winner.id }
        .sortedBy { it.id }
        .map { it.copy(isActive = false, updatedAt = it.updatedAt + 1, enc = null) }
}
