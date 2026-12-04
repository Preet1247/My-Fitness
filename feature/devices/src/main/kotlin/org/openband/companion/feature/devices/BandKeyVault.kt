package org.openband.companion.feature.devices

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Per-device storage of the band authentication key the user entered (their own key; OpenBand never fetches or invents
 * one). Nothing here talks to the band or to a server.
 *
 * Rules: the key never goes to the database, to backups or exports, to the log, or to the screen (only
 * [org.openband.companion.core.security.AuthKeyInput.fingerprint]). Forgetting a device deletes its key.
 */
interface BandKeyVault {
    fun has(deviceId: String): Boolean
    fun put(deviceId: String, key: ByteArray)
    /** The key, or null if none is stored or it can no longer be decrypted (e.g. the Keystore key was lost). */
    fun get(deviceId: String): ByteArray?
    fun delete(deviceId: String)
}

/**
 * [BandKeyVault] backed by the Android Keystore: each key is encrypted with AES-256-GCM under a non-exportable Keystore
 * key and written to the no-backup files directory (not copied by Android cloud backup). The file name is a hash of the
 * device id and the device id is bound as GCM associated data, so a blob cannot be swapped onto another device.
 */
class KeystoreBandKeyVault(context: Context) : BandKeyVault {
    private val dir = File(context.applicationContext.noBackupFilesDir, "band_keys")

    private fun file(deviceId: String) = File(dir, sha256Hex(deviceId) + ".bin")

    override fun has(deviceId: String) = file(deviceId).exists()

    @Synchronized
    override fun put(deviceId: String, key: ByteArray) {
        dir.mkdirs()
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, wrapKey())
            updateAAD(deviceId.toByteArray())
        }
        val blob = cipher.iv + cipher.doFinal(key)
        val tmp = File(dir, file(deviceId).name + ".tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(file(deviceId))) { tmp.delete(); error("Could not save the key") }
    }

    @Synchronized
    override fun get(deviceId: String): ByteArray? {
        val f = file(deviceId)
        if (!f.exists()) return null
        return runCatching {
            val blob = f.readBytes()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, wrapKey(), GCMParameterSpec(128, blob, 0, IV_BYTES))
            cipher.updateAAD(deviceId.toByteArray())
            cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
        }.getOrNull()
    }

    @Synchronized
    override fun delete(deviceId: String) { file(deviceId).delete() }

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
        const val KEY_ALIAS = "openband_band_key_wrap_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

/** In-memory vault for tests and previews. */
class InMemoryBandKeyVault : BandKeyVault {
    private val keys = mutableMapOf<String, ByteArray>()
    override fun has(deviceId: String) = deviceId in keys
    override fun put(deviceId: String, key: ByteArray) { keys[deviceId] = key.copyOf() }
    override fun get(deviceId: String) = keys[deviceId]?.copyOf()
    override fun delete(deviceId: String) { keys.remove(deviceId) }
}

internal fun sha256Hex(s: String): String =
    MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

/** What the device screen shows about the key. There is deliberately no "authenticated" value until a real handshake exists. */
enum class KeyStatus(val label: String) {
    NONE("No key entered"),
    STORED("Key stored on this phone (not used yet)"),
    UNREADABLE("Key can't be read; enter it again"),
}

/** Controller used by the device screen: validates, stores and removes keys; never exposes key bytes. */
class BandKeys(private val vault: BandKeyVault) {
    fun status(deviceId: String): KeyStatus = when {
        !vault.has(deviceId) -> KeyStatus.NONE
        vault.get(deviceId) == null -> KeyStatus.UNREADABLE
        else -> KeyStatus.STORED
    }

    fun fingerprint(deviceId: String): String? = vault.get(deviceId)?.let { k ->
        org.openband.companion.core.security.AuthKeyInput.fingerprint(k).also { k.fill(0) }
    }

    /** Returns null on success, or a message for the user. */
    fun save(deviceId: String, text: String): String? =
        when (val r = org.openband.companion.core.security.AuthKeyInput.parse(text)) {
            is org.openband.companion.core.security.AuthKeyInput.Result.Invalid -> r.reason
            is org.openband.companion.core.security.AuthKeyInput.Result.Valid -> try {
                vault.put(deviceId, r.key); null
            } catch (e: Exception) {
                "Could not save the key on this phone"
            } finally { r.key.fill(0) }
        }

    fun remove(deviceId: String) = vault.delete(deviceId)
}
