package org.openband.companion.feature.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openband.companion.core.backup.BackupCrypto
import org.openband.companion.core.backup.BackupException
import org.openband.companion.core.backup.BackupFormat
import org.openband.companion.core.backup.BackupFiles
import org.openband.companion.core.database.DataVault

/** Restore confirmation content; derived only from an authenticated header. */
data class RestoreSummary(val createdAt: String, val appVersion: String, val counts: List<Pair<String, Int>>)

data class BackupUiState(
    val busy: Boolean = false,
    val message: String? = null,
    val auto: AutoBackupSettings = AutoBackupSettings(),
    val autoKeyPresent: Boolean = false,
    /** Folder picked but auto-backup not yet enabled: waiting for the password. */
    val pendingFolder: Uri? = null,
    val restoreSummary: RestoreSummary? = null,
)

class BackupViewModel(
    private val appContext: Context,
    private val vault: () -> DataVault,
) : ViewModel() {

    private val settings = BackupSettings(appContext)
    private val keyStore = AutoBackupKeyStore(appContext)
    private val service by lazy { BackupService(vault(), appContext.appVersionName()) }

    private val _state = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = _state

    // Secrets and bulky data stay out of UI state.
    private var pendingCreatePassword: CharArray? = null
    private var pendingRestore: RestorePreview? = null

    init { refresh() }

    fun refresh() {
        _state.update { it.copy(auto = settings.load(), autoKeyPresent = keyStore.exists) }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun say(text: String) = _state.update { it.copy(message = text, busy = false) }

    // ---- manual backup ----

    fun setCreatePassword(password: CharArray) {
        pendingCreatePassword?.fill('\u0000')
        pendingCreatePassword = password
    }

    fun suggestedFileName(): String = BackupFiles.fileName(System.currentTimeMillis(), ZoneId.systemDefault())

    fun createBackup(open: () -> OutputStream?) {
        val password = pendingCreatePassword
        pendingCreatePassword = null
        if (password == null) return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                val bytes = service.createWithPassword(password)
                withContext(Dispatchers.IO) { (open() ?: error("cannot open")).use { it.write(bytes) } }
                settings.recordManualBackup(System.currentTimeMillis())
                say("Backup saved. Keep your password safe: without it the backup cannot be opened.")
            } catch (e: Exception) {
                say("Backup failed (${e.javaClass.simpleName}). Nothing was changed.")
            } finally {
                password.fill('\u0000')
            }
        }
    }

    fun cancelCreate() {
        pendingCreatePassword?.fill('\u0000')
        pendingCreatePassword = null
    }

    // ---- restore ----

    fun inspect(read: () -> InputStream?, password: CharArray) {
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) { readBounded(read) }
                val preview = service.open(file, password)
                pendingRestore = preview
                val h = preview.header
                _state.update {
                    it.copy(
                        busy = false,
                        restoreSummary = RestoreSummary(
                            createdAt = formatTime(h.createdAtUtc),
                            appVersion = h.appVersion,
                            counts = h.recordCounts.entries.map { e -> e.key to e.value },
                        ),
                    )
                }
            } catch (e: BackupException) {
                say(describe(e))
            } catch (e: NewerBackupException) {
                say("This backup was made by a newer version of the app. Update the app first. Nothing was changed.")
            } catch (e: Exception) {
                say("Could not read the file (${e.javaClass.simpleName}). Nothing was changed.")
            } finally {
                password.fill('\u0000')
            }
        }
    }

    fun confirmRestore() {
        val preview = pendingRestore ?: return
        pendingRestore = null
        _state.update { it.copy(busy = true, restoreSummary = null) }
        viewModelScope.launch {
            try {
                service.restore(preview) // single transaction: all or nothing
                say("Restore complete. Current data was replaced by the backup.")
            } catch (e: Exception) {
                say("Restore failed (${e.javaClass.simpleName}). Your current data was not changed.")
            }
        }
    }

    fun cancelRestore() {
        pendingRestore = null
        _state.update { it.copy(restoreSummary = null) }
    }

    // ---- automatic backup ----

    fun folderPicked(context: Context, tree: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.onFailure { say("Could not keep access to that folder. Pick another one."); return }
        _state.update { it.copy(pendingFolder = tree) }
    }

    fun cancelPendingFolder() {
        val tree = _state.value.pendingFolder ?: return
        // Release the grant unless it is the folder already in use.
        if (settings.load().folder != tree) releasePermission(tree)
        _state.update { it.copy(pendingFolder = null) }
    }

    /** Called with the password the user chose for automatic backups (also used to change it). */
    fun enableAuto(password: CharArray) {
        val folder = _state.value.pendingFolder ?: settings.load().folder ?: return
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            try {
                val key = withContext(Dispatchers.Default) { BackupCrypto.deriveNewKey(password) }
                try { keyStore.save(key) } finally { key.wipe() }
                val old = settings.load()
                if (old.folder != null && old.folder != folder) releasePermission(old.folder)
                settings.save(old.copy(enabled = true, folder = folder))
                AutoBackupScheduler.schedule(appContext, settings.load().frequency)
                _state.update { it.copy(pendingFolder = null) }
                refresh()
                say("Automatic backups are on. Remember this password: you need it to restore.")
            } catch (e: Exception) {
                say("Could not turn on automatic backups (${e.javaClass.simpleName}).")
            } finally {
                password.fill('\u0000')
            }
        }
    }

    fun disableAuto() {
        val old = settings.load()
        AutoBackupScheduler.cancel(appContext)
        keyStore.clear()
        old.folder?.let(::releasePermission)
        settings.save(old.copy(enabled = false, folder = null))
        refresh()
        say("Automatic backups are off. Existing backup files were left where they are.")
    }

    fun setFrequency(f: Frequency) {
        val s = settings.load()
        settings.save(s.copy(frequency = f))
        if (s.enabled) AutoBackupScheduler.schedule(appContext, f)
        refresh()
    }

    fun setKeep(n: Int) {
        settings.save(settings.load().copy(keep = n.coerceIn(AutoBackupSettings.MIN_KEEP, AutoBackupSettings.MAX_KEEP)))
        refresh()
    }

    fun backupNow() {
        _state.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            val status = AutoBackupRunner.run(appContext)
            refresh()
            say(statusText(status))
        }
    }

    private fun releasePermission(uri: Uri) {
        runCatching {
            appContext.contentResolver.releasePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
    }

    private fun readBounded(read: () -> InputStream?): ByteArray {
        val input = read() ?: error("cannot open")
        input.use {
            val limit = BackupFormat.MAX_PAYLOAD_BYTES + BackupFormat.MAX_HEADER_BYTES
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                if (out.size() + n > limit) throw BackupException.PayloadTooLarge()
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }

    companion object {
        fun describe(e: BackupException): String = when (e) {
            is BackupException.NotABackup -> "That file is not an OpenBand backup. Nothing was changed."
            is BackupException.CorruptHeader -> "The backup file is damaged. Nothing was changed."
            is BackupException.UnsupportedVersion -> "This backup uses format version ${e.found}, which this app cannot read. Nothing was changed."
            is BackupException.AuthenticationFailed -> "Wrong password, or the file was changed or damaged. Nothing was changed."
            is BackupException.PayloadTooLarge -> "The backup is too large to restore. Nothing was changed."
        }

        fun statusText(s: AutoStatus): String = when (s) {
            AutoStatus.NEVER -> "No automatic backup has run yet"
            AutoStatus.OK -> "Backup saved"
            AutoStatus.FOLDER_UNAVAILABLE -> "Folder unavailable. Pick the folder again."
            AutoStatus.KEY_MISSING -> "Backup key lost (device reset?). Set the password again."
            AutoStatus.FAILED -> "Backup failed"
        }

        fun formatTime(utcIso: String): String = runCatching {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .format(Instant.parse(utcIso).atZone(ZoneId.systemDefault()))
        }.getOrDefault(utcIso)

        fun formatMillis(ms: Long): String = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

        fun factory(context: Context, vault: () -> DataVault) =
            viewModelFactory { initializer { BackupViewModel(context.applicationContext, vault) } }
    }
}
