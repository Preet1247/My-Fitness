package org.openband.companion.core.security

/**
 * HKDF-SHA256, RFC 5869. A null or empty salt is replaced by HashLen (32) zero bytes as the RFC
 * specifies. REA: the reference derives `miwear-auth` keys with this construction
 * (AUTH_AND_PAIRING.md "PM correction", REA ev_565a6926 / ev_12d4b174 / ev_de6523d2); that the
 * expand loop is the standard one is INFERRED until checked against a capture.
 */
object Hkdf {
    private const val MAX_OUTPUT = 255 * Hmac.SIZE

    /** `PRK = HMAC(salt, ikm)`. */
    fun extract(salt: ByteArray?, ikm: ByteArray): ByteArray {
        val s = if (salt == null || salt.isEmpty()) ByteArray(Hmac.SIZE) else salt
        return Hmac.sha256(s, ikm)
    }

    /** `OKM = T(1) || T(2) ...` truncated to [length] bytes. */
    fun expand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        require(length in 0..MAX_OUTPUT) { "length must be 0..$MAX_OUTPUT" }
        require(prk.size >= Hmac.SIZE) { "PRK must be at least ${Hmac.SIZE} bytes" }
        val okm = ByteArray(length)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < length) {
            t = Hmac.sha256(prk, t, info, byteArrayOf(counter.toByte()))
            val n = minOf(t.size, length - pos)
            t.copyInto(okm, pos, 0, n)
            pos += n
            counter++
        }
        return okm
    }

    fun derive(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int): ByteArray =
        expand(extract(salt, ikm), info, length)
}
