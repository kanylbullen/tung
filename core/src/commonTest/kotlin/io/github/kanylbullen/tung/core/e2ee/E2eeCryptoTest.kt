package io.github.kanylbullen.tung.core.e2ee

import io.github.kanylbullen.tung.core.sync.SYNC_MAX_ROWS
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
import io.github.kanylbullen.tung.core.sync.SyncTransport
import io.github.kanylbullen.tung.core.sync.SyncWorkout
import io.github.kanylbullen.tung.core.sync.SyncWorkoutExercise
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class E2eeCryptoTest {

    private val recoveryKey = ByteArray(RECOVERY_KEY_BYTES) { it.toByte() }
    private val key = E2eeKey.fromRecoveryKey(recoveryKey)
    private val userId = "user-1"
    private val table = "sets"
    private val id = "s-1"
    private val updatedAt = 1_700_000_000_000L
    private val nonce = ByteArray(NONCE_BYTES) { it.toByte() }
    private val checkNonce = ByteArray(NONCE_BYTES) { (16 + it).toByte() }

    private fun ByteArray.hex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    @Test
    fun recoveryKeyVector() {
        assertEquals("000G40R40M30E209185GR38E1WM", RecoveryKey.encode(recoveryKey))
        assertEquals('M', RecoveryKey.checkChar(recoveryKey))
        assertContentEquals(recoveryKey, RecoveryKey.decode("000G40R40M30E209185GR38E1WM"))
        assertContentEquals(recoveryKey, RecoveryKey.decode("000g 40r4-0m30 e209 185g r38e 1wm"))
        assertNull(RecoveryKey.decode("000G40R40M30E209185GR38E1WN"))
        assertNull(RecoveryKey.decode("short"))
        val generated = RecoveryKey.generate()
        assertEquals(RECOVERY_KEY_BYTES, generated.size)
        assertContentEquals(generated, RecoveryKey.decode(RecoveryKey.encode(generated)))
    }

    @Test
    fun keyDerivationAndCheckVector() {
        assertEquals("Xgok-BIMyQN0k4fdCMxokw", key.keyId)
        assertEquals("c52487ee4a26bf547d7ff028802d10e43a5d890ae1e195407f6f189c0054c22a", key.rowKey.hex())
        val check = E2eeCrypto.createCheckValue(key.rowKey, checkNonce)
        assertEquals("EBESExQVFhcYGRob", check.nonce)
        assertEquals("pzts40uZskOZtu5P8TPFI48EyRS4vwj-IDdckcM5R5Jqrg", check.ciphertext)
        assertTrue(E2eeCrypto.verifyCheckValue(key.rowKey, check))
        assertFalse(E2eeCrypto.verifyCheckValue(key.rowKey, check.copy(ciphertext = "AAAA")))
    }

    @Test
    fun rowEncryptionVector() {
        val aad = E2eeCrypto.rowAad(1, key.keyId, userId, table, id, updatedAt, null)
        assertEquals(
            "01001658676f6b2d42494d79514e306b346664434d786f6b770006757365722d310004736574730003732d310000018bcfe5680000",
            aad.hex(),
        )
        val plaintext = "{\"position\":0}".encodeToByteArray()
        val enc = E2eeCrypto.encryptRow(key.rowKey, key.keyId, userId, table, id, updatedAt, null, plaintext, nonce)
        assertEquals("AQABAgMEBQYHCAkKC4X0h5sRUN06HD9e1dAq-XWjeoTOsisTD3SOoqnLIQ", enc)
        assertContentEquals(
            plaintext,
            E2eeCrypto.decryptRow(key.rowKey, key.keyId, userId, table, id, updatedAt, null, enc),
        )
        assertFailsWith<E2eeDecryptException> {
            E2eeCrypto.decryptRow(key.rowKey, key.keyId, userId, "workouts", id, updatedAt, null, enc)
        }
        assertFailsWith<E2eeDecryptException> {
            E2eeCrypto.decryptRow(key.rowKey, key.keyId, userId, table, id, updatedAt, null, enc.dropLast(1) + "A")
        }
    }

    @Test
    fun tombstoneVector() {
        val deletedAt = updatedAt + 1_000
        val aad = E2eeCrypto.rowAad(1, key.keyId, userId, table, id, updatedAt, deletedAt)
        assertEquals(
            "01001658676f6b2d42494d79514e306b346664434d786f6b770006757365722d310004736574730003732d310000018bcfe56800010000018bcfe56be8",
            aad.hex(),
        )
        val tombNonce = ByteArray(NONCE_BYTES) { (32 + it).toByte() }
        val enc = E2eeCrypto.encryptRow(
            key.rowKey, key.keyId, userId, table, id, updatedAt, deletedAt, ByteArray(0), tombNonce,
        )
        assertEquals("ASAhIiMkJSYnKCkqK7I512mExq8UUlY0RFQ1Y-M", enc)
        assertContentEquals(
            ByteArray(0),
            E2eeCrypto.decryptRow(key.rowKey, key.keyId, userId, table, id, updatedAt, deletedAt, enc),
        )
    }

    @Test
    fun codecEncryptsOnlyContentAndRoundTripsEveryTable() {
        val changes = SyncChanges(
            exercises = listOf(SyncExercise("e", "bench_press", "Bench press", "chest", "barbell", false, 90, 1)),
            workouts = listOf(SyncWorkout("w", 10, 20, "note", "r", "d", 2, null, startedBy = "phone", avgHeartRate = 120)),
            workoutExercises = listOf(SyncWorkoutExercise("we", "w", "e", 0, 3)),
            sets = listOf(SyncSet("s", "we", 0, 80.0, 8, true, 4)),
            routines = listOf(SyncRoutine("r", "Push", 30, 5)),
            routineExercises = listOf(SyncRoutineExercise("re", "r", "e", 0, 3, 8, 6)),
            programs = listOf(SyncProgram("p", "PPL", "fixed", true, 7)),
            programDays = listOf(SyncProgramDay("d", "p", "r", 0, 5, 8)),
        )
        val encrypted = E2eeSyncCodec.encryptChanges(changes, key, userId)
        assertTrue(encrypted.exercises.single().enc != null)
        assertNull(encrypted.exercises.single().name)
        assertNull(encrypted.workouts.single().note)
        assertNull(encrypted.sets.single().weightKg)
        assertNull(encrypted.programDays.single().weekdays)
        assertEquals(changes, E2eeSyncCodec.decryptChanges(encrypted, key, userId))

        val tombstone = SyncChanges(programDays = listOf(SyncProgramDay("d", updatedAt = 10, deletedAt = 10)))
        val encryptedTombstone = E2eeSyncCodec.encryptChanges(tombstone, key, userId)
        assertTrue(encryptedTombstone.programDays.single().enc != null)
        assertEquals(tombstone, E2eeSyncCodec.decryptChanges(encryptedTombstone, key, userId))
    }

    @Test
    fun requestAndResponseRoundTripThroughTransport() = runTest {
        val pushed = SyncChanges(sets = listOf(SyncSet("s", "we", 0, 80.0, 8, true, 4)))
        val answer = SyncChanges(
            workouts = listOf(SyncWorkout("00000000-0000-0000-0000-000000000001", 1, 2, "note", null, null, 3)),
        )
        var captured: SyncRequest? = null
        val inner = SyncTransport { _, _, _, request ->
            captured = request
            SyncReply.Answer(SyncResponse(8, E2eeSyncCodec.encryptChanges(answer, key, userId)))
        }
        val transport = EncryptedSyncTransport(inner, key, userId)
        val reply = transport.post("https://s", "t", "d", SyncRequest(cursor = 7, changes = pushed))
        val sent = captured!!
        assertEquals(key.keyId, sent.keyId)
        assertEquals(7L, sent.cursor)
        assertNull(sent.changes.sets.single().weightKg)
        assertTrue(sent.changes.sets.single().enc != null)
        assertEquals(SyncReply.Answer(SyncResponse(8, answer)), reply)
    }

    @Test
    fun fullEncryptedChunkFitsTheSyncBodyLimit() {
        val sets = List(SYNC_MAX_ROWS) { SyncSet("s$it", "we", it, 80.0, 8, true, 1) }
        val encrypted = E2eeSyncCodec.encryptChanges(SyncChanges(sets = sets), key, userId)
        val bytes = SyncJson.encodeToString(
            SyncRequest.serializer(),
            SyncRequest(cursor = 0, changes = encrypted, keyId = key.keyId),
        ).encodeToByteArray().size
        assertTrue(bytes <= 8 * 1024 * 1024, "an encrypted chunk of $SYNC_MAX_ROWS sets is $bytes bytes")
    }

    @Test
    fun aCorruptRowBecomesAnInvalidFailureNotAnException() = runTest {
        val good = SyncChanges(workouts = listOf(SyncWorkout("w", 1, 2, "note", null, null, 3)))
        val encrypted = E2eeSyncCodec.encryptChanges(good, key, userId)
        val broken = encrypted.copy(workouts = encrypted.workouts.map { it.copy(enc = it.enc!!.dropLast(1) + "A") })
        val transport = EncryptedSyncTransport(
            inner = SyncTransport { _, _, _, _ -> SyncReply.Answer(SyncResponse(5, broken)) },
            key = key,
            userId = userId,
        )
        val reply = transport.post("https://s", "t", "d", SyncRequest())
        assertEquals(SyncReply.Failure(SyncFailure.E2EE_INVALID), reply)
    }
}
