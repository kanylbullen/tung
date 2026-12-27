package io.github.kanylbullen.tung.server

import io.github.kanylbullen.tung.core.sync.SyncChanges
import io.github.kanylbullen.tung.core.sync.validateSyncRows

private const val MAX_LISTED_PROBLEMS = 50

/**
 * The server's `invalid_rows` 400 around core's [validateSyncRows]: the first
 * [MAX_LISTED_PROBLEMS] problems are named and nothing is written.
 */
fun validateSync(cursor: Long, changes: SyncChanges, catalogueIds: Set<String>) {
    val problems = validateSyncRows(cursor, changes, catalogueIds)
    if (problems.isNotEmpty()) {
        val listed = problems.take(MAX_LISTED_PROBLEMS).joinToString("; ")
        val more = if (problems.size > MAX_LISTED_PROBLEMS) "; and ${problems.size - MAX_LISTED_PROBLEMS} more" else ""
        throw badRequest("Nothing was written. ${problems.size} invalid: $listed$more.", "invalid_rows")
    }
}
