package org.openband.companion.core.security

import org.openband.companion.core.protocol.Verified

/**
 * Session key material for the `miwear-auth` handshake:
 * `okm = HKDF-SHA256(ikm = authKey, salt = p1 || p2, info = "miwear-auth", L = 64)`, split into
 * `[0,16) [16,32) [32,36) [36,40)`; bytes 40..63 are unused by the reference.
 *
 * The byte layout is VERIFIED (static analysis only, not yet seen on a band). The ROLES are
 * INFERRED: in the reference `part1Key` verifies the device's confirm HMAC, `part2Key` is the app
 * key (app->band key: AES-128-CTR on V2, AES-CCM on V1 and for the first encrypted auth packet) and `part3`/`part4` are nonce/counter
 * bases. Which of `p1`/`p2` is the app random and which the device random is INFERRED as well, so
 * the names here are deliberately neutral.
 */
@Verified("AUTH_AND_PAIRING.md PM correction, REA ev_565a6926")
class MiwearSessionKeys(
    val part1Key: ByteArray,
    val part2Key: ByteArray,
    val part3: ByteArray,
    val part4: ByteArray,
) {
    override fun equals(other: Any?) = other is MiwearSessionKeys &&
        part1Key.contentEquals(other.part1Key) && part2Key.contentEquals(other.part2Key) &&
        part3.contentEquals(other.part3) && part4.contentEquals(other.part4)

    override fun hashCode() =
        listOf(part1Key, part2Key, part3, part4).fold(1) { acc, b -> acc * 31 + b.contentHashCode() }

    /** Never prints key material. */
    override fun toString() = "MiwearSessionKeys(<redacted>)"

    companion object {
        const val INFO = "miwear-auth"
        const val OKM_LENGTH = 64

        fun derive(authKey: ByteArray, p1: ByteArray, p2: ByteArray): MiwearSessionKeys {
            val okm = Hkdf.derive(authKey, p1 + p2, INFO.toByteArray(Charsets.US_ASCII), OKM_LENGTH)
            return MiwearSessionKeys(
                part1Key = okm.copyOfRange(0, 16),
                part2Key = okm.copyOfRange(16, 32),
                part3 = okm.copyOfRange(32, 36),
                part4 = okm.copyOfRange(36, 40),
            )
        }
    }
}
