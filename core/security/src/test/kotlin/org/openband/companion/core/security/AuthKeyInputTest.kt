package org.openband.companion.core.security

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AuthKeyInputTest {
    private val hex = "00112233445566778899aabbccddeeff"
    private val bytes = ByteArray(16) { (it * 0x11).toByte() }

    @Test fun parsesPlainHex() = assertContentEquals(bytes, assertIs<AuthKeyInput.Result.Valid>(AuthKeyInput.parse(hex)).key)
    @Test fun parsesUpperCaseWithPrefix() = assertContentEquals(bytes, assertIs<AuthKeyInput.Result.Valid>(AuthKeyInput.parse("0x" + hex.uppercase())).key)
    @Test fun parsesSeparatorsAndWhitespace() {
        val spaced = hex.chunked(2).joinToString(":")
        assertContentEquals(bytes, assertIs<AuthKeyInput.Result.Valid>(AuthKeyInput.parse("  $spaced \n")).key)
        assertContentEquals(bytes, assertIs<AuthKeyInput.Result.Valid>(AuthKeyInput.parse(hex.chunked(4).joinToString(" "))).key)
    }
    @Test fun rejectsWrongLength() {
        val r = assertIs<AuthKeyInput.Result.Invalid>(AuthKeyInput.parse(hex.dropLast(2)))
        assertTrue("30" in r.reason)
        assertIs<AuthKeyInput.Result.Invalid>(AuthKeyInput.parse(hex + "00"))
    }
    @Test fun rejectsNonHex() { assertIs<AuthKeyInput.Result.Invalid>(AuthKeyInput.parse(hex.dropLast(1) + "g")) }
    @Test fun rejectsEmpty() { assertIs<AuthKeyInput.Result.Invalid>(AuthKeyInput.parse("   ")) }
    @Test fun rejectsAllZero() { assertIs<AuthKeyInput.Result.Invalid>(AuthKeyInput.parse("0".repeat(32))) }
    @Test fun fingerprintIsShortStableAndDoesNotRevealTheKey() {
        val f = AuthKeyInput.fingerprint(bytes)
        assertEquals(6, f.length)
        assertEquals(f, AuthKeyInput.fingerprint(bytes.copyOf()))
        assertNotEquals(f, AuthKeyInput.fingerprint(ByteArray(16) { 1 }))
        assertTrue(!hex.contains(f, ignoreCase = true))
    }
}
