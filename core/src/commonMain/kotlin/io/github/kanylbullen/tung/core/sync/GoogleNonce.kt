package io.github.kanylbullen.tung.core.sync

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Binds a Google ID token to the server it is for (issue #155).
 *
 * tung-server hands out a short-lived, single-use nonce (`POST
 * /api/v1/auth/google/nonce`). The client does not give Google that nonce as
 * it is: it gives [googleNonceClaim] of the server's origin and the nonce, and
 * the server accepts a token only when its `nonce` claim is the claim for the
 * server's own origin. A server the user was tricked into typing can fetch a
 * nonce from the real server and pass it on, and the app gets a token for the
 * real server's client id, but that token carries the claim for the *fake*
 * origin, so replaying it at the real server fails.
 */
@OptIn(ExperimentalEncodingApi::class)
fun googleNonceClaim(origin: String, serverNonce: String): String =
    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        .encode(sha256("tung-google-nonce\n$origin\n$serverNonce".encodeToByteArray()))

private val ORIGIN = Regex("^(https?)://([^/?#@\\s]+)", RegexOption.IGNORE_CASE)

/**
 * `scheme://host[:port]` of [url], lower case and without the scheme's
 * default port or any path, so the client's typed address and the server's own
 * public address compare equal. Null when [url] is not an http(s) address.
 */
fun googleNonceOrigin(url: String): String? {
    val match = ORIGIN.find(url.trim()) ?: return null
    val scheme = match.groupValues[1].lowercase()
    val authority = match.groupValues[2].lowercase()
    // Only for a checked address (checkServerUrl) or the server's own: refuse what could read as another host.
    if ('\\' in authority || url.trim().drop(match.value.length).startsWith("@")) return null
    val defaultPort = if (scheme == "https") ":443" else ":80"
    return "$scheme://${authority.removeSuffix(defaultPort)}"
}

/** SHA-256 (FIPS 180-4) in plain Kotlin: common code has no digest. `Sha256Test` has the standard vectors. */
internal fun sha256(message: ByteArray): ByteArray {
    val padded = ByteArray(((message.size + 8) / 64 + 1) * 64)
    message.copyInto(padded)
    padded[message.size] = 0x80.toByte()
    val bitLength = message.size.toLong() * 8
    for (i in 0 until 8) padded[padded.size - 1 - i] = (bitLength ushr (8 * i)).toByte()

    val h = intArrayOf(
        0x6a09e667, 0xbb67ae85.toInt(), 0x3c6ef372, 0xa54ff53a.toInt(),
        0x510e527f, 0x9b05688c.toInt(), 0x1f83d9ab, 0x5be0cd19,
    )
    val w = IntArray(64)
    for (chunk in padded.indices step 64) {
        for (i in 0 until 16) {
            val o = chunk + i * 4
            w[i] = ((padded[o].toInt() and 0xff) shl 24) or ((padded[o + 1].toInt() and 0xff) shl 16) or
                ((padded[o + 2].toInt() and 0xff) shl 8) or (padded[o + 3].toInt() and 0xff)
        }
        for (i in 16 until 64) {
            val s0 = w[i - 15].rotr(7) xor w[i - 15].rotr(18) xor (w[i - 15] ushr 3)
            val s1 = w[i - 2].rotr(17) xor w[i - 2].rotr(19) xor (w[i - 2] ushr 10)
            w[i] = w[i - 16] + s0 + w[i - 7] + s1
        }
        var a = h[0]; var b = h[1]; var c = h[2]; var d = h[3]
        var e = h[4]; var f = h[5]; var g = h[6]; var hh = h[7]
        for (i in 0 until 64) {
            val t1 = hh + (e.rotr(6) xor e.rotr(11) xor e.rotr(25)) + ((e and f) xor (e.inv() and g)) + K[i] + w[i]
            val t2 = (a.rotr(2) xor a.rotr(13) xor a.rotr(22)) + ((a and b) xor (a and c) xor (b and c))
            hh = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2
        }
        h[0] += a; h[1] += b; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += hh
    }
    return ByteArray(32) { (h[it / 4] ushr (24 - 8 * (it % 4))).toByte() }
}

private fun Int.rotr(n: Int): Int = (this ushr n) or (this shl (32 - n))

private val K = intArrayOf(
    0x428a2f98, 0x71374491, 0xb5c0fbcf.toInt(), 0xe9b5dba5.toInt(), 0x3956c25b, 0x59f111f1, 0x923f82a4.toInt(), 0xab1c5ed5.toInt(),
    0xd807aa98.toInt(), 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe.toInt(), 0x9bdc06a7.toInt(), 0xc19bf174.toInt(),
    0xe49b69c1.toInt(), 0xefbe4786.toInt(), 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
    0x983e5152.toInt(), 0xa831c66d.toInt(), 0xb00327c8.toInt(), 0xbf597fc7.toInt(), 0xc6e00bf3.toInt(), 0xd5a79147.toInt(), 0x06ca6351, 0x14292967,
    0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e.toInt(), 0x92722c85.toInt(),
    0xa2bfe8a1.toInt(), 0xa81a664b.toInt(), 0xc24b8b70.toInt(), 0xc76c51a3.toInt(), 0xd192e819.toInt(), 0xd6990624.toInt(), 0xf40e3585.toInt(), 0x106aa070,
    0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
    0x748f82ee, 0x78a5636f, 0x84c87814.toInt(), 0x8cc70208.toInt(), 0x90befffa.toInt(), 0xa4506ceb.toInt(), 0xbef9a3f7.toInt(), 0xc67178f2.toInt(),
)
