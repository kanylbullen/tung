package io.github.kanylbullen.tung.server.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * The nonces that bind a Google ID token to one sign-in on this server
 * (issue #155). A nonce is random, valid for [TTL_MS], signed with a key this
 * process makes at start (so a restart forgets them all, which only means
 * signing in again) and **single use**: [consume] remembers it until it would
 * have expired anyway.
 *
 * The client does not give Google the nonce itself but
 * `core.sync.googleNonceClaim(origin, nonce)`, and the server compares the
 * token's `nonce` claim with the claim for its own origin
 * (`ApplicationCall.publicBaseUrl`), so a token a client got for another
 * server's address never signs in here.
 */
class GoogleNonces(private val clock: () -> Long = System::currentTimeMillis) {
    private val key = SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "HmacSHA256")
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()
    private val used = ConcurrentHashMap<String, Long>()

    /** A fresh nonce and when it expires (epoch millis). */
    fun issue(): Pair<String, Long> {
        val expires = clock() + TTL_MS
        val body = encoder.encodeToString(ByteArray(16).also(random::nextBytes)) + "." + expires
        return (body + "." + sign(body)) to expires
    }

    /** Whether [nonce] was issued by this process and has not expired; it is not used up. */
    fun valid(nonce: String?): Boolean {
        if (nonce == null || nonce.length > MAX_LENGTH) return false
        val body = nonce.substringBeforeLast('.', "")
        val signature = nonce.substringAfterLast('.', "")
        if (body.isEmpty() || signature.isEmpty()) return false
        if (!MessageDigest.isEqual(sign(body).toByteArray(), signature.toByteArray())) return false
        val expires = body.substringAfterLast('.').toLongOrNull() ?: return false
        return expires > clock()
    }

    /** Uses [nonce] up: true once for a [valid] nonce, false when it is not or was already used. */
    fun consume(nonce: String?): Boolean {
        if (!valid(nonce)) return false
        val now = clock()
        used.entries.removeIf { it.value <= now }
        return used.putIfAbsent(nonce!!, nonce.substringBeforeLast('.').substringAfterLast('.').toLong()) == null
    }

    private fun sign(body: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(key) }
        return encoder.encodeToString(mac.doFinal("google-nonce\n$body".toByteArray(Charsets.UTF_8)))
    }

    companion object {
        const val TTL_MS = 10 * 60_000L
        private const val MAX_LENGTH = 200
    }
}
