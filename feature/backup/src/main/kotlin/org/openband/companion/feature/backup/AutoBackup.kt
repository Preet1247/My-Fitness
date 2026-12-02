package org.openband.companion.feature.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openband.companion.core.backup.BackupFileInfo
import org.openband.companion.core.backup.BackupFiles
import org.openband.companion.core.database.DataVault
import org.openband.companion.core.database.SecureDatabase

internal fun Context.appVersionName(): String =
    runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "unknown"

/** Writes one backup into the chosen folder and applies the retention rule. Used by the worker and "Back up now". */
object AutoBackupRunner {

    suspend fun run(context: Context, nowMs: Long = System.currentTimeMillis()): AutoStatus = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val settings = BackupSettings(app)
        val s = settings.load()
        val status = try {
            runInternal(app, s, nowMs)
        } catch (e: IOException) {
            AutoStatus.FOLDER_UNAVAILABLE
        } catch (e: Exception) {
            AutoStatus.FAILED
        }
        settings.recordResult(status, nowMs)
        status
    }

    private suspend fun runInternal(app: Context, s: AutoBackupSettings, nowMs: Long): AutoStatus {
        val tree = s.folder
        if (!s.enabled || tree == null) return AutoStatus.FAILED
        val resolver = app.contentResolver
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isWritePermission }) return AutoStatus.FOLDER_UNAVAILABLE
        val key = AutoBackupKeyStore(app).load() ?: return AutoStatus.KEY_MISSING
        try {
            val service = BackupService(DataVault(SecureDatabase.get(app)), app.appVersionName())
            val bytes = service.createWithKey(key)
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val name = BackupFiles.fileName(nowMs, ZoneId.systemDefault())
            val doc = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
                ?: return AutoStatus.FOLDER_UNAVAILABLE
            try {
                (resolver.openOutputStream(doc, "wt") ?: throw IOException("cannot open")).use { it.write(bytes) }
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, doc) } // never leave a partial file
                throw e
            }
            applyRetention(app, tree, s.keep)
            return AutoStatus.OK
        } finally {
            key.wipe()
        }
    }

    /** Deletes the oldest backups in the folder beyond [keep]. Only `openband-backup-*.obk` names are touched. */
    private fun applyRetention(app: Context, tree: Uri, keep: Int) {
        val resolver = app.contentResolver
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val ids = HashMap<String, String>()
        val files = ArrayList<BackupFileInfo>()
        resolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(3) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                val name = c.getString(1) ?: continue
                ids[name] = c.getString(0)
                files += BackupFileInfo(name, if (c.isNull(2)) 0 else c.getLong(2))
            }
        }
        for (name in BackupFiles.selectForDeletion(files, keep)) {
            val id = ids[name] ?: continue
            runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
        }
    }
}

/** Periodic worker. Constraint: battery not low only (no network constraint; nothing here uses the network). */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when (AutoBackupRunner.run(applicationContext)) {
            AutoStatus.FAILED, AutoStatus.FOLDER_UNAVAILABLE -> if (runAttemptCount < 2) Result.retry() else Result.success()
            else -> Result.success()
        }
}

object AutoBackupScheduler {
    private const val UNIQUE_NAME = "openband-auto-backup"

    fun schedule(context: Context, frequency: Frequency) {
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(frequency.days, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_NAME)
    }
}
