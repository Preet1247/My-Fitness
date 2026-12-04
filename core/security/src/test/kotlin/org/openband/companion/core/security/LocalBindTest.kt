package org.openband.companion.core.security

import java.security.SecureRandom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Local-bind key agreement. These tests prove the maths is self-consistent (app and band derive the SAME key from an
 * ECDH exchange, no server involved); they are NOT evidence that a real Band 10/11 uses this exact derivation, which is
 * @Unverified until a capture. There are no official test vectors to check against.
 */
class LocalBindTest {
    private val rnd = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(1) }

    @Test fun appAndBandDeriveTheSame16ByteKeyWithNoServer() {
        // App side.
        val app = LocalBind.start(rnd)
        // Band side (simulated with the same primitives: it also has a P-256 pair and a random).
        val band = P256.generateKeyPair(rnd)
        val deviceRandom = ByteArray(LocalBind.RANDOM_SIZE).also(rnd::nextBytes)

        val keyFromApp = LocalBind.deriveAuthKey(app.keyPair.privateKeyBytes(), band.publicKey, app.appRandom, deviceRandom)
        val keyFromBand = LocalBind.deriveAuthKey(band.privateKeyBytes(), app.appPublicKey, app.appRandom, deviceRandom)

        assertEquals(16, keyFromApp.size)
        assertContentEquals(keyFromApp, keyFromBand, "both sides must compute the same key (ECDH is symmetric)")
    }

    @Test fun differentExchangesGiveDifferentKeys() {
        val a = LocalBind.start(rnd)
        val b = LocalBind.start(rnd)
        val band = P256.generateKeyPair(rnd)
        val dr = ByteArray(16).also(rnd::nextBytes)
        val k1 = LocalBind.deriveAuthKey(a.keyPair.privateKeyBytes(), band.publicKey, a.appRandom, dr)
        val k2 = LocalBind.deriveAuthKey(b.keyPair.privateKeyBytes(), band.publicKey, b.appRandom, dr)
        assertFalse(k1.contentEquals(k2))
    }

    @Test fun startProducesFreshMaterialEachTime() {
        val s1 = LocalBind.start(rnd)
        val s2 = LocalBind.start(rnd)
        assertEquals(65, s1.appPublicKey.size)
        assertEquals(16, s1.appRandom.size)
        assertFalse(s1.appRandom.contentEquals(s2.appRandom))
        assertFalse(s1.appPublicKey.contentEquals(s2.appPublicKey))
    }

    @Test fun derivedKeyFeedsTheReconnectSessionKeySchedule() {
        // The bind key becomes the stored authKey for every later miwear-auth session.
        val app = LocalBind.start(rnd)
        val band = P256.generateKeyPair(rnd)
        val dr = ByteArray(16).also(rnd::nextBytes)
        val authKey = LocalBind.deriveAuthKey(app.keyPair.privateKeyBytes(), band.publicKey, app.appRandom, dr)
        val keys = MiwearSessionKeys.derive(authKey, ByteArray(16) { 1 }, ByteArray(16) { 2 })
        assertEquals(16, keys.part1Key.size)
        assertEquals(16, keys.part2Key.size)
    }

    @Test fun confirmDependsOnTheKey() {
        val k1 = ByteArray(16) { 1 }
        val k2 = ByteArray(16) { 2 }
        val pub = ByteArray(65) { it.toByte() }
        assertNotEquals(LocalBind.confirm(k1, pub).toList(), LocalBind.confirm(k2, pub).toList())
    }

    @Test fun aRandomGuessKeyDoesNotMatchAnAgreedKey() {
        // Shows why "just invent a key" fails: an unrelated key does not equal the ECDH-agreed one.
        val app = LocalBind.start(rnd)
        val band = P256.generateKeyPair(rnd)
        val dr = ByteArray(16).also(rnd::nextBytes)
        val agreed = LocalBind.deriveAuthKey(app.keyPair.privateKeyBytes(), band.publicKey, app.appRandom, dr)
        val invented = ByteArray(16).also(rnd::nextBytes)
        assertFalse(agreed.contentEquals(invented))
    }

    @Test fun deriveIsDeterministicForTheSameInputs() {
        val app = LocalBind.start(rnd)
        val band = P256.generateKeyPair(rnd)
        val dr = ByteArray(16) { 7 }
        val a = LocalBind.deriveAuthKey(app.keyPair.privateKeyBytes(), band.publicKey, app.appRandom, dr)
        val b = LocalBind.deriveAuthKey(app.keyPair.privateKeyBytes(), band.publicKey, app.appRandom, dr)
        assertContentEquals(a, b)
        assertTrue(a.isNotEmpty())
    }
}
