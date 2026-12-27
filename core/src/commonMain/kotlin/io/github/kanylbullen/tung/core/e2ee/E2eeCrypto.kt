package io.github.kanylbullen.tung.core.e2ee

import dev.whyoleg.cryptography.BinarySize.Companion.bits
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.CryptographyProviderApi
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.HKDF
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom

/** The recovery key is 16 random bytes, shown as 26 Crockford Base32 characters plus a check character. */
const val RECOVERY_KEY_BYTES: Int = 16
const val KEY_ID_BYTES: Int = 16
const val NONCE_BYTES: Int = 12
const val ROW_KEY_BYTES: Int = 32
const val E2EE_VERSION: Int = 1

private const val KEY_DERIVATION_SALT = "tung-e2ee-v1"
private const val KEY_DERIVATION_INFO = "row-key"
private const val KEY_ID_DOMAIN = "tung-e2ee-key-id-v1"
private const val CHECK_DOMAIN = "tung-e2ee-check-v1"

/** An encrypted check value as `GET /me` and sign-in carry it: base64url without padding. */
data class E2eeCheck(val nonce: String, val ciphertext: String)

class E2eeDecryptException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The account's key material: the recovery key, its public `key_id` and the derived row key. */
class E2eeKey private constructor(
    recoveryKey: ByteArray,
    val keyId: String,
    val rowKey: ByteArray,
) {
    val recoveryKey: ByteArray = recoveryKey.copyOf()

    companion object {
        fun fromRecoveryKey(recoveryKey: ByteArray): E2eeKey {
            require(recoveryKey.size == RECOVERY_KEY_BYTES) { "The recovery key must be $RECOVERY_KEY_BYTES bytes" }
            return E2eeKey(
                recoveryKey = recoveryKey,
                keyId = E2eeCrypto.keyId(recoveryKey),
                rowKey = E2eeCrypto.deriveRowKey(recoveryKey),
            )
        }
    }
}

/**
 * The cryptography of docs/e2ee-plan.md, version 1: Crockford Base32 recovery
 * keys, HKDF-SHA256, AES-256-GCM and the length-prefixed AAD (all shared by
 * every client and covered by test vectors).
 */
@OptIn(CryptographyProviderApi::class, DelicateCryptographyApi::class)
object E2eeCrypto {
    private val provider: CryptographyProvider = CryptographyProvider.Default

    fun randomBytes(size: Int): ByteArray = CryptographyRandom.nextBytes(size)

    fun deriveRowKey(recoveryKey: ByteArray): ByteArray {
        require(recoveryKey.size == RECOVERY_KEY_BYTES) { "The recovery key must be $RECOVERY_KEY_BYTES bytes" }
        val derivation = provider.get(HKDF).secretDerivation(
            digest = SHA256,
            outputSize = (ROW_KEY_BYTES * 8).bits,
            salt = KEY_DERIVATION_SALT.encodeToByteArray(),
            info = KEY_DERIVATION_INFO.encodeToByteArray(),
        )
        return derivation.deriveSecretToByteArrayBlocking(recoveryKey)
    }

    fun keyId(recoveryKey: ByteArray): String {
        require(recoveryKey.size == RECOVERY_KEY_BYTES) { "The recovery key must be $RECOVERY_KEY_BYTES bytes" }
        return Base64Url.encode(
            sha256(KEY_ID_DOMAIN.encodeToByteArray() + recoveryKey).copyOfRange(0, KEY_ID_BYTES),
        )
    }

    fun createCheckValue(rowKey: ByteArray, nonce: ByteArray = randomBytes(NONCE_BYTES)): E2eeCheck {
        require(nonce.size == NONCE_BYTES) { "The nonce must be $NONCE_BYTES bytes" }
        val ciphertext = cipher(rowKey).encryptWithIvBlocking(nonce, CHECK_DOMAIN.encodeToByteArray(), null)
        return E2eeCheck(Base64Url.encode(nonce), Base64Url.encode(ciphertext))
    }

    fun verifyCheckValue(rowKey: ByteArray, check: E2eeCheck): Boolean {
        return try {
            val nonce = Base64Url.decode(check.nonce)
            val ciphertext = Base64Url.decode(check.ciphertext)
            if (nonce.size != NONCE_BYTES) return false
            cipher(rowKey).decryptWithIvBlocking(nonce, ciphertext, null)
                .contentEquals(CHECK_DOMAIN.encodeToByteArray())
        } catch (_: Throwable) {
            false
        }
    }

