package org.openband.companion.feature.backup

import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.openband.companion.core.backup.BackupCrypto
import org.openband.companion.core.backup.BackupException
import org.openband.companion.core.backup.BackupHeader
import org.openband.companion.core.backup.BackupMeta
import org.openband.companion.core.backup.DerivedKey
import org.openband.companion.core.database.DataVault
import org.openband.companion.core.database.DatabaseSchema
import org.openband.companion.core.database.ExportBundle

/** Authenticated header plus the decoded data, held in memory until the user confirms or cancels. */
class RestorePreview(val header: BackupHeader, val bundle: ExportBundle)

/** Builds, encrypts, decrypts and restores backups. Everything stays in memory and on-device; no network code. */
class BackupService(private val vault: DataVault, private val appVersion: String) {

    private val json = Json

    private suspend fun snapshotPayload(): Pair<ByteArray, BackupMeta> {
        val bundle = vault.snapshot()
        val bytes = json.encodeToString(ExportBundle.serializer(), bundle).toByteArray(Charsets.UTF_8)
        val meta = BackupMeta(
            appVersion = appVersion,
            createdAtUtc = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
            schemaVersion = DatabaseSchema.VERSION,
            recordCounts = recordCounts(bundle),
        )
        return bytes to meta
    }

    /** Manual backup: a fresh salt per file, key derived from [password]. */
    suspend fun createWithPassword(password: CharArray): ByteArray {
        val (bytes, meta) = snapshotPayload()
        return withContext(Dispatchers.Default) { BackupCrypto.encrypt(bytes, password, meta) }
    }

    /** Auto-backup: uses the Keystore-held key; the file is still restorable with the password alone. */
    suspend fun createWithKey(key: DerivedKey): ByteArray {
        val (bytes, meta) = snapshotPayload()
        return withContext(Dispatchers.Default) { BackupCrypto.encrypt(bytes, key, meta) }
    }

    /**
     * Verifies header, version and authentication tag, then decodes. Nothing is written to the database.
     * @throws BackupException for any problem with the file or password.
     */
    suspend fun open(file: ByteArray, password: CharArray): RestorePreview = withContext(Dispatchers.Default) {
        val d = BackupCrypto.decrypt(file, password)
        if (d.header.schemaVersion > DatabaseSchema.VERSION) throw NewerBackupException(d.header.schemaVersion)
        val bundle = try {
            json.decodeFromString(ExportBundle.serializer(), String(d.payload, Charsets.UTF_8))
        } catch (e: Exception) {
            throw BackupException.CorruptHeader()
        }
        RestorePreview(d.header, bundle)
    }

    /** Replaces all current data in a single transaction. */
    suspend fun restore(preview: RestorePreview) = vault.replaceAll(preview.bundle)

    companion object {
        fun recordCounts(b: ExportBundle): Map<String, Int> = linkedMapOf(
            "devices" to b.devices.size,
            "steps" to b.steps.size,
            "heartRate" to b.heartRate.size,
            "spo2" to b.spo2.size,
            "stress" to b.stress.size,
            "sleepSessions" to b.sleepSessions.size,
            "sleepSegments" to b.sleepSegments.size,
            "workouts" to b.workouts.size,
            "settings" to b.settings.size,
        )
    }
}

class NewerBackupException(val schemaVersion: Int) : Exception("Backup was made by a newer app version")
