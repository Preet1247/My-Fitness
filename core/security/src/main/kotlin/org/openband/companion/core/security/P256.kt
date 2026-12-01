package org.openband.companion.core.security

import java.math.BigInteger
import java.security.SecureRandom
import org.bouncycastle.asn1.x9.X9ECParameters
import org.bouncycastle.crypto.agreement.ECDHBasicAgreement
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.crypto.generators.ECKeyPairGenerator
import org.bouncycastle.crypto.params.ECDomainParameters
import org.bouncycastle.crypto.params.ECKeyGenerationParameters
import org.bouncycastle.crypto.params.ECPrivateKeyParameters
import org.bouncycastle.crypto.params.ECPublicKeyParameters
import org.bouncycastle.util.BigIntegers

/** A P-256 key pair: 32-byte big-endian private scalar and 65-byte uncompressed public point. */
class P256KeyPair(private val privateScalar: ByteArray, val publicKey: ByteArray) {
    /** Raw private scalar (32 bytes). Handle as a secret. */
    fun privateKeyBytes(): ByteArray = privateScalar.copyOf()

    override fun toString() = "P256KeyPair(public=${publicKey.size}B, private=<redacted>)"
}

/**
 * NIST P-256 (secp256r1) ECDH using BouncyCastle's lightweight API.
 * Public keys are raw uncompressed points `04 || X(32) || Y(32)`. The wire format the band uses
 * for its public key is UNKNOWN until captured (AUTH_AND_PAIRING.md open questions); this object
 * only implements the standard primitive.
 */
object P256 {
    const val PUBLIC_KEY_SIZE = 65
    const val PRIVATE_KEY_SIZE = 32
    const val SHARED_SECRET_SIZE = 32

    private val x9: X9ECParameters = CustomNamedCurves.getByName("secp256r1")
    private val domain = ECDomainParameters(x9.curve, x9.g, x9.n, x9.h)

    fun generateKeyPair(random: SecureRandom = SecureRandom()): P256KeyPair {
        val gen = ECKeyPairGenerator()
        gen.init(ECKeyGenerationParameters(domain, random))
        val pair = gen.generateKeyPair()
        val priv = pair.private as ECPrivateKeyParameters
        val pub = pair.public as ECPublicKeyParameters
        return P256KeyPair(BigIntegers.asUnsignedByteArray(PRIVATE_KEY_SIZE, priv.d), encodePublicKey(pub))
    }

    /** Uncompressed encoding `04 || X || Y`. */
    fun encodePublicKey(key: ECPublicKeyParameters): ByteArray = key.q.getEncoded(false)

    /** Decodes and validates (on curve, not infinity) an uncompressed public key. */
    fun decodePublicKey(encoded: ByteArray): ECPublicKeyParameters {
        require(encoded.size == PUBLIC_KEY_SIZE && encoded[0] == 0x04.toByte()) {
            "expected a 65-byte uncompressed point"
        }
        val q = try {
            x9.curve.decodePoint(encoded)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("invalid P-256 point", e)
        }
        require(!q.isInfinity && q.isValid) { "invalid P-256 point" }
        return ECPublicKeyParameters(q, domain)
    }

    /** Public key for a 32-byte private scalar. */
    fun publicKeyFor(privateKey: ByteArray): ByteArray =
        x9.g.multiply(BigInteger(1, privateKey)).normalize().getEncoded(false)

    /** ECDH: the 32-byte big-endian X coordinate of `priv * peer`. */
    fun sharedSecret(privateKey: ByteArray, peerPublicKey: ByteArray): ByteArray {
        val d = BigInteger(1, privateKey)
        require(d.signum() > 0 && d < domain.n) { "private scalar out of range" }
        val agreement = ECDHBasicAgreement()
        agreement.init(ECPrivateKeyParameters(d, domain))
        val z = agreement.calculateAgreement(decodePublicKey(peerPublicKey))
        return BigIntegers.asUnsignedByteArray(SHARED_SECRET_SIZE, z)
    }
}
