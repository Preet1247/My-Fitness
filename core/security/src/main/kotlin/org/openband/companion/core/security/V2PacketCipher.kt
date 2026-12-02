package org.openband.companion.core.security

import org.openband.companion.core.protocol.Verified
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cipher for V2 encrypted L2 packets (L2 opcode 2 / WRITE_ENC): AES-128-CTR, `AES/CTR/NoPadding`,
 * with the IV equal to the 16-byte key. No tag, no AAD, no nonce, no counter, no length prefix;
 * ciphertext length equals plaintext length.
 *
 * Keys come from [MiwearSessionKeys]: app->band uses `part2Key` (okm[16..32)), band->app uses
 * `part1Key` (okm[0..16)).
 *
 * PROTOCOL WEAKNESS (BLE_PROTOCOL.md "PM review of 9", 2026-12-02), reproduced here only for interop:
 *  - Every packet in one direction of one session restarts the SAME keystream (fixed key, fixed IV,
 *    no counter). XOR of two ciphertexts equals XOR of their plaintexts, so known plaintext reveals
 *    other packets (see the keystream-reuse test, which exists so nobody "fixes" this into
 *    incompatibility).
 *  - There is no integrity protection at all: ciphertext can be modified bit by bit undetected; the
 *    only check is the L1 CRC, which is not a MAC. Treat decrypted input as untrusted and parse defensively.
 *  Mitigations on our side: keep sessions short and never log raw ciphertext or plaintext.
 */
@Verified("BLE_PROTOCOL.md 9.3 A (CipherApiCall#encryptDataV2/decryptDataV2 ev_39092c1e/ev_25dddafb; PM decompile of q0#b with key == iv)")
class V2PacketCipher(appToBandKey: ByteArray, bandToAppKey: ByteArray) {
    private val appKey = appToBandKey.copyOf()
    private val deviceKey = bandToAppKey.copyOf()

    init {
        require(appKey.size == 16 && deviceKey.size == 16) { "V2 keys must be 16 bytes" }
    }

    /** app -> band. */
    fun encrypt(plaintext: ByteArray): ByteArray = ctr(appKey, plaintext)

    /** band -> app. */
    fun decrypt(ciphertext: ByteArray): ByteArray = ctr(deviceKey, ciphertext)

    private fun ctr(key: ByteArray, input: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/CTR/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(key))
        return c.doFinal(input)
    }

    companion object {
        fun fromSession(keys: MiwearSessionKeys) = V2PacketCipher(keys.part2Key, keys.part1Key)

        /** Raw AES-128-CTR with an explicit IV (for test vectors; the protocol itself always uses IV = key). */
        internal fun ctrWithIv(key: ByteArray, iv: ByteArray, input: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/CTR/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return c.doFinal(input)
        }
    }
}
