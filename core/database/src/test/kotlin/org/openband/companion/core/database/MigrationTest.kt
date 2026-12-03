package org.openband.companion.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Builds a real version-2 database from the exported Room schema (schemas/.../2.json), fills it, then lets Room
 * open it as the current version via [MIGRATION_2_3] and [MIGRATION_3_4]. Room validates the migrated tables against the current entities, so a
 * wrong column/index/primary key in the migration fails here (IllegalStateException "Migration didn't properly handle").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val dbName = "migration-test.db"

    @Before fun clean() { context.deleteDatabase(dbName) }
    @After fun cleanup() { context.deleteDatabase(dbName) }

    private fun schemaFile(version: Int) =
        File("schemas/org.openband.companion.core.database.AppDatabase/$version.json").takeIf { it.exists() }
            ?: File("core/database/schemas/org.openband.companion.core.database.AppDatabase/$version.json")

    private fun createV2(): Unit = createAt(2)

    private fun createAt(version: Int): Unit {
        val json = JSONObject(schemaFile(version).readText()).getJSONObject("database")
        val path = context.getDatabasePath(dbName).also { it.parentFile?.mkdirs() }
        val raw = SQLiteDatabase.openOrCreateDatabase(path, null)
        val entities = json.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i)
            val table = e.getString("tableName")
            raw.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", table))
            val idx = e.optJSONArray("indices")
            if (idx != null) for (j in 0 until idx.length()) raw.execSQL(idx.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
        }
        if (version >= 3) raw.execSQL("INSERT INTO device (id, name, address, model, addedAtMs, lastSyncMs, autoReconnect, capabilities) VALUES ('d1', 'Band', 'AA:BB:CC:DD:EE:FF', 'Smart Band', 1000, 2000, 0, '')")
        else raw.execSQL("INSERT INTO device (id, name, address, model, addedAtMs, lastSyncMs) VALUES ('d1', 'Band', 'AA:BB:CC:DD:EE:FF', 'Smart Band', 1000, 2000)")
        raw.execSQL("INSERT INTO step_sample (deviceId, timestampMs, steps, isDemo) VALUES ('d1', 5000, 42, 0)")
        raw.version = version
        raw.close()
    }

    private fun openV3() = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
        .allowMainThreadQueries()
        .build()

    @Test fun schemaFilesForV2AndV3Exist() {
        assertTrue(schemaFile(2).exists())
        assertTrue("run the build once to export schemas/3.json", schemaFile(3).exists())
        assertTrue("run the build once to export schemas/4.json", schemaFile(4).exists())
        assertEquals(4, DatabaseSchema.VERSION)
    }

    @Test fun migration3To4AddsTimeIndicesAndRangeQueriesUseThem() = runBlocking {
        createAt(3)
        val db = openV3()
        try {
            assertEquals(1, db.stepDao().all().size)
            val sdb = db.openHelper.readableDatabase
            fun plan(sql: String): String = sdb.query("EXPLAIN QUERY PLAN $sql").use { c ->
                buildString { while (c.moveToNext()) append(c.getString(c.columnCount - 1)).append('\n') }
            }
            for (t in listOf("step_sample", "heart_rate_sample", "spo2_sample", "stress_sample")) {
                val p = plan("SELECT * FROM $t WHERE timestampMs >= 0 AND timestampMs < 10 ORDER BY timestampMs")
                assertTrue("$t range query should use the time index, plan was: $p", p.contains("index_${t}_timestampMs"))
            }
            for (t in listOf("sleep_session", "workout")) {
                val p = plan("SELECT * FROM $t WHERE startMs >= 0 AND startMs < 10")
                assertTrue("$t range query should use the time index, plan was: $p", p.contains("index_${t}_startMs"))
            }
        } finally { db.close() }
    }

    @Test fun migration2To3KeepsDataAndAddsDefaults() = runBlocking {
        createV2()
        val db = openV3()
        try {
            val device = db.deviceDao().all().single()
            assertEquals("d1", device.id)
            assertEquals("Band", device.name)
            assertEquals("AA:BB:CC:DD:EE:FF", device.address)
            assertEquals(2000L, device.lastSyncMs)
            assertNull(device.nickname); assertNull(device.firmware); assertNull(device.protocolVersion); assertNull(device.lastConnectedMs)
            assertFalse(device.autoReconnect)
            assertEquals("", device.capabilities)
            assertEquals(1, db.stepDao().all().size)

            // New tables are usable.
            db.batteryDao().insert(BatteryReading(deviceId = "d1", timestampMs = 10, percent = 80))
            db.syncCheckpointDao().put(SyncCheckpoint("d1", "steps", 123, 456))
            assertEquals(123L, db.syncCheckpointDao().cursor("d1", "steps"))
            db.notificationAppDao().put(NotificationApp("com.example", "Example", true, 1))
            assertNotNull(db.notificationAppDao().get("com.example"))
            db.deviceDao().setAutoReconnect("d1", true)
            assertTrue(db.deviceDao().get("d1")!!.autoReconnect)
        } finally { db.close() }
    }

    @Test fun connectionLogIsCappedAt500Rows() = runBlocking {
        createV2()
        val db = openV3()
        try {
            repeat(520) { db.connectionLogDao().append(ConnectionLogEntry(deviceId = "d1", timestampMs = it.toLong(), kind = "Connecting")) }
            assertEquals(500, db.connectionLogDao().count())
        } finally { db.close() }
    }

    @Test fun forgettingADeviceCascadeIsDoneByCallersWithPerDeviceDeletes() = runBlocking {
        createV2()
        val db = openV3()
        try {
            db.connectionLogDao().append(ConnectionLogEntry(deviceId = "d1", timestampMs = 1, kind = "Idle"))
            db.batteryDao().insert(BatteryReading(deviceId = "d1", timestampMs = 1, percent = 50))
            db.syncCheckpointDao().put(SyncCheckpoint("d1", "steps", 1, 1))
            db.connectionLogDao().deleteFor("d1"); db.batteryDao().deleteFor("d1"); db.syncCheckpointDao().deleteFor("d1")
            assertEquals(0, db.connectionLogDao().count())
            assertNull(db.syncCheckpointDao().cursor("d1", "steps"))
        } finally { db.close() }
    }
}
