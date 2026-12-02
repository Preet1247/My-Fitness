package org.openband.companion.core.backup

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A file found in the auto-backup folder. */
data class BackupFileInfo(val name: String, val lastModifiedMs: Long)

object BackupFiles {
    private const val PREFIX = "openband-backup-"
    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm")

    /** `openband-backup-YYYYMMDD-HHmm.obk` in the given zone (the phone's zone in the app). */
    fun fileName(epochMs: Long, zone: ZoneId): String =
        PREFIX + stamp.format(Instant.ofEpochMilli(epochMs).atZone(zone)) + "." + BackupFormat.FILE_EXTENSION

    /** Only files that look like our backups are ever considered for deletion. */
    fun isBackupName(name: String): Boolean =
        name.startsWith(PREFIX) && name.endsWith("." + BackupFormat.FILE_EXTENSION)

    /**
     * Names to delete so that only the newest [keep] backups remain. Files not matching the backup
     * name pattern are never returned. Newest = latest modified time, ties broken by name (the
     * timestamp in the name sorts lexicographically). [keep] below 1 is treated as 1.
     */
    fun selectForDeletion(files: List<BackupFileInfo>, keep: Int): List<String> {
        val k = keep.coerceAtLeast(1)
        return files.filter { isBackupName(it.name) }
            .sortedWith(compareByDescending<BackupFileInfo> { it.lastModifiedMs }.thenByDescending { it.name })
            .drop(k)
            .map { it.name }
    }
}
