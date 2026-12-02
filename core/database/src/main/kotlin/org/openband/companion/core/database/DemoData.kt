package org.openband.companion.core.database

import androidx.room.withTransaction
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val DEMO_DEVICE_ID = "demo-device"

class DemoSleep(val session: SleepSession, val segments: List<SleepSegment>)

/** Synthetic data. Every row has `isDemo = true`. Nothing here is real health data. */
class DemoDataSet(
    val steps: List<StepSample>,
    val heartRate: List<HeartRateSample>,
    val spo2: List<Spo2Sample>,
    val stress: List<StressSample>,
    val sleep: List<DemoSleep>,
    val workouts: List<Workout>,
)

/** Deterministic (seeded) generator of plausible synthetic data. Pure: no Android, no database. */
object DemoDataGenerator {
    private const val MIN = 60_000L
    private const val HOUR = 3_600_000L

    fun generate(nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), days: Int = 30, seed: Long = 42): DemoDataSet {
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val steps = ArrayList<StepSample>()
        val hr = ArrayList<HeartRateSample>()
        val spo2 = ArrayList<Spo2Sample>()
        val stress = ArrayList<StressSample>()
        val sleeps = ArrayList<DemoSleep>()
        val workouts = ArrayList<Workout>()

        // Workout schedule: ~every third day, varied sport.
        val sports = listOf(SportType.RUNNING, SportType.WALKING, SportType.CYCLING, SportType.STRENGTH, SportType.YOGA, SportType.INDOOR, SportType.SWIMMING)
        val workoutDays = (0 until days).filter { it % 3 == 1 }.take(10)

        for (back in days - 1 downTo 0) {
            val date = today.minusDays(back.toLong())
            val dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val rnd = Random(seed * 1000 + date.toEpochDay())
            val weekend = date.dayOfWeek.value >= 6

            // --- sleep session ending this morning (wake day = date) ---
            val wake = dayStart + (6 * 60 + 40 + rnd.nextInt(-35, 70) + if (weekend) 50 else 0) * MIN
            val dur = ((6.4 + rnd.nextDouble() * 1.9) * 60).roundToInt() * MIN
            val bed = wake - dur
            if (wake <= nowMs) {
                val segs = sleepSegments(bed, wake, rnd)
                sleeps += DemoSleep(SleepSession(deviceId = DEMO_DEVICE_ID, startMs = bed, endMs = wake, isDemo = true), segs)
                // SpO2: 4-6 readings across the night
                val n = rnd.nextInt(4, 7)
                for (i in 0 until n) {
                    val t = bed + (dur * (i + 1)) / (n + 1)
                    spo2 += Spo2Sample(deviceId = DEMO_DEVICE_ID, timestampMs = t, percent = (96 + rnd.nextInt(-2, 3)).coerceIn(92, 99), isDemo = true)
                }
            }

            // --- workout of the day ---
            var wStart = 0L
            var wEnd = 0L
            val wi = workoutDays.indexOf(back)
            if (wi >= 0) {
                val sport = sports[wi % sports.size]
                val startMin = if (sport == SportType.YOGA) 7 * 60 + 15 else 17 * 60 + 30 + rnd.nextInt(0, 90)
                val mins = when (sport) { SportType.RUNNING -> 25 + rnd.nextInt(0, 30); SportType.YOGA -> 30 + rnd.nextInt(0, 15); else -> 30 + rnd.nextInt(0, 45) }
                wStart = dayStart + startMin * MIN
                wEnd = wStart + mins * MIN
                if (wEnd <= nowMs) {
                    val km = when (sport) {
                        SportType.RUNNING -> mins / 5.6
                        SportType.WALKING -> mins / 11.0
                        SportType.CYCLING -> mins * 0.33
                        SportType.SWIMMING -> mins * 0.025
                        else -> 0.0
                    }
                    val perMin = when (sport) { SportType.RUNNING -> 11.0; SportType.CYCLING -> 8.5; SportType.SWIMMING -> 9.0; SportType.STRENGTH -> 6.5; SportType.YOGA -> 3.2; else -> 5.5 }
                    workouts += Workout(
                        deviceId = DEMO_DEVICE_ID, type = sport.code, startMs = wStart, endMs = wEnd,
                        caloriesKcal = (mins * perMin).roundToInt(),
                        distanceMeters = if (km > 0) (km * 1000).roundToInt() else null, isDemo = true,
                    )
                    // 1-minute HR series during the workout
                    val peak = when (sport) { SportType.RUNNING -> 168; SportType.CYCLING -> 150; SportType.SWIMMING -> 145; SportType.YOGA -> 95; SportType.STRENGTH -> 135; else -> 120 }
                    var t = wStart
                    while (t < wEnd) {
                        val p = (t - wStart).toDouble() / (wEnd - wStart)
                        val ramp = min(1.0, p * 6) * (if (p > 0.92) (1 - p) * 8 + 0.2 else 1.0)
                        val wobble = sin(p * 2 * PI * 4) * 5
                        val bpm = (80 + (peak - 80) * ramp + wobble + rnd.nextInt(-3, 4)).roundToInt()
                        hr += HeartRateSample(deviceId = DEMO_DEVICE_ID, timestampMs = t, bpm = bpm.coerceIn(55, 195), isDemo = true)
                        t += MIN
                    }
                } else { wStart = 0; wEnd = 0 }
            }

            // --- steps by hour, HR every 5 min, stress every 30 min ---
            val hourWeights = if (weekend) doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.2, 0.5, 1.2, 1.5, 1.3, 1.2, 1.0, 1.4, 1.6, 1.3, 1.0, 0.9, 0.7, 0.4, 0.2, 0.1, 0.0)
            else doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.1, 0.8, 1.6, 0.9, 0.7, 0.8, 1.7, 1.0, 0.7, 0.7, 0.9, 1.8, 1.9, 0.9, 0.5, 0.3, 0.1, 0.0)
            val dayTarget = 5500 + rnd.nextInt(0, 6500)
            val wsum = hourWeights.sum()
            for (h in 0 until 24) {
                val t = dayStart + h * HOUR
                if (t + HOUR > nowMs && t > nowMs) break
                val asleep = t in bed until wake
                if (asleep || hourWeights[h] == 0.0) continue
                val s = (dayTarget * hourWeights[h] / wsum * (0.7 + rnd.nextDouble() * 0.6)).roundToInt()
                // Partial last hour of "today"
                val frac = if (nowMs < t + HOUR) ((nowMs - t).toDouble() / HOUR) else 1.0
                if (s > 0) steps += StepSample(deviceId = DEMO_DEVICE_ID, timestampMs = t, steps = (s * frac).roundToInt(), isDemo = true)
            }
            var t = dayStart
            while (t < dayStart + 24 * HOUR && t <= nowMs) {
                val inWorkout = wEnd > 0 && t in wStart..wEnd
                if (!inWorkout) {
                    val hourOfDay = ((t - dayStart) / HOUR).toInt()
                    val asleep = t in bed until wake
                    val base = if (asleep) {
                        val p = (t - bed).toDouble() / (wake - bed)
                        56 - 5 * sin(p * PI) + rnd.nextInt(-2, 3)
                    } else {
                        val circadian = 70 + 6 * sin((hourOfDay - 9) / 24.0 * 2 * PI)
                        val activity = if (hourWeights[hourOfDay] > 1.2) rnd.nextInt(8, 30) else if (hourWeights[hourOfDay] > 0.6) rnd.nextInt(0, 14) else 0
                        circadian + activity + rnd.nextInt(-4, 5)
                    }
                    hr += HeartRateSample(deviceId = DEMO_DEVICE_ID, timestampMs = t, bpm = base.roundToInt().coerceIn(44, 130), isDemo = true)
                }
                t += 5 * MIN
            }
            var st = dayStart + 7 * HOUR
            while (st < dayStart + 23 * HOUR && st <= nowMs) {
                val h = (st - dayStart) / HOUR.toDouble()
                val work = if (!weekend && h in 9.0..17.5) 38 + 14 * sin((h - 9) / 8.5 * 2 * PI) else 28.0
                val score = (work + rnd.nextInt(-14, 18)).roundToInt().coerceIn(8, 96)
                stress += StressSample(deviceId = DEMO_DEVICE_ID, timestampMs = st, level = score, isDemo = true)
                st += 30 * MIN
            }
        }
        return DemoDataSet(steps, hr, spo2, stress, sleeps, workouts)
    }

    /**
     * 4-5 cycles of ~90 min: deep sleep mostly in the first half, REM growing toward morning, a few brief
     * awakenings and a short settling-in period. Segments are contiguous and cover [startMs, endMs] exactly.
     */
    internal fun sleepSegments(startMs: Long, endMs: Long, rnd: Random): List<SleepSegment> {
        val out = ArrayList<SleepSegment>()
        var t = startMs
        fun add(stage: SleepStage, minutes: Double) {
            if (t >= endMs) return
            val e = min(endMs, t + max(1, minutes.roundToInt()) * MIN)
            out += SleepSegment(sessionId = 0, startMs = t, endMs = e, stage = stage.code)
            t = e
        }
        val total = (endMs - startMs) / MIN.toDouble()
        add(SleepStage.AWAKE, rnd.nextInt(3, 8).toDouble())
        val lead = (t - startMs) / MIN.toDouble()
        val n = (total / 90.0).roundToInt().coerceIn(4, 5)
        val len = (total - lead) / n
        for (c in 0 until n) {
            val frac = if (n > 1) c / (n - 1.0) else 0.0
            val awake = if (c < n - 1 && rnd.nextInt(10) < 7) rnd.nextInt(2, 6).toDouble() else 0.0
            val l1 = len * 0.14
            val deep = len * (0.32 - 0.26 * frac) * (0.9 + rnd.nextDouble() * 0.2)
            val rem = len * (0.10 + 0.22 * frac) * (0.9 + rnd.nextDouble() * 0.2)
            val l2 = (len - l1 - deep - rem - awake).coerceAtLeast(3.0)
            add(SleepStage.LIGHT, l1); add(SleepStage.DEEP, deep); add(SleepStage.LIGHT, l2)
            add(SleepStage.REM, rem)
            if (awake > 0) add(SleepStage.AWAKE, awake)
        }
        if (t < endMs) add(SleepStage.LIGHT, (endMs - t) / MIN.toDouble())
        // Merge adjacent same-stage segments
        return out.fold(ArrayList<SleepSegment>()) { acc, s ->
            val last = acc.lastOrNull()
            if (last != null && last.stage == s.stage) acc[acc.size - 1] = last.copy(endMs = s.endMs) else acc += s
            acc
        }
    }
}

/** Inserts and removes demo rows. Removal deletes only rows with `isDemo = 1`. */
class DemoDataStore(private val db: AppDatabase) {
    val demoRowCount: Flow<Int> = db.demoDao().observeDemoRowCount()
    val hasDemoData: Flow<Boolean> = demoRowCount.map { it > 0 }

    suspend fun load(nowMs: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault(), days: Int = 30) {
        val set = DemoDataGenerator.generate(nowMs, zone, days)
        db.withTransaction {
            db.demoDao().deleteAllDemo() // reloading replaces the previous demo set
            db.stepDao().insertAll(set.steps)
            db.heartRateDao().insertAll(set.heartRate)
            db.spo2Dao().insertAll(set.spo2)
            db.stressDao().insertAll(set.stress)
            db.workoutDao().insertAll(set.workouts)
            for (s in set.sleep) {
                val id = db.sleepDao().insertSession(s.session)
                db.sleepDao().insertSegments(s.segments.map { it.copy(sessionId = id) })
            }
        }
    }

    suspend fun remove() = db.demoDao().deleteAllDemo()
}

