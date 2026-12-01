package org.openband.companion.core.security

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
private fun seq(from: Int, to: Int): ByteArray = ByteArray(to - from + 1) { (from + it).toByte() }

/** RFC 5869 appendix A test cases 1-3 (HKDF-SHA256). */
class HkdfTest {
    @Test fun `rfc5869 case 1`() {
        val ikm = ByteArray(22) { 0x0b }
        val prk = Hkdf.extract(seq(0, 12), ikm)
        assertEquals("077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5", prk.toHex())
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            Hkdf.expand(prk, seq(0xf0, 0xf9), 42).toHex(),
        )
    }

    @Test fun `rfc5869 case 2 longer inputs`() {
        val prk = Hkdf.extract(seq(0x60, 0xaf), seq(0x00, 0x4f))
        assertEquals("06a6b88c5853361a06104c9ceb35b45cef760014904671014a193f40c15fc244", prk.toHex())
        assertEquals(
            "b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c59045a99cac7827271cb41c65e590e09" +
                "da3275600c2f09b8367793a9aca3db71cc30c58179ec3e87c14c01d5c1f3434f1d87",
            Hkdf.derive(seq(0x00, 0x4f), seq(0x60, 0xaf), seq(0xb0, 0xff), 82).toHex(),
        )
    }

    @Test fun `rfc5869 case 3 empty salt and info`() {
        val ikm = ByteArray(22) { 0x0b }
        val expectedPrk = "19ef24a32c717b167f33a91d6f648bdf96596776afdb6377ac434c1c293ccb04"
        val expectedOkm = "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8"
        assertEquals(expectedPrk, Hkdf.extract(ByteArray(0), ikm).toHex())
        assertEquals(expectedPrk, Hkdf.extract(null, ikm).toHex())
        assertEquals(expectedOkm, Hkdf.derive(ikm, null, ByteArray(0), 42).toHex())
    }

    @Test fun `length limits`() {
        assertFailsWith<IllegalArgumentException> { Hkdf.expand(ByteArray(32), ByteArray(0), 255 * 32 + 1) }
        assertEquals(0, Hkdf.expand(ByteArray(32), ByteArray(0), 0).size)
    }
}

class HmacTest {
    @Test fun `rfc4231 test case 1`() {
        assertEquals(
            "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7",
            Hmac.sha256(ByteArray(20) { 0x0b }, "Hi There".toByteArray()).toHex(),
        )
    }

    @Test fun `multiple parts equal concatenation`() {
        val k = seq(1, 8)
        assertContentEquals(Hmac.sha256(k, seq(1, 10)), Hmac.sha256(k, seq(1, 4), seq(5, 10)))
    }
}

class AesCcmTest {
    private val key = seq(0xC0, 0xCF)

    @Test fun `rfc3610 packet vector 1`() {
        val nonce = hex("00000003020100A0A1A2A3A4A5")
        val aad = seq(0, 7)
        val out = AesCcm.encrypt(key, nonce, aad, seq(8, 30), tagLength = 8)
        assertEquals("588c979a61c663d2f066d0c2c0f989806d5f6b61dac38417e8d12cfdf926e0", out.toHex())
        assertContentEquals(seq(8, 30), AesCcm.decrypt(key, nonce, aad, out, 8))
    }

    @Test fun `rfc3610 packet vector 2`() {
        val nonce = hex("00000004030201A0A1A2A3A4A5")
        val out = AesCcm.encrypt(key, nonce, seq(0, 7), seq(8, 31), tagLength = 8)
        assertEquals("72c91a36e135f8cf291ca894085c87e3cc15c439c9e43a3ba091d56e10400916", out.toHex())
    }

    @Test fun `nist sp800-38c example 1 with 4-byte tag and 7-byte nonce`() {
        val out = AesCcm.encrypt(seq(0x40, 0x4f), seq(0x10, 0x16), seq(0, 7), hex("20212223"), tagLength = 4)
        assertEquals("7162015b4dac255d", out.toHex())
    }

    @Test fun `tampering and wrong aad are rejected`() {
        val nonce = hex("00000003020100A0A1A2A3A4A5")
        val out = AesCcm.encrypt(key, nonce, seq(0, 7), seq(8, 30), 8)
        assertFailsWith<AuthenticationFailedException> {
            AesCcm.decrypt(key, nonce, seq(0, 7), out.copyOf().also { it[0] = (it[0] + 1).toByte() }, 8)
        }
        assertFailsWith<AuthenticationFailedException> { AesCcm.decrypt(key, nonce, seq(1, 8), out, 8) }
    }

