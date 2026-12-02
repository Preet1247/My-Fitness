package org.openband.companion.core.backup

import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupFilesTest {
    private fun f(n: String, t: Long) = BackupFileInfo(n, t)

    @Test fun fileName() {
        // 2026-12-01T10:15:00Z
        assertEquals("openband-backup-20261201-1015.obk", BackupFiles.fileName(1_796_120_100_000L, ZoneOffset.UTC))
    }

    @Test fun keepsNewestN() {
        val files = (1..10).map { f("openband-backup-2026120$it-0800.obk", it * 1000L) }
        val del = BackupFiles.selectForDeletion(files, 7)
        assertEquals(3, del.size)
        assertEquals(setOf(files[0].name, files[1].name, files[2].name), del.toSet())
    }

    @Test fun nothingToDeleteWhenFewer() {
        assertTrue(BackupFiles.selectForDeletion(listOf(f("openband-backup-20261201-0800.obk", 1)), 7).isEmpty())
    }

    @Test fun neverTouchesForeignFiles() {
        val files = listOf(
            f("holiday.jpg", 1), f("notes.txt", 2), f("openband-backup-20261201-0800.obk", 3),
            f("openband-backup-20261202-0800.obk", 4), f("openband-backup-x.zip", 0),
        )
        assertEquals(listOf("openband-backup-20261201-0800.obk"), BackupFiles.selectForDeletion(files, 1))
    }

    @Test fun zeroModifiedTimesFallBackToName() {
        val files = listOf(
            f("openband-backup-20261201-0800.obk", 0), f("openband-backup-20261203-0800.obk", 0),
            f("openband-backup-20261202-0800.obk", 0),
        )
        assertEquals(listOf("openband-backup-20261201-0800.obk"), BackupFiles.selectForDeletion(files, 2))
    }

    @Test fun keepBelowOneIsOne() {
        val files = listOf(f("openband-backup-20261201-0800.obk", 1), f("openband-backup-20261202-0800.obk", 2))
        assertEquals(listOf("openband-backup-20261201-0800.obk"), BackupFiles.selectForDeletion(files, 0))
    }
}
