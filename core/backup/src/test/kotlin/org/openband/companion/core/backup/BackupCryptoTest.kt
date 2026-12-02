package org.openband.companion.core.backup

import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BackupCryptoTest {
    private val meta = BackupMeta("0.1.0", "2026-12-01T10:15:00Z", 1, mapOf("steps" to 3, "devices" to 1))
    private val payload = """{"format":"openband-export","version":1,"steps":[1,2,3]}""".toByteArray()
    private val password = "correct horse".toCharArray()

    // PBKDF2 at 310k iterations is slow by design; derive once and reuse for the tamper tests.
    private val file: ByteArray by lazy { BackupCrypto.encrypt(payload, password, meta) }

    @Test fun roundTrip() {
        val d = BackupCrypto.decrypt(file, password)
        assertContentEquals(payload, d.payload)
        assertEquals(meta.appVersion, d.header.appVersion)
        assertEquals(meta.createdAtUtc, d.header.createdAtUtc)
        assertEquals(1, d.header.schemaVersion)
        assertEquals(meta.recordCounts, d.header.recordCounts)
        assertEquals(BackupFormat.DEFAULT_ITERATIONS, d.header.kdf.iterations)
    }

    @Test fun startsWithMagicAndVersion() {
        assertContentEquals("OBK1".toByteArray(), file.copyOfRange(0, 4))
        assertEquals(1, ByteBuffer.wrap(file, 4, 2).short.toInt())
    }

    @Test fun payloadIsNotPlaintextInFile() {
        assertFalse(String(file, Charsets.ISO_8859_1).contains("openband-export"))
    }

    @Test fun wrongPasswordFails() {
        assertFailsWith<BackupException.AuthenticationFailed> { BackupCrypto.decrypt(file, "wrong password".toCharArray()) }
    }

    @Test fun tamperedHeaderFails() {
        // Change one digit of the (authenticated, plaintext) recordCounts in the header: JSON stays valid.
        val text = String(file, Charsets.ISO_8859_1)
        val i = text.indexOf("\"steps\":3")
        assertTrue(i > 0)
        val t = file.copyOf()
        t[i + "\"steps\":".length] = '9'.code.toByte()
        assertFailsWith<BackupException.AuthenticationFailed> { BackupCrypto.decrypt(t, password) }
    }

    @Test fun tamperedCiphertextFails() {
        val t = file.copyOf()
        t[BackupCrypto.parseHeader(file).ciphertextOffset + 2] = (t[BackupCrypto.parseHeader(file).ciphertextOffset + 2].toInt() xor 1).toByte()
        assertFailsWith<BackupException.AuthenticationFailed> { BackupCrypto.decrypt(t, password) }
    }

    @Test fun tamperedTagFails() {
        val t = file.copyOf()
        t[t.size - 1] = (t[t.size - 1].toInt() xor 1).toByte()
        assertFailsWith<BackupException.AuthenticationFailed> { BackupCrypto.decrypt(t, password) }
    }

    @Test fun truncatedFileFails() {
        assertFailsWith<BackupException> { BackupCrypto.decrypt(file.copyOf(file.size - 5), password) }
        assertFailsWith<BackupException.NotABackup> { BackupCrypto.decrypt(ByteArray(3), password) }
    }

    @Test fun notABackup() {
        assertFailsWith<BackupException.NotABackup> { BackupCrypto.decrypt("PK\u0003\u0004 not ours, long enough".toByteArray(), password) }
    }

    @Test fun unsupportedVersionRejected() {
        val t = file.copyOf()
        t[5] = 2 // format version 2
        val e = assertFailsWith<BackupException.UnsupportedVersion> { BackupCrypto.decrypt(t, password) }
        assertEquals(2, e.found)
    }

    @Test fun freshNonceEachTimeSameKey() {
        val key = BackupCrypto.deriveNewKey(password)
        val a = BackupCrypto.encrypt(payload, key, meta)
        val b = BackupCrypto.encrypt(payload, key, meta)
        assertFalse(BackupCrypto.parseHeader(a).nonce.contentEquals(BackupCrypto.parseHeader(b).nonce))
        // A file written with a stored key is restorable with just the password (salt is in the header).
        assertContentEquals(payload, BackupCrypto.decrypt(a, password).payload)
        assertContentEquals(payload, BackupCrypto.decrypt(b, key).payload)
    }

    @Test fun lowIterationCountRejected() {
        val key = BackupCrypto.deriveKey(password, BackupCrypto.newSalt(), 1_000)
        val weak = BackupCrypto.encrypt(payload, key, meta)
        assertFailsWith<BackupException.CorruptHeader> { BackupCrypto.decrypt(weak, password) }
    }
}
