package org.openband.companion.core.security

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

private fun hx(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
private fun xor(a: ByteArray, b: ByteArray) = ByteArray(a.size) { (a[it].toInt() xor b[it].toInt()).toByte() }
private fun rng(n: Int, base: Int) = ByteArray(n) { (base + it * 7).toByte() }

class V2PacketCipherTest {
    private val k1 = rng(16, 1)
    private val k2 = rng(16, 100)

    @Test fun `NIST SP800-38A F 5 1 CTR-AES128 with explicit IV`() {
        val key = hx("2b7e151628aed2a6abf7158809cf4f3c")
        val iv = hx("f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff")
        val pt = hx("6bc1bee22e409f96e93d7e117393172a ae2d8a571e03ac9c9eb76fac45af8e51")
        val ct = hx("874d6191b620e3261bef6864990db6ce 9806f66b7970fdff8617187bb9fffdff")
        assertContentEquals(ct, V2PacketCipher.ctrWithIv(key, iv, pt))
    }

    @Test fun `iv equals key and directions use their own keys`() {
        val c = V2PacketCipher(appToBandKey = k2, bandToAppKey = k1)
        val pt = rng(37, 9)
        assertContentEquals(V2PacketCipher.ctrWithIv(k2, k2, pt), c.encrypt(pt))
        assertContentEquals(V2PacketCipher.ctrWithIv(k1, k1, pt), c.decrypt(pt))
        assertEquals(pt.size, c.encrypt(pt).size)
    }

    @Test fun `round trip between app and band`() {
        val app = V2PacketCipher(k2, k1)
        val band = V2PacketCipher(k1, k2)
        val pt = rng(100, 3)
        assertContentEquals(pt, band.decrypt(app.encrypt(pt)))
        assertContentEquals(pt, app.decrypt(band.encrypt(pt)))
    }

    /** Documents the protocol weakness (PM review of 9). Do NOT "fix": the band expects exactly this. */
    @Test fun `keystream is reused for every packet in a direction`() {
        val c = V2PacketCipher(k2, k1)
        val a = rng(32, 5)
        val b = rng(32, 77)
        assertContentEquals(c.encrypt(a), c.encrypt(a)) // deterministic, no counter or nonce
        assertContentEquals(xor(a, b), xor(c.encrypt(a), c.encrypt(b)))
    }

    @Test fun `no integrity - flipped ciphertext bit decrypts to flipped plaintext bit`() {
        val c = V2PacketCipher(k2, k1)
        val pt = rng(16, 5)
        val ct = c.encrypt(pt).also { it[3] = (it[3].toInt() xor 0x01).toByte() }
        val out = V2PacketCipher(k1, k2).decrypt(ct)
        assertEquals(pt[3].toInt() xor 1, out[3].toInt())
    }
}

class V1CcmCipherTest {
    private val k1 = rng(16, 1)   // part1Key, band->app
    private val k2 = rng(16, 100) // part2Key, app->band
    private val iv3 = hx("30 31 32 33") // band->app
    private val iv4 = hx("40 41 42 43") // app->band

    private fun app() = V1CcmCipher(k2, k1, iv4, iv3)
    private fun band() = V1CcmCipher(k1, k2, iv3, iv4)

    @Test fun `nonce layout`() {
        assertContentEquals(hx("40 41 42 43 00 00 00 00 00 00 00 00"), V1CcmCipher.nonce(iv4, 0))
        assertContentEquals(hx("40 41 42 43 00 00 00 00 01 00 00 00"), V1CcmCipher.nonce(iv4, 1))
        assertContentEquals(hx("30 31 32 33 00 00 00 00 78 56 34 12"), V1CcmCipher.nonce(iv3, 0x12345678))
    }

    @Test fun `without counter output is ciphertext plus 4 byte tag with zero counter nonce`() {
        val pt = rng(10, 1)
        val out = app().encrypt(pt, useCounter = false)
        assertEquals(pt.size + 4, out.size)
        assertContentEquals(AesCcm.encrypt(k2, V1CcmCipher.nonce(iv4, 0), ByteArray(0), pt, 4), out)
        assertContentEquals(pt, band().decrypt(out, useCounter = false))
    }

    @Test fun `counter is pre-incremented from 1 and prefixed as u16 le`() {
        val a = app()
        val pt = rng(8, 2)
        val first = a.encrypt(pt, true)
        assertEquals(1, a.appCounter)
        assertContentEquals(hx("01 00"), first.copyOfRange(0, 2))
        assertContentEquals(AesCcm.encrypt(k2, V1CcmCipher.nonce(iv4, 1), ByteArray(0), pt, 4), first.copyOfRange(2, first.size))
        val second = a.encrypt(pt, true)
        assertEquals(2, a.appCounter)
        assertContentEquals(hx("02 00"), second.copyOfRange(0, 2))
        assertNotEquals(first.toList(), second.toList())
        // a non-counter packet does not touch the counter
        a.encrypt(pt, false)
        assertEquals(2, a.appCounter)
    }

    @Test fun `counter round trip and replay rejection`() {
        val a = app(); val b = band()
        val m1 = b.encrypt(rng(5, 1), true)
        val m2 = b.encrypt(rng(5, 2), true)
        assertContentEquals(rng(5, 1), a.decrypt(m1, true))
        assertContentEquals(rng(5, 2), a.decrypt(m2, true))
        assertEquals(2, a.deviceCounter)
        assertFailsWith<IllegalArgumentException> { a.decrypt(m1, true) }
    }

    @Test fun `tampering and wrong direction fail authentication`() {
        val out = app().encrypt(rng(6, 1), false)
        assertFailsWith<AuthenticationFailedException> {
            band().decrypt(out.copyOf().also { it[0] = (it[0] + 1).toByte() }, false)
        }
        assertFailsWith<AuthenticationFailedException> { app().decrypt(out, false) }
    }

    @Test fun `session keys wiring`() {
        val keys = MiwearSessionKeys(k1, k2, iv3, iv4)
        val a = V1CcmCipher.fromSession(keys)
        assertContentEquals(app().encrypt(rng(4, 1), true), a.encrypt(rng(4, 1), true))
    }
}
