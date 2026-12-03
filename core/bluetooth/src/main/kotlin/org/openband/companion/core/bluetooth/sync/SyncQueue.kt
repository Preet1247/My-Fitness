package org.openband.companion.core.bluetooth.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.openband.companion.core.protocol.Unverified

/** Identity of one stored record. Writes are idempotent on this key, so re-fetching a page never duplicates rows. */
data class RecordKey(val deviceId: String, val dataType: String, val timestampMs: Long)

/** One decoded record from the band. [payload] is opaque to the queue. */
class SyncRecord(val key: RecordKey, val payload: ByteArray = ByteArray(0))

/** A page of records plus the cursor to resume from; `nextCursorMs == null` means the stream is finished. */
class SyncPage(val records: List<SyncRecord>, val nextCursorMs: Long?)

data class SyncJob(val deviceId: String, val dataType: String) {
    val id: String get() = "$deviceId/$dataType"
}

/**
 * Where records come from. @Unverified: no band command is implemented, because no read path has been
 * verified against a real band yet (CLAUDE.md). [DisabledSyncSource] is the only production implementation.
 */
@Unverified("BLE_PROTOCOL.md section 5: health sync flow is statically traced only; no band traffic captured")
interface SyncSource {
    suspend fun fetchPage(job: SyncJob, cursorMs: Long): SyncPage
}

class SyncDisabledException : Exception("Band sync is disabled until the read path is verified on a real band")

object DisabledSyncSource : SyncSource {
    override suspend fun fetchPage(job: SyncJob, cursorMs: Long): SyncPage = throw SyncDisabledException()
}

/** Destination of records. [writeIdempotent] returns how many records were NEW (not already stored). */
interface RecordSink {
    suspend fun writeIdempotent(records: List<SyncRecord>): Int
}

/** Persisted resume points, one per (device, data type): the cursor of the first record NOT yet stored. */
interface CheckpointStore {
    suspend fun load(deviceId: String, dataType: String): Long?
    suspend fun save(deviceId: String, dataType: String, cursorMs: Long, updatedAtMs: Long)
    suspend fun clear(deviceId: String)
}

sealed interface SyncProgress {
    data object Idle : SyncProgress
    data class Running(val job: SyncJob, val pages: Int, val written: Int) : SyncProgress
    data class Finished(val results: List<SyncResult>) : SyncProgress
}

sealed interface SyncResult {
    val job: SyncJob
    data class Completed(override val job: SyncJob, val pages: Int, val written: Int, val rejected: Int, val atMs: Long) : SyncResult
    /** The job stopped early. The checkpoint of the last fully stored page is kept, so a retry resumes there. */
    data class Failed(override val job: SyncJob, val reason: String, val written: Int) : SyncResult
}

/**
 * Sequential sync queue with resumable progress.
 *
 * Per page: validate -> de-duplicate within the page -> `sink.writeIdempotent` -> save checkpoint. The checkpoint
 * is saved only AFTER the page is stored, so a crash between the two re-fetches that page (at-least-once), and
 * idempotent writes keyed by [RecordKey] make the effect exactly-once. Jobs already waiting are not queued twice.
 */
class SyncQueue(
    private val source: SyncSource,
    private val sink: RecordSink,
    private val checkpoints: CheckpointStore,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val maxRecordsPerPage: Int = 10_000,
    private val maxPages: Int = 10_000,
) {
    private val pending = LinkedHashMap<String, SyncJob>()
    private val lock = Mutex()
    private val runLock = Mutex()
    private val _progress = MutableStateFlow<SyncProgress>(SyncProgress.Idle)
    val progress: StateFlow<SyncProgress> = _progress.asStateFlow()

    /** @return false when an identical job is already waiting. */
    suspend fun enqueue(job: SyncJob): Boolean = lock.withLock { pending.putIfAbsent(job.id, job) == null }

    suspend fun pendingJobs(): List<SyncJob> = lock.withLock { pending.values.toList() }

    /** Drains the queue; jobs enqueued meanwhile are processed too. Only one drain runs at a time. */
    suspend fun runAll(): List<SyncResult> = runLock.withLock {
        val results = ArrayList<SyncResult>()
        while (true) {
            val job = lock.withLock { pending.values.firstOrNull()?.also { pending.remove(it.id) } } ?: break
            results += runJob(job)
        }
        _progress.value = SyncProgress.Finished(results)
        results
    }

    private suspend fun runJob(job: SyncJob): SyncResult {
        var cursor = checkpoints.load(job.deviceId, job.dataType) ?: 0L
        var pages = 0
        var written = 0
        var rejected = 0
        _progress.value = SyncProgress.Running(job, pages, written)
        try {
            while (true) {
                if (pages >= maxPages) return SyncResult.Failed(job, "too many pages", written)
                val page = source.fetchPage(job, cursor)
                if (page.records.size > maxRecordsPerPage) return SyncResult.Failed(job, "page too large (${page.records.size})", written)
                val now = clockMs()
                val valid = page.records.filter { valid(it, job, now) }
                rejected += page.records.size - valid.size
                // Last record wins for a repeated key inside one page.
                val unique = LinkedHashMap<RecordKey, SyncRecord>().also { m -> valid.forEach { m[it.key] = it } }.values.toList()
                if (unique.isNotEmpty()) written += sink.writeIdempotent(unique)
                pages++
                val next = page.nextCursorMs
                if (next != null && next <= cursor) return SyncResult.Failed(job, "cursor did not advance", written)
                val newCursor = next ?: (unique.maxOfOrNull { it.key.timestampMs + 1 } ?: cursor)
                if (newCursor > cursor) checkpoints.save(job.deviceId, job.dataType, newCursor, now)
                cursor = newCursor
                _progress.value = SyncProgress.Running(job, pages, written)
                if (next == null) return SyncResult.Completed(job, pages, written, rejected, clockMs())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Never put exception messages from the band path into UI/logs verbatim beyond the class name.
            return SyncResult.Failed(job, e.message?.takeIf { e is SyncDisabledException } ?: e::class.simpleName.orEmpty(), written)
        }
    }

    private fun valid(r: SyncRecord, job: SyncJob, now: Long): Boolean =
        r.key.deviceId == job.deviceId && r.key.dataType == job.dataType &&
            r.key.timestampMs > 0 && r.key.timestampMs <= now + 24 * 3_600_000L && r.payload.size <= 4096
}