    @Test fun `parameter validation`() {
        assertFailsWith<IllegalArgumentException> { AesCcm.encrypt(key, ByteArray(6), ByteArray(0), ByteArray(1), 8) }
        assertFailsWith<IllegalArgumentException> { AesCcm.encrypt(key, ByteArray(12), ByteArray(0), ByteArray(1), 5) }
        assertFailsWith<IllegalArgumentException> { AesCcm.encrypt(ByteArray(15), ByteArray(12), ByteArray(0), ByteArray(1), 8) }
    }
}

class P256Test {
    @Test fun `both sides derive the same secret`() {
        val a = P256.generateKeyPair()
        val b = P256.generateKeyPair()
        val s1 = P256.sharedSecret(a.privateKeyBytes(), b.publicKey)
        val s2 = P256.sharedSecret(b.privateKeyBytes(), a.publicKey)
        assertEquals(32, s1.size)
        assertContentEquals(s1, s2)
    }

    @Test fun `public key encode decode round trip`() {
        val kp = P256.generateKeyPair()
        assertEquals(65, kp.publicKey.size)
        assertEquals(0x04, kp.publicKey[0].toInt())
        assertContentEquals(kp.publicKey, P256.encodePublicKey(P256.decodePublicKey(kp.publicKey)))
        assertContentEquals(kp.publicKey, P256.publicKeyFor(kp.privateKeyBytes()))
    }

    @Test fun `rfc5903 section 8_1 known answer`() {
        val i = hex("C88F01F510D9AC3F70A292DAA2316DE544E9AAB8AFE84049C62A9C57862D1433")
        val r = hex("C6EF9C5D78AE012A011164ACB397CE2088685D8F06BF9BE0B283AB46476BEE53")
        val gi = hex(
            "04" + "DAD0B65394221CF9B051E1FECA5787D098DFE637FC90B9EF945D0C3772581180" +
                "5271A0461CDB8252D61F1C456FA3E59AB1F45B33ACCF5F58389E0577B8990BB3",
        )
        val gr = hex(
            "04" + "D12DFB5289C8D4F81208B70270398C342296970A0BCCB74C736FC7554494BF63" +
                "56FBF3CA366CC23E8157854C13C58D6AAC23F046ADA30F8353E74F33039872AB",
        )
        assertContentEquals(gi, P256.publicKeyFor(i))
        assertContentEquals(gr, P256.publicKeyFor(r))
        val expected = "d6840f6b42f6edafd13116e0e12565202fef8e9ece7dce03812464d04b9442de"
        assertEquals(expected, P256.sharedSecret(i, gr).toHex())
        assertEquals(expected, P256.sharedSecret(r, gi).toHex())
    }

    @Test fun `invalid points are rejected`() {
        val kp = P256.generateKeyPair()
        assertFailsWith<IllegalArgumentException> { P256.decodePublicKey(kp.publicKey.copyOf(64)) }
        assertFailsWith<IllegalArgumentException> {
            P256.decodePublicKey(kp.publicKey.copyOf().also { it[64] = (it[64] + 1).toByte() }) // off curve
        }
    }

    @Test fun `key pair does not print the private key`() {
        val kp = P256.generateKeyPair()
        assertFalse(kp.toString().contains(kp.privateKeyBytes().toHex()))
    }
}

class MiwearSessionKeysTest {
    private val authKey = seq(0, 15)
    private val p1 = seq(0x10, 0x1f)
    private val p2 = seq(0x20, 0x2f)

    /** Independent T(1)|T(2) computation with the JDK's HMAC, no shared code with [Hkdf]. */
    private fun jdkHkdf(): ByteArray {
        fun hmac(k: ByteArray, d: ByteArray) =
            Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(k, "HmacSHA256")) }.doFinal(d)
        val prk = hmac(p1 + p2, authKey)
        val info = "miwear-auth".toByteArray()
        val t1 = hmac(prk, info + byteArrayOf(1))
        val t2 = hmac(prk, t1 + info + byteArrayOf(2))
        return t1 + t2
    }

    @Test fun `layout is 16 16 4 4 of a 64 byte okm`() {
        val okm = jdkHkdf()
        val k = MiwearSessionKeys.derive(authKey, p1, p2)
        assertContentEquals(okm.copyOfRange(0, 16), k.part1Key)
        assertContentEquals(okm.copyOfRange(16, 32), k.part2Key)
        assertContentEquals(okm.copyOfRange(32, 36), k.part3)
        assertContentEquals(okm.copyOfRange(36, 40), k.part4)
    }

    @Test fun `salt order matters and toString is redacted`() {
        val a = MiwearSessionKeys.derive(authKey, p1, p2)
        val b = MiwearSessionKeys.derive(authKey, p2, p1)
        assertFalse(a == b)
        assertEquals("MiwearSessionKeys(<redacted>)", a.toString())
    }
}
