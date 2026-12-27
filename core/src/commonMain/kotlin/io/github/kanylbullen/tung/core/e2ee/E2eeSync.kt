package io.github.kanylbullen.tung.core.e2ee

import io.github.kanylbullen.tung.core.sync.SyncChanges
import io.github.kanylbullen.tung.core.sync.SyncExercise
import io.github.kanylbullen.tung.core.sync.SyncFailure
import io.github.kanylbullen.tung.core.sync.SyncJson
import io.github.kanylbullen.tung.core.sync.SyncProgram
import io.github.kanylbullen.tung.core.sync.SyncProgramDay
import io.github.kanylbullen.tung.core.sync.SyncReply
import io.github.kanylbullen.tung.core.sync.SyncRequest
import io.github.kanylbullen.tung.core.sync.SyncResponse
import io.github.kanylbullen.tung.core.sync.SyncRoutine
import io.github.kanylbullen.tung.core.sync.SyncRoutineExercise
import io.github.kanylbullen.tung.core.sync.SyncSet
import io.github.kanylbullen.tung.core.sync.SyncTable
import io.github.kanylbullen.tung.core.sync.SyncTransport
import io.github.kanylbullen.tung.core.sync.SyncWorkout
import io.github.kanylbullen.tung.core.sync.SyncWorkoutExercise
import io.github.kanylbullen.tung.core.sync.validateSyncRows
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val OUTER_KEYS = setOf("id", "updated_at", "deleted_at", "enc")

/**
 * Encrypts and decrypts the eight wire row classes for an encrypted account:
 * `enc` is the only content on the wire, and the plaintext JSON holds every
 * field except `id`, `updated_at`, `deleted_at` and `enc` (docs/e2ee-plan.md,
 * "Stage 1 spec"). Tombstones encrypt an empty payload.
 */
object E2eeSyncCodec {

    fun encryptChanges(changes: SyncChanges, key: E2eeKey, userId: String): SyncChanges = SyncChanges(
        exercises = changes.exercises.map { encryptRow(it, SyncExercise.serializer(), key, userId, SyncTable.EXERCISES, it.id, it.updatedAt, it.deletedAt) },
        workouts = changes.workouts.map { encryptRow(it, SyncWorkout.serializer(), key, userId, SyncTable.WORKOUTS, it.id, it.updatedAt, it.deletedAt) },
        workoutExercises = changes.workoutExercises.map { encryptRow(it, SyncWorkoutExercise.serializer(), key, userId, SyncTable.WORKOUT_EXERCISES, it.id, it.updatedAt, it.deletedAt) },
        sets = changes.sets.map { encryptRow(it, SyncSet.serializer(), key, userId, SyncTable.SETS, it.id, it.updatedAt, it.deletedAt) },
        routines = changes.routines.map { encryptRow(it, SyncRoutine.serializer(), key, userId, SyncTable.ROUTINES, it.id, it.updatedAt, it.deletedAt) },
        routineExercises = changes.routineExercises.map { encryptRow(it, SyncRoutineExercise.serializer(), key, userId, SyncTable.ROUTINE_EXERCISES, it.id, it.updatedAt, it.deletedAt) },
        programs = changes.programs.map { encryptRow(it, SyncProgram.serializer(), key, userId, SyncTable.PROGRAMS, it.id, it.updatedAt, it.deletedAt) },
        programDays = changes.programDays.map { encryptRow(it, SyncProgramDay.serializer(), key, userId, SyncTable.PROGRAM_DAYS, it.id, it.updatedAt, it.deletedAt) },
    )

    fun decryptChanges(changes: SyncChanges, key: E2eeKey, userId: String): SyncChanges = SyncChanges(
        exercises = changes.exercises.map { decryptRow(it, SyncExercise.serializer(), key, userId, SyncTable.EXERCISES, it.id, it.updatedAt, it.deletedAt) },
        workouts = changes.workouts.map { decryptRow(it, SyncWorkout.serializer(), key, userId, SyncTable.WORKOUTS, it.id, it.updatedAt, it.deletedAt) },
        workoutExercises = changes.workoutExercises.map { decryptRow(it, SyncWorkoutExercise.serializer(), key, userId, SyncTable.WORKOUT_EXERCISES, it.id, it.updatedAt, it.deletedAt) },
        sets = changes.sets.map { decryptRow(it, SyncSet.serializer(), key, userId, SyncTable.SETS, it.id, it.updatedAt, it.deletedAt) },
        routines = changes.routines.map { decryptRow(it, SyncRoutine.serializer(), key, userId, SyncTable.ROUTINES, it.id, it.updatedAt, it.deletedAt) },
        routineExercises = changes.routineExercises.map { decryptRow(it, SyncRoutineExercise.serializer(), key, userId, SyncTable.ROUTINE_EXERCISES, it.id, it.updatedAt, it.deletedAt) },
        programs = changes.programs.map { decryptRow(it, SyncProgram.serializer(), key, userId, SyncTable.PROGRAMS, it.id, it.updatedAt, it.deletedAt) },
        programDays = changes.programDays.map { decryptRow(it, SyncProgramDay.serializer(), key, userId, SyncTable.PROGRAM_DAYS, it.id, it.updatedAt, it.deletedAt) },
    )

