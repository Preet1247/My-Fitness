package org.openband.companion.core.database

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoDataTest {
    private val zone = ZoneId.of("UTC")
    private val now = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val set = DemoDataGenerator.generate(now, zone)

    @Test fun everyRowIsFlaggedDemo() {
        assertTrue(set.steps.all { it.isDemo })
        assertTrue(set.heartRate.all { it.isDemo })
        assertTrue(set.spo2.all { it.isDemo })
        assertTrue(set.stress.all { it.isDemo })
        assertTrue(set.sleep.all { it.session.isDemo })
        assertTrue(set.workouts.all { it.isDemo })
    }

    @Test fun deterministicAndNotInTheFuture() {
        val again = DemoDataGenerator.generate(now, zone)
        assertEquals(set.heartRate, again.heartRate)
        assertTrue(set.heartRate.all { it.timestampMs <= now })
        assertTrue(set.steps.all { it.timestampMs <= now })
        assertTrue(set.sleep.all { it.session.endMs <= now })
    }

    @Test fun plausibleVolumesAndRanges() {
        assertEquals(30, set.sleep.size)
        assertEquals(10, set.workouts.size)
        assertTrue(set.heartRate.size > 30 * 250)
        assertTrue(set.heartRate.all { it.bpm in 40..200 })
        assertTrue(set.spo2.all { it.percent in 90..100 })
        assertTrue(set.stress.all { it.level in 1..100 })
        assertTrue(set.sleep.all { (it.session.endMs - it.session.startMs) in 5 * 3_600_000L..10 * 3_600_000L })
    }

    @Test fun sleepSegmentsCoverSessionWithoutGaps() {
        for (s in set.sleep) {
            val segs = s.segments
            assertEquals(s.session.startMs, segs.first().startMs)
            assertEquals(s.session.endMs, segs.last().endMs)
            segs.zipWithNext().forEach { (a, b) -> assertEquals(a.endMs, b.startMs) }
        }
    }

    @Test fun profileRoundTripsThroughSettingsMap() {
        val p = UserProfile(nickname = "Sam", heightCm = 181, weightKg = 77, age = 41, sex = Sex.MALE, stepGoal = 10_000, units = UnitSystem.IMPERIAL)
        assertEquals(p, ProfileRepository.fromMap(ProfileRepository.toMap(p)))
        assertEquals(UserProfile(), ProfileRepository.fromMap(emptyMap()))
    }
}

class DemoSleepShapeTest {
    @Test fun nightsHaveCyclesAwakeningsAndFrontLoadedDeep() {
        val set = DemoDataGenerator.generate(
            ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli(), ZoneId.of("UTC"),
        )
        fun minutes(s: DemoSleep, stage: SleepStage, from: Long = s.session.startMs, to: Long = s.session.endMs) =
            s.segments.filter { it.stage == stage.code && it.startMs >= from && it.endMs <= to }.sumOf { (it.endMs - it.startMs) / 60_000 }
        var deepFirst = 0L; var deepSecond = 0L; var remFirst = 0L; var remSecond = 0L
        for (s in set(set)) {
            val mid = (s.session.startMs + s.session.endMs) / 2
            deepFirst += minutes(s, SleepStage.DEEP, to = mid); deepSecond += minutes(s, SleepStage.DEEP, from = mid)
            remFirst += minutes(s, SleepStage.REM, to = mid); remSecond += minutes(s, SleepStage.REM, from = mid)
            assertTrue(minutes(s, SleepStage.AWAKE) > 0)
        }
        assertTrue(deepFirst > deepSecond)
        assertTrue(remSecond > remFirst)
    }
    private fun set(s: DemoDataSet) = s.sleep
}
