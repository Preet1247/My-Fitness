package org.openband.companion.core.backup

import kotlinx.serialization.Serializable

/** Why a backup could not be read. Messages never contain the password, key or user data. */
sealed class BackupException(message: String) : Exception(message) {
    /** Missing magic or truncated: this is not an OpenBand backup. */
    class NotABackup : BackupException("Not an OpenBand backup file")
    class CorruptHeader : BackupException("Backup header is damaged")
    class UnsupportedVersion(val found: Int) : BackupException("Unsupported backup format version $found")
    /** GCM tag mismatch: wrong password, or header/ciphertext was modified. The two cannot be told apart. */
    class AuthenticationFailed : BackupException("Wrong password, or the backup file is damaged")
    class PayloadTooLarge : BackupException("Backup payload is too large")
}

@Serializable
data class KdfParams(
    val algorithm: String = BackupFormat.KDF_ALGORITHM,
    val iterations: Int,
    /** Base64 (standard), 16 bytes. */
    val salt: String,
)

@Serializable
data class CipherParams(
    val algorithm: String = BackupFormat.CIPHER_ALGORITHM,
    /** Base64 (standard), 12 bytes. */
    val nonce: String,
    val compression: String = BackupFormat.COMPRESSION,
)

/** Plaintext header. It is authenticated (GCM additional data) but not encrypted. */
@Serializable
data class BackupHeader(
    val formatVersion: Int,
    val appVersion: String,
    /** ISO-8601 UTC, e.g. 2026-12-01T10:15:00Z. */
    val createdAtUtc: String,
    /** Room schema version of the data inside. */
    val schemaVersion: Int,
    val recordCounts: Map<String, Int>,
    val kdf: KdfParams,
    val cipher: CipherParams,
)

/** What the caller supplies about the data; salt/nonce/KDF are filled in by [BackupCrypto]. */
data class BackupMeta(
    val appVersion: String,
    val createdAtUtc: String,
    val schemaVersion: Int,
    val recordCounts: Map<String, Int>,
)

/** Result of a successful (authenticated) decryption. */
class DecryptedBackup(val header: BackupHeader, val payload: ByteArray)

object BackupFormat {
    /** File magic, ASCII "OBK1". */
    val MAGIC: ByteArray = byteArrayOf(0x4F, 0x42, 0x4B, 0x31)
    const val FORMAT_VERSION = 1
    const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    const val CIPHER_ALGORITHM = "AES-256-GCM"
    const val COMPRESSION = "gzip"
    const val SALT_BYTES = 16
    const val NONCE_BYTES = 12
    const val KEY_BYTES = 32
    const val TAG_BITS = 128
    const val DEFAULT_ITERATIONS = 310_000
    const val MIN_ITERATIONS = 310_000
    const val MAX_ITERATIONS = 10_000_000
    const val MAX_HEADER_BYTES = 64 * 1024
    const val MAX_PAYLOAD_BYTES = 256 * 1024 * 1024
    const val MIN_PASSWORD_LENGTH = 8
    const val FILE_EXTENSION = "obk"
}
