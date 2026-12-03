package org.openband.companion.core.database

import androidx.room.withTransaction
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.json.jsonArray

/** All user data in one document. `version` changes when the schema does. */
@Serializable
data class ExportBundle(
    val format: String = "openband-export",
    val version: Int = 1,
    val devices: List<Device>,
    val steps: List<StepSample>,
    val heartRate: List<HeartRateSample>,
    val spo2: List<Spo2Sample>,
    val stress: List<StressSample>,
    val sleepSessions: List<SleepSession>,
    val sleepSegments: List<SleepSegment>,
    val workouts: List<Workout>,
    val settings: List<AppSetting>,
)

/** CSV helpers (RFC 4180 quoting). Pure, unit-tested. */
object Csv {
    fun escape(cell: String): String =
        if (cell.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + cell.replace("\"", "\"\"") + "\"" else cell

    /**
     * Spreadsheet formula-injection guard (OWASP "CSV injection"): a TEXT cell that starts with `=`, `+`, `-`, `@`,
     * TAB or CR is prefixed with an apostrophe so Excel/Sheets/LibreOffice show it as text instead of running it.
     * Numbers are never passed through here, so negative values stay numeric.
     */
    fun guardText(cell: String): String =
        if (cell.isNotEmpty() && cell[0] in FORMULA_TRIGGERS) "'$cell" else cell

    private val FORMULA_TRIGGERS = charArrayOf('=', '+', '-', '@', '\t', '\r')

    private val json = Json

    fun <T> table(serializer: KSerializer<T>, rows: List<T>): String {
        val columns = serializer.descriptor.let { d -> (0 until d.elementsCount).map { d.getElementName(it) } }
        val sb = StringBuilder(columns.joinToString(",") { escape(it) }).append("\r\n")
        val objects = json.encodeToJsonElement(ListSerializer(serializer), rows).jsonArray
        for (o in objects) {
            val obj = o as JsonObject
            sb.append(columns.joinToString(",") { c ->
                when (val v = obj[c]) {
                    null, JsonNull -> ""
                    is JsonPrimitive -> escape(if (v.isString) guardText(v.content) else v.content)
                    else -> escape(v.toString())
                }
            }).append("\r\n")
        }
        return sb.toString()
    }
}

private val exportFormat = Json { prettyPrint = true }

/** Export of all tables (JSON and CSV) and full wipe. Nothing here touches the network. */
class DataVault(private val db: AppDatabase) {

    suspend fun snapshot(): ExportBundle = withContext(Dispatchers.IO) {
        ExportBundle(
            devices = db.deviceDao().all(),
            steps = db.stepDao().all(),
            heartRate = db.heartRateDao().all(),
            spo2 = db.spo2Dao().all(),
            stress = db.stressDao().all(),
            sleepSessions = db.sleepDao().allSessions(),
            sleepSegments = db.sleepDao().allSegments(),
            workouts = db.workoutDao().all(),
            settings = db.settingDao().all(),
        )
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun exportJson(out: OutputStream) {
        val bundle = snapshot()
        withContext(Dispatchers.IO) { exportFormat.encodeToStream(bundle, out); out.flush() }
    }

    /** Writes a ZIP with one CSV per table. */
    suspend fun exportCsvZip(out: OutputStream) {
        val b = snapshot()
        withContext(Dispatchers.IO) {
            ZipOutputStream(out).use { zip ->
                fun <T> add(name: String, ser: KSerializer<T>, rows: List<T>) {
                    zip.putNextEntry(ZipEntry("$name.csv"))
                    zip.write(Csv.table(ser, rows).toByteArray(Charsets.UTF_8))
                    zip.closeEntry()
                }
                add("device", Device.serializer(), b.devices)
                add("step_sample", StepSample.serializer(), b.steps)
                add("heart_rate_sample", HeartRateSample.serializer(), b.heartRate)
                add("spo2_sample", Spo2Sample.serializer(), b.spo2)
                add("stress_sample", StressSample.serializer(), b.stress)
                add("sleep_session", SleepSession.serializer(), b.sleepSessions)
                add("sleep_segment", SleepSegment.serializer(), b.sleepSegments)
                add("workout", Workout.serializer(), b.workouts)
                add("app_setting", AppSetting.serializer(), b.settings)
            }
        }
    }

    /**
     * Replaces ALL data with [bundle] in one transaction: on any failure nothing changes.
     * Rows keep their ids so sleep segments still point at their sessions.
     */
    suspend fun replaceAll(bundle: ExportBundle) {
        require(bundle.format == "openband-export" && bundle.version == 1) { "Unsupported data bundle" }
        db.withTransaction {
            db.sleepDao().deleteAllSegments()
            db.sleepDao().deleteAllSessions()
            db.batteryDao().deleteAll()
            db.connectionLogDao().deleteAll()
            db.syncCheckpointDao().deleteAll()
            db.deviceDao().deleteAll()
            db.stepDao().deleteAll()
            db.heartRateDao().deleteAll()
            db.spo2Dao().deleteAll()
            db.stressDao().deleteAll()
            db.workoutDao().deleteAll()
            db.settingDao().deleteAll()
            db.deviceDao().restoreAll(bundle.devices)
            db.stepDao().insertAll(bundle.steps)
            db.heartRateDao().insertAll(bundle.heartRate)
            db.spo2Dao().insertAll(bundle.spo2)
            db.stressDao().insertAll(bundle.stress)
            db.sleepDao().restoreSessions(bundle.sleepSessions)
            db.sleepDao().insertSegments(bundle.sleepSegments)
            db.workoutDao().insertAll(bundle.workouts)
            db.settingDao().restoreAll(bundle.settings)
        }
    }

    /** Deletes every row of every table. The encryption key is kept. */
    suspend fun wipeAll() = withContext(Dispatchers.IO) { db.clearAllTables() }
}
