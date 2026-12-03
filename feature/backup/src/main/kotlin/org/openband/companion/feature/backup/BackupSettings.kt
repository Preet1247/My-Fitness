package org.openband.companion.feature.backup

import android.content.Context
import android.net.Uri

enum class Frequency(val days: Long, val label: String) { DAILY(1, "Daily"), WEEKLY(7, "Weekly") }

enum class AutoStatus { NEVER, OK, FOLDER_UNAVAILABLE, KEY_MISSING, FAILED }

data class AutoBackupSettings(
    val enabled: Boolean = false,
    val folder: Uri? = null,
    val frequency: Frequency = Frequency.DAILY,
    val keep: Int = DEFAULT_KEEP,
    val lastAttemptMs: Long = 0,
    val lastSuccessMs: Long = 0,
    val lastStatus: AutoStatus = AutoStatus.NEVER,
) {
    companion object { const val DEFAULT_KEEP = 7; const val MIN_KEEP = 1; const val MAX_KEEP = 60 }
}

/** Auto-backup preferences. Plain SharedPreferences: no secrets, and excluded from cloud backup by the manifest rules. */
class BackupSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("backup_settings", Context.MODE_PRIVATE)

    fun load(): AutoBackupSettings = AutoBackupSettings(
        enabled = prefs.getBoolean("enabled", false),
        folder = prefs.getString("folder", null)?.let(Uri::parse),
        frequency = prefs.getString("frequency", null)?.let { runCatching { Frequency.valueOf(it) }.getOrNull() } ?: Frequency.DAILY,
        keep = prefs.getInt("keep", AutoBackupSettings.DEFAULT_KEEP)
            .coerceIn(AutoBackupSettings.MIN_KEEP, AutoBackupSettings.MAX_KEEP),
        lastAttemptMs = prefs.getLong("lastAttemptMs", 0),
        lastSuccessMs = prefs.getLong("lastSuccessMs", 0),
        lastStatus = prefs.getString("lastStatus", null)?.let { runCatching { AutoStatus.valueOf(it) }.getOrNull() } ?: AutoStatus.NEVER,
    )

    fun save(s: AutoBackupSettings) {
        prefs.edit()
            .putBoolean("enabled", s.enabled)
            .putString("folder", s.folder?.toString())
            .putString("frequency", s.frequency.name)
            .putInt("keep", s.keep)
            .apply()
    }

    /** Time of the last successful manual backup, or null when none was made. */
    fun lastManualBackupMs(): Long? = prefs.getLong("lastManualMs", 0).takeIf { it > 0 }

    fun recordManualBackup(nowMs: Long) { prefs.edit().putLong("lastManualMs", nowMs).apply() }

    fun recordResult(status: AutoStatus, nowMs: Long) {
        val e = prefs.edit().putLong("lastAttemptMs", nowMs).putString("lastStatus", status.name)
        if (status == AutoStatus.OK) e.putLong("lastSuccessMs", nowMs)
        e.apply()
    }
}
