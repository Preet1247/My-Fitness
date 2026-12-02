package org.openband.companion.core.security

import org.openband.companion.core.protocol.Inferred
import org.openband.companion.core.protocol.Unverified
import org.openband.companion.core.protocol.Verified

/**
 * AES-CCM packet cipher of the V1 queues and the auth exchange (NOT the V2 data path, see [V2PacketCipher]).
 *
 * - Output = `ciphertext || tag`, tag 4 bytes (32-bit MAC), AAD empty.
 * - Nonce (12 bytes) = `iv4 || 00 00 00 00 || u32le(counter)`; counter bytes are zero when no counter is used.
 *   app->band iv = `part4` (okm[36..40)), band->app iv = `part3` (okm[32..36)).
 * - Keys: app->band = `part2Key` (okm[16..32)), band->app = `part1Key` (okm[0..16)).
 * - Counter mode (reference: only task type 101, app->band): counter is incremented BEFORE each encrypt (first
 *   packet uses 1), a plain 32-bit +1, and the low 16 bits are prepended to the wire data as u16 LE.
 *   The app and band counters are separate.
 *
 * Receive side with counter: the band's low 16 bits come in the first 2 bytes and non-increasing values are
 * rejected (replay check). The reference's byte assembly of that prefix looks mangled in the decompile
 * (possible artifact), so [decrypt] with a counter is INFERRED and must be checked against a capture. The upper
 * 16 bits of the band counter are not on the wire; we assume they increment when the low half wraps.
 *
 * Authentication failure throws [AuthenticationFailedException].
 */
@Verified("BLE_PROTOCOL.md 9.3 B (CipherApiCall#encryptData ev_ddd06418, dse#d/#a, WearAuthV2\$2#onCallback ev_84911e55, hk3 ev_710cb707); static analysis only")
class V1CcmCipher(
    appToBandKey: ByteArray,
    bandToAppKey: ByteArray,
    appToBandIv: ByteArray,
    bandToAppIv: ByteArray,
) {
    private val appKey = appToBandKey.copyOf()
    private val deviceKey = bandToAppKey.copyOf()
    private val appIv = appToBandIv.copyOf()
    private val deviceIv = bandToAppIv.copyOf()

    /** Last counter value used by the app (0 = none yet). */
    var appCounter: Long = 0
        private set

    /** Last accepted band counter (full 32 bit, upper half reconstructed). */
    @Unverified("Worker heuristic, not from evidence: hk3#d/c/f replay check exists (9.3 B) but the 16-bit wrap rule is our assumption; verify against a capture")
    var deviceCounter: Long = 0
        private set

    init {
        require(appKey.size == 16 && deviceKey.size == 16) { "keys must be 16 bytes" }
        require(appIv.size == 4 && deviceIv.size == 4) { "IVs must be 4 bytes" }
    }

    /**
     * app -> band. With [useCounter] the counter is pre-incremented and the result is
     * `u16le(counter low 16) || ciphertext || tag`; without, `ciphertext || tag` with counter bytes zero.
     */
    fun encrypt(plaintext: ByteArray, useCounter: Boolean): ByteArray {
        if (!useCounter) return AesCcm.encrypt(appKey, nonce(appIv, 0), NO_AAD, plaintext, TAG_LENGTH)
        appCounter = (appCounter + 1) and 0xFFFFFFFFL
        val body = AesCcm.encrypt(appKey, nonce(appIv, appCounter), NO_AAD, plaintext, TAG_LENGTH)
        return byteArrayOf(appCounter.toByte(), (appCounter ushr 8).toByte()) + body
    }

    /**
     * band -> app. With [useCounter] [data] must start with the u16 LE low half of the band counter.
     * @throws IllegalArgumentException if the data is too short or the counter does not increase (replay)
     */
    @Inferred("BLE_PROTOCOL.md 9.3 B: prefix byte assembly on receive looks like a decompiler artifact; verify against a capture")
    fun decrypt(data: ByteArray, useCounter: Boolean): ByteArray {
        if (!useCounter) return AesCcm.decrypt(deviceKey, nonce(deviceIv, 0), NO_AAD, data, TAG_LENGTH)
        require(data.size >= 2 + TAG_LENGTH) { "data too short" }
        val low = (data[0].toLong() and 0xFF) or ((data[1].toLong() and 0xFF) shl 8)
        val high = deviceCounter and 0xFFFF0000L
        var counter = high or low
        // Low half wrapped only if it jumped from the upper to the lower half of the u16 range; otherwise a
        // smaller value is a replay.
        val prevLow = deviceCounter and 0xFFFF
        if (counter <= deviceCounter && prevLow >= 0x8000L && low < 0x8000L) counter = (high + 0x10000L) or low
        require(counter > deviceCounter && counter <= 0xFFFFFFFFL) { "non-increasing band counter" }
        val plain = AesCcm.decrypt(deviceKey, nonce(deviceIv, counter), NO_AAD, data.copyOfRange(2, data.size), TAG_LENGTH)
        deviceCounter = counter
        return plain
    }

    companion object {
        const val TAG_LENGTH = 4
        private val NO_AAD = ByteArray(0)

        fun fromSession(keys: MiwearSessionKeys) =
            V1CcmCipher(keys.part2Key, keys.part1Key, keys.part4, keys.part3)

        /** `iv4 || 00000000 || u32le(counter)`. */
        @Verified("BLE_PROTOCOL.md 9.3 B (nonce built little-endian: IV(4) || 0 (4) || counter(4))")
        fun nonce(iv: ByteArray, counter: Long): ByteArray {
            require(iv.size == 4) { "iv must be 4 bytes" }
            val n = ByteArray(12)
            iv.copyInto(n, 0)
            for (i in 0 until 4) n[8 + i] = (counter ushr (8 * i)).toByte()
            return n
        }
    }
}