    fun encryptRow(
        rowKey: ByteArray,
        keyId: String,
        userId: String,
        tableName: String,
        id: String,
        updatedAt: Long,
        deletedAt: Long?,
        plaintext: ByteArray,
        nonce: ByteArray = randomBytes(NONCE_BYTES),
    ): String {
        require(nonce.size == NONCE_BYTES) { "The nonce must be $NONCE_BYTES bytes" }
        val aad = rowAad(E2EE_VERSION, keyId, userId, tableName, id, updatedAt, deletedAt)
        val ciphertext = cipher(rowKey).encryptWithIvBlocking(nonce, plaintext, aad)
        val out = ByteArray(1 + NONCE_BYTES + ciphertext.size)
        out[0] = E2EE_VERSION.toByte()
        nonce.copyInto(out, 1)
        ciphertext.copyInto(out, 1 + NONCE_BYTES)
        return Base64Url.encode(out)
    }

    fun decryptRow(
        rowKey: ByteArray,
        keyId: String,
        userId: String,
        tableName: String,
        id: String,
        updatedAt: Long,
        deletedAt: Long?,
        enc: String,
    ): ByteArray {
        val raw = try {
            Base64Url.decode(enc)
        } catch (e: Throwable) {
            throw E2eeDecryptException("The encrypted row is not valid base64url", e)
        }
        if (raw.size < 1 + NONCE_BYTES + 16) throw E2eeDecryptException("The encrypted row is too short")
        val version = raw[0].toInt() and 0xFF
        if (version != E2EE_VERSION) throw E2eeDecryptException("Unsupported encryption format version $version")
        val nonce = raw.copyOfRange(1, 1 + NONCE_BYTES)
        val ciphertext = raw.copyOfRange(1 + NONCE_BYTES, raw.size)
        val aad = rowAad(version, keyId, userId, tableName, id, updatedAt, deletedAt)
        return try {
            cipher(rowKey).decryptWithIvBlocking(nonce, ciphertext, aad)
        } catch (e: Throwable) {
            throw E2eeDecryptException("The encrypted row could not be decrypted or authenticated", e)
        }
    }

    /**
     * `version || key_id || user_id || table_name || id || updated_at || deleted_at`.
     * Variable-length UTF-8 fields carry a 2-byte big-endian length; `updated_at`
     * is 8-byte big-endian; `deleted_at` is a 0/1 byte followed by 8 bytes.
     */
    fun rowAad(
        version: Int,
        keyId: String,
        userId: String,
        tableName: String,
        id: String,
        updatedAt: Long,
        deletedAt: Long?,
    ): ByteArray {
        val out = ArrayList<Byte>(1 + 2 + keyId.length + 2 + userId.length + 2 + tableName.length + 2 + id.length + 8 + 9)
        out += version.toByte()
        fun putField(value: String) {
            val bytes = value.encodeToByteArray()
            require(bytes.size <= 0xFFFF) { "AAD field is too long" }
            out += ((bytes.size ushr 8) and 0xFF).toByte()
            out += (bytes.size and 0xFF).toByte()
            bytes.forEach { out += it }
        }
        fun putLong(value: Long) {
            for (shift in 56 downTo 0 step 8) out += ((value ushr shift) and 0xFF).toByte()
        }
        putField(keyId)
        putField(userId)
        putField(tableName)
        putField(id)
        putLong(updatedAt)
        if (deletedAt == null) {
            out += 0.toByte()
        } else {
            out += 1.toByte()
            putLong(deletedAt)
        }
        return out.toByteArray()
    }

    internal fun sha256(data: ByteArray): ByteArray =
        provider.get(SHA256).hasher().hashBlocking(data)

    private fun cipher(rowKey: ByteArray): AES.IvAuthenticatedCipher {
        require(rowKey.size == ROW_KEY_BYTES) { "The row key must be $ROW_KEY_BYTES bytes" }
        val key = provider.get(AES.GCM).keyDecoder().decodeFromByteArrayBlocking(AES.Key.Format.RAW, rowKey)
        return key.cipher()
    }
}

/** Crockford Base32 recovery keys as specified in docs/e2ee-plan.md ("Stage 1 spec"). */
object RecoveryKey {
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private const val BODY_LENGTH = 26
    private const val CODE_LENGTH = BODY_LENGTH + 1

