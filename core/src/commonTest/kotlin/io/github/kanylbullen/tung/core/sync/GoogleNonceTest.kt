package io.github.kanylbullen.tung.core.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class GoogleNonceTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    @Test
    fun sha256MatchesTheStandardVectors() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex(sha256(ByteArray(0))))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex(sha256("abc".encodeToByteArray())))
        assertEquals(
            "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
            hex(sha256("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray())),
        )
        assertEquals("cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", hex(sha256(ByteArray(1_000_000) { 'a'.code.toByte() })))
    }

    @Test
    fun theOriginIsLowerCaseWithoutDefaultPortOrPath() {
        assertEquals("https://tung.example", googleNonceOrigin("HTTPS://Tung.Example:443/app/"))
        assertEquals("http://localhost:8080", googleNonceOrigin(" http://localhost:8080/ "))
        assertEquals("http://host", googleNonceOrigin("http://host:80"))
        assertNull(googleNonceOrigin("ftp://host"))
        assertNull(googleNonceOrigin("tung.example"))
        assertNull(googleNonceOrigin("https://real.example@evil.example"))
        assertNull(googleNonceOrigin("https://real.example\\@evil.example"))
    }

    @Test
    fun theClaimDiffersPerOriginAndNonce() {
        val real = googleNonceClaim("https://tung.example", "n1")
        assertEquals(real, googleNonceClaim("https://tung.example", "n1"))
        assertNotEquals(real, googleNonceClaim("https://evil.example", "n1"))
        assertNotEquals(real, googleNonceClaim("https://tung.example", "n2"))
        assertEquals(43, real.length)
    }
}