    private fun <T> encryptRow(
        row: T,
        serializer: KSerializer<T>,
        key: E2eeKey,
        userId: String,
        table: SyncTable,
        id: String,
        updatedAt: Long,
        deletedAt: Long?,
    ): T {
        val full = SyncJson.encodeToJsonElement(serializer, row).jsonObject
        val content = JsonObject(full.filterKeys { it !in OUTER_KEYS })
        val plaintext = if (deletedAt != null) {
            ByteArray(0)
        } else {
            SyncJson.encodeToString(JsonObject.serializer(), content).encodeToByteArray()
        }
        val enc = E2eeCrypto.encryptRow(
            rowKey = key.rowKey,
            keyId = key.keyId,
            userId = userId,
            tableName = table.key,
            id = id,
            updatedAt = updatedAt,
            deletedAt = deletedAt,
            plaintext = plaintext,
        )
        val wire = buildJsonObject {
            put("id", JsonPrimitive(id))
            put("updated_at", JsonPrimitive(updatedAt))
            put("deleted_at", if (deletedAt == null) JsonNull else JsonPrimitive(deletedAt))
            put("enc", JsonPrimitive(enc))
        }
        return SyncJson.decodeFromJsonElement(serializer, wire)
    }

    private fun <T> decryptRow(
        row: T,
        serializer: KSerializer<T>,
        key: E2eeKey,
        userId: String,
        table: SyncTable,
        id: String,
        updatedAt: Long,
        deletedAt: Long?,
    ): T {
        val full = SyncJson.encodeToJsonElement(serializer, row).jsonObject
        val encElement = full["enc"]
        if (encElement == null || encElement is JsonNull) {
            throw E2eeDecryptException("An encrypted account returned a row without enc")
        }
        val enc = encElement.jsonPrimitive.content
        val plaintext = E2eeCrypto.decryptRow(
            rowKey = key.rowKey,
            keyId = key.keyId,
            userId = userId,
            tableName = table.key,
            id = id,
            updatedAt = updatedAt,
            deletedAt = deletedAt,
            enc = enc,
        )
        val content = if (deletedAt != null) {
            if (plaintext.isNotEmpty()) throw E2eeDecryptException("A tombstone must carry an empty payload")
            JsonObject(emptyMap())
        } else {
            if (plaintext.isEmpty()) throw E2eeDecryptException("A live encrypted row carried an empty payload")
            val element = try {
                SyncJson.parseToJsonElement(plaintext.decodeToString())
            } catch (e: Throwable) {
                throw E2eeDecryptException("The decrypted row is not valid JSON", e)
            }
            element as? JsonObject ?: throw E2eeDecryptException("The decrypted row is not a JSON object")
        }
        val reconstructed = buildJsonObject {
            content.filterKeys { it !in OUTER_KEYS }.forEach { (name, value) -> put(name, value) }
            put("id", JsonPrimitive(id))
            put("updated_at", JsonPrimitive(updatedAt))
            put("deleted_at", if (deletedAt == null) JsonNull else JsonPrimitive(deletedAt))
            put("enc", JsonNull)
        }
        return try {
            SyncJson.decodeFromJsonElement(serializer, reconstructed)
        } catch (e: Throwable) {
            throw E2eeDecryptException("The decrypted row does not match its table", e)
        }
    }
}

/**
 * `SyncTransport` for an encrypted account: puts `key_id` on every request,
 * encrypts the pushed rows, decrypts and validates the response. A row that
 * fails to decrypt or validate becomes [SyncFailure.E2EE_INVALID], which
 * [io.github.kanylbullen.tung.core.sync.SyncLoop] records without storing the
 * cursor; server statuses (`e2ee_required`, `e2ee_wrong_key`,
 * `e2ee_migrating`) pass through unchanged.
 */
class EncryptedSyncTransport(
    private val inner: SyncTransport,
    private val key: E2eeKey,
    private val userId: String,
    private val catalogueIds: Set<String> = emptySet(),
) : SyncTransport {
    override suspend fun post(baseUrl: String, token: String, deviceId: String, request: SyncRequest): SyncReply {
        val encrypted = try {
            request.copy(
                keyId = key.keyId,
                changes = E2eeSyncCodec.encryptChanges(request.changes, key, userId),
            )
        } catch (_: Throwable) {
            return SyncReply.Failure(SyncFailure.E2EE_INVALID)
        }
        val reply = inner.post(baseUrl, token, deviceId, encrypted)
        if (reply !is SyncReply.Answer) return reply
        return try {
            val decrypted = reply.response.copy(
                changes = E2eeSyncCodec.decryptChanges(reply.response.changes, key, userId),
            )
            val problems = validateSyncRows(decrypted.cursor, decrypted.changes, catalogueIds)
            if (problems.isNotEmpty()) throw E2eeDecryptException("The decrypted rows do not pass validation")
            SyncReply.Answer(decrypted)
        } catch (_: E2eeDecryptException) {
            SyncReply.Failure(SyncFailure.E2EE_INVALID)
        }
    }
}
