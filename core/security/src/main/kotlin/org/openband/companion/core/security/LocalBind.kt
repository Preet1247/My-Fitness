package org.openband.companion.core.security

import java.security.SecureRandom
import org.openband.companion.core.protocol.Unverified

/**
 * Local bind (`verifyMode == 2`): the app and the band agree the 16-byte authentication key **on the device**, with no
 * Xiaomi server and no account for the cryptography (AUTH_AND_PAIRING.md section 2a, `LocalWearBinderV2`). This is the
 * answer to "create the 16-byte key": the key is not invented, it is *derived* from an ECDH exchange with the band.
 *
 * Sequence (VERIFIED as a shape from the official app; exact bytes UNVERIFIED until a capture):
 *   1. app generates a P-256 key pair             -> [start]
 *   2. band returns its public key + device random
 *   3. shared secret = ECDH(appPriv, devicePub)   -> [AUTH key] = deriveAuthKey(shared, appRandom, deviceRandom)
 *   4. both sides prove they hold the key with an HMAC confirm (`miwear-bind`)
 *
 * IMPORTANT — this class derives key material only. It performs NO Bluetooth I/O and nothing here writes to a band;
 * actually running the exchange is gated until a read path is VERIFIED on hardware (CLAUDE.md). A key produced here is
 * only accepted by a band that is in local-bind pairing mode; it does NOT work against a band already bound to a Xiaomi
 * account (`verifyMode == 1`, the key is server-held) and it is NOT a random key the band would accept blindly.
 *
 * The exact KDF that turns the ECDH secret into the stored key is the project's biggest open auth question: the official
 * app uses HMAC-SHA256 with the label `miwear-bind` over the secret and the two randoms (AUTH_AND_PAIRING.md item 2/6),
 * but the operand order is not confirmed. [deriveAuthKey] implements the most likely form and is marked @Unverified;
 * do not enable a real bind on its output until a capture confirms it.
 */
@Unverified("AUTH_AND_PAIRING.md 2a: miwear-bind derivation shape known, exact bytes need a capture")
object LocalBind {
    const val BIND_LABEL = "miwear-bind"
    const val AUTH_KEY_SIZE = 16
    const val RANDOM_SIZE = 16

    /** App side of step 1: a fresh ECDH key pair and a 16-byte app random. */
    class Start(val keyPair: P256KeyPair, val appRandom: ByteArray) {
        val appPublicKey: ByteArray get() = keyPair.publicKey
    }

    fun start(random: SecureRandom = SecureRandom()): Start =
        Start(P256.generateKeyPair(random), ByteArray(RANDOM_SIZE).also(random::nextBytes))

    /**
     * Derives the candidate 16-byte authentication key from the completed ECDH exchange. The result is the key that
     * would be stored for this band and reused on every later `miwear-auth` reconnect.
     *
     * @param appPrivateKey the 32-byte scalar from [Start.keyPair]
     * @param devicePublicKey the band's 65-byte uncompressed public key
     * @param appRandom [Start.appRandom]
     * @param deviceRandom the 16-byte random the band returned
     */
    fun deriveAuthKey(appPrivateKey: ByteArray, devicePublicKey: ByteArray, appRandom: ByteArray, deviceRandom: ByteArray): ByteArray {
        val shared = P256.sharedSecret(appPrivateKey, devicePublicKey)
        // INFERRED form: HMAC-SHA256(key = shared, label || appRandom || deviceRandom), first 16 bytes.
        val mac = Hmac.sha256(shared, BIND_LABEL.toByteArray(Charsets.US_ASCII), appRandom, deviceRandom)
        return mac.copyOf(AUTH_KEY_SIZE)
    }

    /**
     * The confirm value each side sends to prove it derived the same key, HMAC-SHA256(authKey, label || publicKey).
     * Side labels are UNVERIFIED; exposed so a future, capture-driven bind driver can select the right operands.
     */
    fun confirm(authKey: ByteArray, publicKey: ByteArray): ByteArray =
        Hmac.sha256(authKey, BIND_LABEL.toByteArray(Charsets.US_ASCII), publicKey)
}
