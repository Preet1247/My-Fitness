package org.openband.companion.feature.health

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Sleep helpers shared by detail screens and analytics. */
object SleepMath {
    /** Asleep minutes (in bed minus awake) per wake-up day; several sessions on one day are summed. */
    fun minutesByWakeDate(nights: List<SleepNight>, zone: ZoneId, goalMinutes: Int = 480): Map<LocalDate, Int> =
        nights.groupBy { Instant.ofEpochMilli(it.endMs).atZone(zone).toLocalDate() }
            .mapValues { (_, l) -> l.sumOf { Shaping.summarize(it, goalMinutes).sleepMin } }
            .toSortedMap()
}
