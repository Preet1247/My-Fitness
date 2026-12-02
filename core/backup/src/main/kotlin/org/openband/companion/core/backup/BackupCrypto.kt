package org.openband.companion.core.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json

/** A key derived from a password, with the parameters needed to write the header. Call [wipe] when done. */
class DerivedKey(val keyBytes: ByteArray, val salt: ByteArray, val iterations: Int) {
    init {
        require(keyBytes.size == BackupFormat.KEY_BYTES && salt.size == BackupFormat.SALT_BYTES)
    }
    fun wipe() = keyBytes.fill(0)
}

/**
 * `.obk` container, see docs/BACKUP_FORMAT.md.
 *
 * ```
 * "OBK1" | u16 formatVersion (BE) | u32 headerLength (BE) | header JSON (UTF-8) | AES-256-GCM(gzip(payload)) + 16-byte tag
 * ```
 * The GCM additional data is every byte before the ciphertext (magic, version, length, header JSON), so any
 * change to the header makes decryption fail. Pure JCA, no Android types; never logs anything.
 */
object BackupCrypto {
    private val json = Json { encodeDefaults = true }
    private val b64 = Base64.getEncoder()
    private val b64d = Base64.getDecoder()
    private const val PREFIX_BYTES = 4 + 2 + 4

    fun newSalt(random: SecureRandom = SecureRandom()): ByteArray =
        ByteArray(BackupFormat.SALT_BYTES).also { random.nextBytes(it) }

    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = BackupFormat.DEFAULT_ITERATIONS,
    ): DerivedKey {
        val spec = PBEKeySpec(password, salt, iterations, BackupFormat.KEY_BYTES * 8)
        try {
            val key = SecretKeyFactory.getInstance(BackupFormat.KDF_ALGORITHM).generateSecret(spec).encoded
            return DerivedKey(key, salt.copyOf(), iterations)
        } finally {
            spec.clearPassword()
        }
    }

    /** Derives a key with a fresh random salt. */
    fun deriveNewKey(password: CharArray, random: SecureRandom = SecureRandom()): DerivedKey =
        deriveKey(password, newSalt(random))

    /** Encrypts [payload] (e.g. JSON bytes) with a fresh random nonce. The same [key] may be reused across files. */
    fun encrypt(payload: ByteArray, key: DerivedKey, meta: BackupMeta, random: SecureRandom = SecureRandom()): ByteArray {
        val nonce = ByteArray(BackupFormat.NONCE_BYTES).also { random.nextBytes(it) }
        val header = BackupHeader(
            formatVersion = BackupFormat.FORMAT_VERSION,
            appVersion = meta.appVersion,
            createdAtUtc = meta.createdAtUtc,
            schemaVersion = meta.schemaVersion,
            recordCounts = meta.recordCounts,
            kdf = KdfParams(iterations = key.iterations, salt = b64.encodeToString(key.salt)),
            cipher = CipherParams(nonce = b64.encodeToString(nonce)),
        )
        val headerBytes = json.encodeToString(BackupHeader.serializer(), header).toByteArray(Charsets.UTF_8)
        require(headerBytes.size <= BackupFormat.MAX_HEADER_BYTES)
        val aad = ByteBuffer.allocate(PREFIX_BYTES + headerBytes.size)
            .put(BackupFormat.MAGIC)
            .putShort(BackupFormat.FORMAT_VERSION.toShort())
            .putInt(headerBytes.size)
            .put(headerBytes)
            .array()
        val ct = cipher(Cipher.ENCRYPT_MODE, key.keyBytes, nonce, aad).doFinal(gzip(payload))
        return aad + ct
    }

    fun encrypt(payload: ByteArray, password: CharArray, meta: BackupMeta): ByteArray {
        val key = deriveNewKey(password)
        try { return encrypt(payload, key, meta) } finally { key.wipe() }
    }

    /**
     * Reads the header without authenticating it. Use only to decide how to proceed (e.g. which KDF
     * parameters to use); never show it to the user as trustworthy before [decrypt] succeeds.
     */
    fun parseHeader(file: ByteArray): Parsed {
        if (file.size < PREFIX_BYTES || !file.copyOfRange(0, 4).contentEquals(BackupFormat.MAGIC)) {
            throw BackupException.NotABackup()
        }
        val buf = ByteBuffer.wrap(file)
        buf.position(4)
        val version = buf.short.toInt() and 0xFFFF
        if (version != BackupFormat.FORMAT_VERSION) throw BackupException.UnsupportedVersion(version)
        val len = buf.int
        if (len <= 0 || len > BackupFormat.MAX_HEADER_BYTES || len > file.size - PREFIX_BYTES) {
            throw BackupException.CorruptHeader()
        }
        val header = try {
            json.decodeFromString(BackupHeader.serializer(), String(file, PREFIX_BYTES, len, Charsets.UTF_8))
        } catch (e: Exception) {
            throw BackupException.CorruptHeader()
        }
        if (header.formatVersion != version) throw BackupException.CorruptHeader()
        val ctStart = PREFIX_BYTES + len
        if (file.size - ctStart < BackupFormat.TAG_BITS / 8) throw BackupException.CorruptHeader()
        val salt = decode(header.kdf.salt)
        val nonce = decode(header.cipher.nonce)
        if (header.kdf.algorithm != BackupFormat.KDF_ALGORITHM ||
            header.cipher.algorithm != BackupFormat.CIPHER_ALGORITHM ||
            header.cipher.compression != BackupFormat.COMPRESSION ||
            salt.size != BackupFormat.SALT_BYTES || nonce.size != BackupFormat.NONCE_BYTES ||
            header.kdf.iterations !in BackupFormat.MIN_ITERATIONS..BackupFormat.MAX_ITERATIONS
        ) throw BackupException.CorruptHeader()
        return Parsed(header, salt, nonce, ctStart)
    }

    class Parsed(val header: BackupHeader, val salt: ByteArray, val nonce: ByteArray, val ciphertextOffset: Int)

    fun decrypt(file: ByteArray, password: CharArray): DecryptedBackup {
        val parsed = parseHeader(file)
        val key = deriveKey(password, parsed.salt, parsed.header.kdf.iterations)
        try { return decrypt(file, parsed, key) } finally { key.wipe() }
    }

    /** Decrypts with an already derived key (e.g. the Keystore-held auto-backup key). */
    fun decrypt(file: ByteArray, key: DerivedKey): DecryptedBackup {
        val parsed = parseHeader(file)
        if (!parsed.salt.contentEquals(key.salt) || parsed.header.kdf.iterations != key.iterations) {
            throw BackupException.AuthenticationFailed()
        }
        return decrypt(file, parsed, key)
    }

    private fun decrypt(file: ByteArray, parsed: Parsed, key: DerivedKey): DecryptedBackup {
        val plainGz = try {
            val c = cipher(Cipher.DECRYPT_MODE, key.keyBytes, parsed.nonce, file, 0, parsed.ciphertextOffset)
            c.doFinal(file, parsed.ciphertextOffset, file.size - parsed.ciphertextOffset)
        } catch (e: GeneralSecurityException) {
            throw BackupException.AuthenticationFailed()
        }
        return DecryptedBackup(parsed.header, gunzip(plainGz))
    }

    private fun decode(s: String): ByteArray = try { b64d.decode(s) } catch (e: IllegalArgumentException) { throw BackupException.CorruptHeader() }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray, off: Int = 0, len: Int = aad.size): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(BackupFormat.TAG_BITS, nonce))
            updateAAD(aad, off, len)
        }

    private fun gzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    /** Bounded: the data is already authenticated, but a hostile file made with the right key must not exhaust memory. */
    private fun gunzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPInputStream(ByteArrayInputStream(data)).use { input ->
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > BackupFormat.MAX_PAYLOAD_BYTES) throw BackupException.PayloadTooLarge()
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }
}
