package org.openband.companion.core.security

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.CCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter

/** Thrown when the CCM tag does not verify (wrong key, nonce, AAD or tampered data). */
class AuthenticationFailedException(cause: Throwable? = null) : Exception("AES-CCM authentication failed", cause)

/**
 * AES-CCM (RFC 3610 / NIST SP 800-38C) with caller-chosen nonce and tag length, via BouncyCastle's
 * lightweight API. The tag length and nonce construction the band uses are UNKNOWN
 * (BLE_PROTOCOL.md 3.4: "Encryption algorithm and nonce/counter: UNKNOWN"; okm parts 3/4 are only
 * INFERRED to be nonce/counter bases), so nothing is hard-coded here.
 */
object AesCcm {
    /** Returns `ciphertext || tag`. [nonce] must be 7..13 bytes, [tagLength] an even 4..16. */
    fun encrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray, tagLength: Int): ByteArray =
        run(true, key, nonce, aad, plaintext, tagLength)

    /** Input is `ciphertext || tag`; throws [AuthenticationFailedException] on tag mismatch. */
    fun decrypt(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertextAndTag: ByteArray, tagLength: Int): ByteArray =
        try {
            run(false, key, nonce, aad, ciphertextAndTag, tagLength)
        } catch (e: InvalidCipherTextException) {
            throw AuthenticationFailedException(e)
        }

    private fun run(
        encrypt: Boolean,
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        input: ByteArray,
        tagLength: Int,
    ): ByteArray {
        require(key.size in intArrayOf(16, 24, 32)) { "AES key must be 16, 24 or 32 bytes" }
        require(nonce.size in 7..13) { "CCM nonce must be 7..13 bytes" }
        require(tagLength in 4..16 && tagLength % 2 == 0) { "CCM tag length must be an even 4..16" }
        val cipher = CCMBlockCipher.newInstance(AESEngine.newInstance())
        cipher.init(encrypt, AEADParameters(KeyParameter(key), tagLength * 8, nonce, aad))
        val out = ByteArray(cipher.getOutputSize(input.size))
        var n = cipher.processBytes(input, 0, input.size, out, 0)
        n += cipher.doFinal(out, n)
        return out.copyOf(n)
    }
}
