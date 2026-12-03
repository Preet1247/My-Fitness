package org.openband.companion.core.bluetooth

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openband.companion.core.bluetooth.sync.CheckpointStore
import org.openband.companion.core.bluetooth.sync.DisabledSyncSource
import org.openband.companion.core.bluetooth.sync.RecordKey
import org.openband.companion.core.bluetooth.sync.RecordSink
import org.openband.companion.core.bluetooth.sync.SyncJob
import org.openband.companion.core.bluetooth.sync.SyncPage
import org.openband.companion.core.bluetooth.sync.SyncQueue
import org.openband.companion.core.bluetooth.sync.SyncRecord
import org.openband.companion.core.bluetooth.sync.SyncResult
import org.openband.companion.core.bluetooth.sync.SyncSource

private class MemSink : RecordSink {
    val rows = LinkedHashMap<RecordKey, ByteArray>()
    var writes = 0
    override suspend fun writeIdempotent(records: List<SyncRecord>): Int {
        writes++
        var added = 0
        records.forEach { if (rows.put(it.key, it.payload) == null) added++ }
        return added
    }
}

private class MemCheckpoints : CheckpointStore {
    val map = HashMap<String, Long>()
    override suspend fun load(deviceId: String, dataType: String) = map["$deviceId/$dataType"]
    override suspend fun save(deviceId: String, dataType: String, cursorMs: Long, updatedAtMs: Long) { map["$deviceId/$dataType"] = cursorMs }
    override suspend fun clear(deviceId: String) { map.keys.removeAll { it.startsWith("$deviceId/") } }
}

/** Serves timestamps 1000, 2000, ... in pages of 2. Optionally fails when asked for a page starting at [failAt]. */
private class FakeSource(private val total: Int = 6, var failAt: Long? = null, val duplicateInPage: Boolean = false) : SyncSource {
    val requestedCursors = mutableListOf<Long>()
    override suspend fun fetchPage(job: SyncJob, cursorMs: Long): SyncPage {
        requestedCursors += cursorMs
        if (failAt == cursorMs) throw IllegalStateException("link lost")
        val all = (1..total).map { it * 1000L }
        val chunk = all.filter { it >= cursorMs }.take(2)
        val recs = chunk.map { SyncRecord(RecordKey(job.deviceId, job.dataType, it)) }.let { if (duplicateInPage && it.isNotEmpty()) it + it.first() else it }
        val next = all.firstOrNull { it > (chunk.lastOrNull() ?: Long.MAX_VALUE) }
        return SyncPage(recs, next)
    }
}

class SyncQueueTest {
    private val job = SyncJob("dev1", "steps")

    private fun queue(src: SyncSource, sink: MemSink, cp: MemCheckpoints) = SyncQueue(src, sink, cp, clockMs = { 100_000 })

    @Test fun fullSyncStoresEverythingOnceAndSavesCheckpoint() = runTest {
        val sink = MemSink(); val cp = MemCheckpoints()
        val q = queue(FakeSource(), sink, cp)
        assertTrue(q.enqueue(job))
        val r = q.runAll().single() as SyncResult.Completed
        assertEquals(6, sink.rows.size)
        assertEquals(6, r.written)
        assertEquals(3, r.pages)
        assertEquals(6001L, cp.map["dev1/steps"])
    }

    @Test fun duplicateEnqueueIsIgnoredWhileWaiting() = runTest {
        val q = queue(FakeSource(), MemSink(), MemCheckpoints())
        assertTrue(q.enqueue(job)); assertFalse(q.enqueue(job))
        assertEquals(1, q.pendingJobs().size)
    }

    @Test fun interruptedSyncResumesFromCheckpointWithoutDuplicates() = runTest {
        val sink = MemSink(); val cp = MemCheckpoints()
        val src = FakeSource(failAt = 3000L)
        val q = queue(src, sink, cp)
        q.enqueue(job)
        val failed = q.runAll().single() as SyncResult.Failed
        assertEquals(2, sink.rows.size)
        assertEquals(2, failed.written)
        assertEquals(3000L, cp.map["dev1/steps"])

        src.failAt = null; src.requestedCursors.clear()
        q.enqueue(job)
        val ok = q.runAll().single() as SyncResult.Completed
        assertEquals(3000L, src.requestedCursors.first()) // resumed, did not restart at 0
        assertEquals(6, sink.rows.size)
        assertEquals(4, ok.written)
    }

    @Test fun refetchingTheSamePageIsIdempotent() = runTest {
        val sink = MemSink(); val cp = MemCheckpoints()
        val q = queue(FakeSource(), sink, cp)
        q.enqueue(job); q.runAll()
        cp.clear("dev1") // simulate a lost checkpoint (crash between page store and checkpoint save)
        q.enqueue(job); val again = q.runAll().single() as SyncResult.Completed
        assertEquals(6, sink.rows.size)
        assertEquals(0, again.written)
    }

    @Test fun duplicatesInsideOnePageAreCollapsed() = runTest {
        val sink = MemSink()
        val q = queue(FakeSource(total = 2, duplicateInPage = true), sink, MemCheckpoints())
        q.enqueue(job)
        val r = q.runAll().single() as SyncResult.Completed
        assertEquals(2, sink.rows.size); assertEquals(2, r.written)
    }

    @Test fun invalidRecordsAreRejected() = runTest {
        val src = object : SyncSource {
            override suspend fun fetchPage(job: SyncJob, cursorMs: Long) = SyncPage(
                listOf(
                    SyncRecord(RecordKey(job.deviceId, job.dataType, 5_000)),
                    SyncRecord(RecordKey("other", job.dataType, 5_000)),                  // wrong device
                    SyncRecord(RecordKey(job.deviceId, job.dataType, -1)),                // bad timestamp
                    SyncRecord(RecordKey(job.deviceId, job.dataType, 9_999_999_999_999)), // far future
                    SyncRecord(RecordKey(job.deviceId, job.dataType, 6_000), ByteArray(5000)), // oversize
                ),
                null,
            )
        }
        val sink = MemSink()
        val q = queue(src, sink, MemCheckpoints())
        q.enqueue(job)
        val r = q.runAll().single() as SyncResult.Completed
        assertEquals(1, sink.rows.size); assertEquals(4, r.rejected)
    }

    @Test fun nonAdvancingCursorFailsInsteadOfLooping() = runTest {
        val src = object : SyncSource {
            override suspend fun fetchPage(job: SyncJob, cursorMs: Long) = SyncPage(emptyList(), cursorMs)
        }
        val q = queue(src, MemSink(), MemCheckpoints())
        q.enqueue(job)
        assertTrue(q.runAll().single() is SyncResult.Failed)
    }

    @Test fun productionSourceIsDisabled() = runTest {
        val q = queue(DisabledSyncSource, MemSink(), MemCheckpoints())
        q.enqueue(job)
        val f = q.runAll().single() as SyncResult.Failed
        assertTrue(f.reason.contains("disabled"))
    }
}