    fun generate(): ByteArray = E2eeCrypto.randomBytes(RECOVERY_KEY_BYTES)

    /** The 27-character canonical code: 26 Base32 characters plus the check character. */
    fun encode(key: ByteArray): String {
        require(key.size == RECOVERY_KEY_BYTES) { "The recovery key must be $RECOVERY_KEY_BYTES bytes" }
        return base32Encode(key) + checkChar(key)
    }

    /** The 16 key bytes, or null when [input] is malformed or its check character is wrong. */
    fun decode(input: String): ByteArray? {
        val text = normalize(input)
        if (text.length != CODE_LENGTH) return null
        if (text.any { it !in ALPHABET }) return null
        val body = text.substring(0, BODY_LENGTH)
        val key = base32Decode(body) ?: return null
        if (key.size != RECOVERY_KEY_BYTES) return null
        if (text.last() != checkChar(key)) return null
        return key
    }

    fun checkChar(key: ByteArray): Char {
        require(key.size == RECOVERY_KEY_BYTES) { "The recovery key must be $RECOVERY_KEY_BYTES bytes" }
        val hash = E2eeCrypto.sha256("tung-e2ee-check-v1".encodeToByteArray() + key)
        return ALPHABET[(hash[0].toInt() and 0xFF) ushr 3]
    }

    private fun normalize(input: String): String = buildString(input.length) {
        for (raw in input) {
            when (raw) {
                ' ', '-', '\t', '\n', '\r' -> Unit
                else -> {
                    val c = raw.uppercaseChar()
                    append(
                        when (c) {
                            'O' -> '0'
                            'I', 'L' -> '1'
                            else -> c
                        },
                    )
                }
            }
        }
    }

    private fun base32Encode(bytes: ByteArray): String {
        val out = StringBuilder(BODY_LENGTH)
        var buffer = 0
        var bits = 0
        for (byte in bytes) {
            buffer = (buffer shl 8) or (byte.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                bits -= 5
                out.append(ALPHABET[(buffer ushr bits) and 31])
            }
        }
        if (bits > 0) out.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return out.toString()
    }

    private fun base32Decode(text: String): ByteArray? {
        val out = ArrayList<Byte>(RECOVERY_KEY_BYTES)
        var buffer = 0
        var bits = 0
        for (c in text) {
            val value = ALPHABET.indexOf(c)
            if (value < 0) return null
            buffer = (buffer shl 5) or value
            bits += 5
            while (bits >= 8) {
                bits -= 8
                out += ((buffer ushr bits) and 0xFF).toByte()
            }
        }
        if (out.size != RECOVERY_KEY_BYTES) return null
        if (bits > 0 && (buffer and ((1 shl bits) - 1)) != 0) return null
        return out.toByteArray()
    }
}

internal object Base64Url {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(bytes: ByteArray): String {
        val out = StringBuilder((bytes.size * 4 + 2) / 3)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i++].toInt() and 0xFF
            val b1 = if (i < bytes.size) bytes[i++].toInt() and 0xFF else -1
            val b2 = if (i < bytes.size) bytes[i++].toInt() and 0xFF else -1
            out.append(ALPHABET[b0 ushr 2])
            out.append(ALPHABET[((b0 and 3) shl 4) or (if (b1 >= 0) b1 ushr 4 else 0)])
            if (b1 >= 0) out.append(ALPHABET[((b1 and 0x0F) shl 2) or (if (b2 >= 0) b2 ushr 6 else 0)])
            if (b2 >= 0) out.append(ALPHABET[b2 and 0x3F])
        }
        return out.toString()
    }

    fun decode(text: String): ByteArray {
        if (text.length % 4 == 1) throw IllegalArgumentException("Invalid base64url length")
        val out = ArrayList<Byte>((text.length * 3) / 4)
        var buffer = 0
        var bits = 0
        for (c in text) {
            val value = ALPHABET.indexOf(c)
            if (value < 0) throw IllegalArgumentException("Invalid base64url character")
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out += ((buffer ushr bits) and 0xFF).toByte()
            }
        }
        if (bits > 0 && (buffer and ((1 shl bits) - 1)) != 0) {
            throw IllegalArgumentException("Non-canonical base64url padding")
        }
        return out.toByteArray()
    }
}
