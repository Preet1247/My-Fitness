package org.openband.companion.feature.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.openband.companion.core.backup.BackupFormat
import org.openband.companion.core.backup.DerivedKey

/**
 * Keeps the auto-backup key (PBKDF2 output, its salt and iteration count) wrapped by a non-exportable
 * Android Keystore AES-GCM key, so scheduled runs need no password. The password itself is never stored.
 * The blob lives in the no-backup files dir. Restoring a file still needs only the password, because the
 * salt and iteration count are in every file's header.
 */
class AutoBackupKeyStore(context: Context) {
    private val file = File(context.applicationContext.noBackupFilesDir, "auto_backup_key.bin")

    val exists: Boolean get() = file.exists()

    @Synchronized
    fun save(key: DerivedKey) {
        val plain = ByteBuffer.allocate(4 + key.salt.size + key.keyBytes.size)
            .putInt(key.iterations).put(key.salt).put(key.keyBytes).array()
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, wrapKey()) }
            file.writeBytes(cipher.iv + cipher.doFinal(plain))
        } finally {
            plain.fill(0)
        }
    }

    /** Null when no key is stored or the Keystore key is gone/unusable (e.g. after a device reset). */
    @Synchronized
    fun load(): DerivedKey? {
        if (!file.exists()) return null
        return try {
            val blob = file.readBytes()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, blob, 0, IV_BYTES))
            val plain = cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
            try {
                val buf = ByteBuffer.wrap(plain)
                val iterations = buf.int
                val salt = ByteArray(BackupFormat.SALT_BYTES).also { buf.get(it) }
                val key = ByteArray(BackupFormat.KEY_BYTES).also { buf.get(it) }
                DerivedKey(key, salt, iterations)
            } finally {
                plain.fill(0)
            }
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
        runCatching { KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(KEY_ALIAS) }
    }

    private fun wrapKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "openband_autobackup_wrap_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
